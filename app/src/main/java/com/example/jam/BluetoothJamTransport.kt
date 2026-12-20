package com.example.jam

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class PairedBluetoothPeer(
    val name: String,
    val address: String
)

/**
 * Direct phone-to-phone Bluetooth RFCOMM sync transport (~15-35ms RTT).
 * - Completely bypasses Hostel / College / Hotel Wi-Fi AP Client Isolation!
 * - Both phones stream music over Wi-Fi or 5G normally while tiny sync frames (~300 bytes)
 *   travel directly phone-to-phone over Bluetooth RFCOMM.
 * - Supports multiple guest phones connected simultaneously to one Host phone.
 */
class BluetoothJamTransport(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val SERVICE_NAME = "EchoicRoomJam"
        val JAM_SPP_UUID: UUID = UUID.fromString("e4c8a210-6b4d-4d93-9c1e-7a5b3e12f001")

        fun requiredBluetoothPermission(sdkInt: Int = Build.VERSION.SDK_INT): String? {
            return if (sdkInt >= Build.VERSION_CODES.S) {
                Manifest.permission.BLUETOOTH_CONNECT
            } else {
                null
            }
        }

        fun hasBluetoothPermission(context: Context): Boolean {
            val perm = requiredBluetoothPermission() ?: return true
            return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        runCatching {
            val mgr = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            mgr?.adapter
        }.getOrNull()
    }

    private class BtClient(
        val id: String,
        val socket: BluetoothSocket,
        val out: OutputStream
    ) {
        val writeLock = Any()
    }

    private var serverSocket: BluetoothServerSocket? = null
    private var acceptJob: Job? = null
    private val hostClients = ConcurrentHashMap<String, BtClient>()

    private var guestSocket: BluetoothSocket? = null
    private var guestReadJob: Job? = null
    private val guestWriteLock = Any()

    fun isBluetoothEnabled(): Boolean = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun listPairedDevices(): List<PairedBluetoothPeer> {
        if (!hasBluetoothPermission(context) || !isBluetoothEnabled()) return emptyList()
        return runCatching {
            bluetoothAdapter?.bondedDevices.orEmpty()
                .mapNotNull { device ->
                    val addr = device.address?.trim().orEmpty()
                    if (addr.isBlank()) return@mapNotNull null
                    val label = device.name?.trim().orEmpty().ifBlank { addr }
                    val isPhone = runCatching {
                        device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE
                    }.getOrDefault(false)
                    isPhone to PairedBluetoothPeer(name = label, address = addr)
                }
                .sortedWith(compareByDescending<Pair<Boolean, PairedBluetoothPeer>> { it.first }
                    .thenBy { it.second.name.lowercase() })
                .map { it.second }
        }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    fun startHostServer(
        onClientMessage: (clientId: String, payload: String) -> Unit,
        onClientDisconnected: (clientId: String) -> Unit
    ): Result<Unit> {
        stopSession()
        if (!hasBluetoothPermission(context)) {
            return Result.failure(IllegalStateException("Allow Nearby Devices (Bluetooth) permission to start Bluetooth Room Jam"))
        }
        val adapter = bluetoothAdapter
            ?: return Result.failure(IllegalStateException("Bluetooth is not available on this device"))
        if (!adapter.isEnabled) {
            return Result.failure(IllegalStateException("Turn on Bluetooth to start Bluetooth Room Jam"))
        }

        val server = runCatching {
            adapter.listenUsingInsecureRfcommWithServiceRecord(SERVICE_NAME, JAM_SPP_UUID)
        }.getOrElse { err ->
            return Result.failure(IllegalStateException(err.localizedMessage ?: "Could not open Bluetooth listener"))
        }

        serverSocket = server
        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val incoming = runCatching { server.accept() }.getOrNull() ?: break
                launch(Dispatchers.IO) {
                    handleHostClientSocket(incoming, onClientMessage, onClientDisconnected)
                }
            }
        }
        return Result.success(Unit)
    }

    fun broadcastToGuests(payload: String) {
        val bytes = (payload.replace("\n", " ") + "\n").toByteArray(Charsets.UTF_8)
        for ((id, client) in hostClients) {
            runCatching {
                synchronized(client.writeLock) {
                    client.out.write(bytes)
                    client.out.flush()
                }
            }.onFailure {
                hostClients.remove(id)
                runCatching { client.socket.close() }
            }
        }
    }

    fun sendToGuest(clientId: String, payload: String) {
        val client = hostClients[clientId] ?: return
        val bytes = (payload.replace("\n", " ") + "\n").toByteArray(Charsets.UTF_8)
        runCatching {
            synchronized(client.writeLock) {
                client.out.write(bytes)
                client.out.flush()
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectAsGuest(
        hostMacAddress: String,
        onConnected: () -> Unit,
        onMessage: (String) -> Unit,
        onDisconnected: (String?) -> Unit
    ) {
        stopSession()
        if (!hasBluetoothPermission(context)) {
            onDisconnected("Allow Nearby Devices (Bluetooth) permission first")
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            onDisconnected("Turn on Bluetooth to join via Bluetooth Sync")
            return
        }

        guestReadJob = scope.launch(Dispatchers.IO) {
            val device: BluetoothDevice = runCatching {
                adapter.getRemoteDevice(hostMacAddress)
            }.getOrElse {
                onDisconnected("Invalid Bluetooth device address")
                return@launch
            }

            val socket = runCatching {
                device.createInsecureRfcommSocketToServiceRecord(JAM_SPP_UUID)
            }.getOrElse { err ->
                onDisconnected(err.localizedMessage ?: "Could not create Bluetooth socket")
                return@launch
            }

            guestSocket = socket
            runCatching {
                socket.connect()
            }.onFailure {
                runCatching { socket.close() }
                guestSocket = null
                onDisconnected("Could not reach Host over Bluetooth — make sure Host started Bluetooth Room Jam and both phones are paired")
                return@launch
            }

            onConnected()
            try {
                val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
                while (isActive) {
                    val line = reader.readLine() ?: break
                    if (line.isNotBlank()) {
                        onMessage(line)
                    }
                }
                onDisconnected(null)
            } catch (err: Throwable) {
                if (isActive) {
                    onDisconnected(err.localizedMessage ?: "Bluetooth connection lost")
                }
            } finally {
                runCatching { socket.close() }
                guestSocket = null
            }
        }
    }

    fun sendFromGuest(payload: String): Boolean {
        val socket = guestSocket ?: return false
        val bytes = (payload.replace("\n", " ") + "\n").toByteArray(Charsets.UTF_8)
        return runCatching {
            synchronized(guestWriteLock) {
                socket.outputStream.write(bytes)
                socket.outputStream.flush()
            }
            true
        }.getOrDefault(false)
    }

    fun stopSession() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        hostClients.values.forEach { runCatching { it.socket.close() } }
        hostClients.clear()

        guestReadJob?.cancel()
        guestReadJob = null
        runCatching { guestSocket?.close() }
        guestSocket = null
    }

    private fun handleHostClientSocket(
        socket: BluetoothSocket,
        onClientMessage: (clientId: String, payload: String) -> Unit,
        onClientDisconnected: (clientId: String) -> Unit
    ) {
        val clientId = "bt_${System.nanoTime().toString(36)}"
        try {
            val client = BtClient(clientId, socket, socket.outputStream)
            hostClients[clientId] = client
            val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isNotBlank()) {
                    onClientMessage(clientId, line)
                }
            }
        } catch (_: Throwable) {
            // Guest closed Bluetooth connection
        } finally {
            hostClients.remove(clientId)
            runCatching { socket.close() }
            onClientDisconnected(clientId)
        }
    }
}
