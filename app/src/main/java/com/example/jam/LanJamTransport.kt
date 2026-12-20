package com.example.jam

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 100% serverless local Wi-Fi / Mobile Hotspot Jam transport:
 * - Host mode runs an embedded RFC 6455 WebSocket server on a local TCP port (`reuseAddress = true`, `tcpNoDelay = true`).
 * - Advertises the Jam over Android NSD (`_echoic-jam._tcp.`) with Wi-Fi MulticastLock held during discovery.
 * - Strictly prefers IPv4 (`Inet4Address`) when resolving NSD services so Android 12-15 never pass raw IPv6 link-local addresses (`fe80::...%wlan0`) into OkHttp.
 */
class LanJamTransport(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        const val NSD_SERVICE_TYPE = "_echoic-jam._tcp."
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val PREFERRED_PORT = 8765
    }

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(12, TimeUnit.SECONDS)
            .build()
    }

    private val nsdManager: NsdManager? by lazy {
        runCatching { context.getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull()
    }

    private val wifiManager: WifiManager? by lazy {
        runCatching { context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager }.getOrNull()
    }

    // Host server state
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val connectedClients = ConcurrentHashMap<String, ClientConnection>()
    private var registrationListener: NsdManager.RegistrationListener? = null

    // Guest client state
    private var guestWebSocket: WebSocket? = null

    // Discovery state
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val isDiscovering = AtomicBoolean(false)
    private val discoveredRooms = ConcurrentHashMap<String, NearbyJamRoom>()
    private val nsdCallbackExecutor by lazy { Executors.newSingleThreadExecutor() }

    private class ClientConnection(
        val id: String,
        val socket: Socket,
        val out: OutputStream
    ) {
        val writeLock = Any()
    }

    fun resolveLocalIpv4Address(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, String>>()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (name.startsWith("tun") || name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("dummy")) {
                    continue
                }
                val priority = when {
                    name == "wlan0" -> 5
                    name.startsWith("wlan") -> 4
                    name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 3
                    name.startsWith("eth") -> 2
                    else -> 1
                }
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress.orEmpty()
                        if (ip.isNotBlank() && !ip.startsWith("127.")) {
                            candidates.add(priority to ip)
                        }
                    }
                }
            }
            candidates.maxByOrNull { it.first }?.second.orEmpty()
        }.getOrDefault("")
    }

    fun startHostServer(
        roomCode: String,
        hostName: String,
        onClientMessage: (clientId: String, payload: String) -> Unit,
        onClientDisconnected: (clientId: String) -> Unit
    ): Pair<String, Int>? {
        stopSession()

        val socket = bindServerSocket(PREFERRED_PORT) ?: bindServerSocket(0) ?: return null
        serverSocket = socket
        val boundPort = socket.localPort
        val localIp = resolveLocalIpv4Address().ifBlank { "127.0.0.1" }

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !socket.isClosed) {
                val clientSocket = runCatching { socket.accept() }.getOrNull() ?: break
                launch(Dispatchers.IO) {
                    handleIncomingClient(clientSocket, onClientMessage, onClientDisconnected)
                }
            }
        }

        registerNsdService(roomCode, hostName, boundPort)
        return localIp to boundPort
    }

    private fun bindServerSocket(port: Int): ServerSocket? {
        return runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", port))
            }
        }.getOrNull()
    }

    fun broadcastToGuests(payload: String) {
        val frame = encodeTextFrame(payload)
        for ((id, client) in connectedClients) {
            runCatching {
                synchronized(client.writeLock) {
                    client.out.write(frame)
                    client.out.flush()
                }
            }.onFailure {
                connectedClients.remove(id)
                runCatching { client.socket.close() }
            }
        }
    }

    fun sendToGuest(clientId: String, payload: String) {
        val client = connectedClients[clientId] ?: return
        val frame = encodeTextFrame(payload)
        runCatching {
            synchronized(client.writeLock) {
                client.out.write(frame)
                client.out.flush()
            }
        }
    }

    fun connectAsGuest(
        hostIp: String,
        port: Int,
        onConnected: () -> Unit,
        onMessage: (String) -> Unit,
        onDisconnected: (String?) -> Unit
    ) {
        stopSession()
        val cleanHost = sanitizeHostForWsUrl(hostIp)
        if (cleanHost.isBlank() || port <= 0) {
            onDisconnected("Invalid host address — try Bluetooth Room Sync or Hotspot")
            return
        }
        val request = runCatching {
            Request.Builder()
                .url("ws://$cleanHost:$port/jam")
                .build()
        }.getOrElse {
            onDisconnected("Invalid Wi-Fi address ($hostIp) — switch to Bluetooth Sync or Hotspot")
            return
        }

        guestWebSocket = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onConnected()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    onMessage(text)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    onDisconnected(null)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val rawMsg = t.localizedMessage.orEmpty().lowercase()
                    val friendly = when {
                        rawMsg.contains("timeout") || rawMsg.contains("timed out") ||
                            rawMsg.contains("unreachable") || rawMsg.contains("refused") ||
                            rawMsg.contains("reset") ->
                            "Wi-Fi router is blocking device-to-device connections (Hostel/Public Wi-Fi AP Isolation). Use Bluetooth Sync or Mobile Hotspot instead."
                        else -> t.localizedMessage ?: "Could not connect over Wi-Fi — try Bluetooth Sync"
                    }
                    onDisconnected(friendly)
                }
            }
        )
    }

    internal fun sanitizeHostForWsUrl(rawHost: String): String {
        val cleaned = rawHost.trim().substringBefore('%')
        if (cleaned.isBlank()) return ""
        return if (cleaned.contains(':') && !cleaned.startsWith("[")) {
            "[$cleaned]"
        } else {
            cleaned
        }
    }

    fun sendFromGuest(payload: String): Boolean {
        return guestWebSocket?.send(payload) == true
    }

    fun stopSession() {
        unregisterNsdService()
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        connectedClients.values.forEach { runCatching { it.socket.close() } }
        connectedClients.clear()
        runCatching { guestWebSocket?.close(1000, "Left Jam") }
        guestWebSocket = null
    }

    fun startNearbyDiscovery(onRoomsUpdated: (List<NearbyJamRoom>) -> Unit) {
        val mgr = nsdManager ?: return
        if (!isDiscovering.compareAndSet(false, true)) {
            onRoomsUpdated(discoveredRooms.values.toList())
            return
        }
        discoveredRooms.clear()
        acquireMulticastLock()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                isDiscovering.set(false)
                releaseMulticastLock()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                isDiscovering.set(false)
                releaseMulticastLock()
            }

            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onDiscoveryStopped(serviceType: String) {
                isDiscovering.set(false)
                releaseMulticastLock()
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                val name = serviceInfo.serviceName.orEmpty()
                if (!name.startsWith("Echoic_", ignoreCase = true)) return
                resolveDiscoveredService(mgr, serviceInfo, onRoomsUpdated)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val name = serviceInfo.serviceName.orEmpty()
                if (discoveredRooms.remove(name) != null) {
                    onRoomsUpdated(discoveredRooms.values.toList())
                }
            }
        }
        discoveryListener = listener
        runCatching {
            mgr.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            isDiscovering.set(false)
            discoveryListener = null
            releaseMulticastLock()
        }
    }

    fun stopNearbyDiscovery() {
        val listener = discoveryListener ?: return
        discoveryListener = null
        if (isDiscovering.compareAndSet(true, false)) {
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("echoic_jam_mdns")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
    }

    private fun resolveDiscoveredService(
        mgr: NsdManager,
        serviceInfo: NsdServiceInfo,
        onRoomsUpdated: (List<NearbyJamRoom>) -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                var callbackRef: NsdManager.ServiceInfoCallback? = null
                val cb = object : NsdManager.ServiceInfoCallback {
                    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

                    override fun onServiceUpdated(resolved: NsdServiceInfo) {
                        val ipv4 = resolved.hostAddresses
                            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                            ?.hostAddress
                            ?: resolved.hostAddresses.firstOrNull()?.hostAddress
                            ?: return
                        publishResolvedRoom(resolved.serviceName.orEmpty(), ipv4, resolved.port, onRoomsUpdated)
                        callbackRef?.let { ref -> runCatching { mgr.unregisterServiceInfoCallback(ref) } }
                    }

                    override fun onServiceLost() = Unit
                    override fun onServiceInfoCallbackUnregistered() = Unit
                }
                callbackRef = cb
                mgr.registerServiceInfoCallback(serviceInfo, nsdCallbackExecutor, cb)
            }
            return
        }

        @Suppress("DEPRECATION")
        runCatching {
            mgr.resolveService(
                serviceInfo,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit

                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        val hostAddr = resolved.host ?: return
                        val ip = if (hostAddr is Inet4Address) {
                            hostAddr.hostAddress.orEmpty()
                        } else {
                            // Avoid broken IPv6 link-local URLs on legacy APIs
                            hostAddr.hostAddress.orEmpty().substringBefore('%')
                        }
                        publishResolvedRoom(resolved.serviceName.orEmpty(), ip, resolved.port, onRoomsUpdated)
                    }
                }
            )
        }
    }

    private fun publishResolvedRoom(
        rawName: String,
        ip: String,
        port: Int,
        onRoomsUpdated: (List<NearbyJamRoom>) -> Unit
    ) {
        if (ip.isBlank() || port <= 0) return
        val parts = rawName.split('_', limit = 3)
        val code = JamProtocolUtils.normalizeRoomCode(parts.getOrNull(1).orEmpty())
        if (code.length < 4) return
        val hostLabel = parts.getOrNull(2)?.replace('-', ' ')?.trim().orEmpty()
            .ifBlank { "Echoic Host" }
        discoveredRooms[rawName] = NearbyJamRoom(
            roomCode = code,
            hostName = hostLabel,
            hostIp = ip,
            port = port,
            serviceName = rawName
        )
        onRoomsUpdated(discoveredRooms.values.toList())
    }

    private fun registerNsdService(roomCode: String, hostName: String, port: Int) {
        val mgr = nsdManager ?: return
        val safeHost = hostName.filter { it.isLetterOrDigit() || it == ' ' }
            .trim()
            .replace(' ', '-')
            .take(18)
            .ifBlank { "Host" }
        val info = NsdServiceInfo().apply {
            serviceName = "Echoic_${JamProtocolUtils.normalizeRoomCode(roomCode)}_$safeHost"
            serviceType = NSD_SERVICE_TYPE
            this.port = port
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun unregisterNsdService() {
        val listener = registrationListener ?: return
        registrationListener = null
        runCatching { nsdManager?.unregisterService(listener) }
    }

    private fun handleIncomingClient(
        socket: Socket,
        onClientMessage: (clientId: String, payload: String) -> Unit,
        onClientDisconnected: (clientId: String) -> Unit
    ) {
        val clientId = "lan_${System.nanoTime().toString(36)}"
        try {
            socket.tcpNoDelay = true
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            if (!performWebSocketHandshake(input, output)) {
                runCatching { socket.close() }
                return
            }

            val conn = ClientConnection(clientId, socket, output)
            connectedClients[clientId] = conn

            val dataIn = DataInputStream(input)
            while (!socket.isClosed) {
                val b0 = input.read()
                if (b0 == -1) break
                val b1 = input.read()
                if (b1 == -1) break

                val opcode = b0 and 0x0F
                val masked = (b1 and 0x80) != 0
                var payloadLen = (b1 and 0x7F).toLong()
                if (payloadLen == 126L) {
                    payloadLen = dataIn.readUnsignedShort().toLong()
                } else if (payloadLen == 127L) {
                    payloadLen = dataIn.readLong()
                }
                if (payloadLen < 0L || payloadLen > 512_000L) break

                val maskKey = if (masked) {
                    ByteArray(4).also { dataIn.readFully(it) }
                } else {
                    null
                }
                val payloadBytes = ByteArray(payloadLen.toInt())
                if (payloadLen > 0L) {
                    dataIn.readFully(payloadBytes)
                    if (maskKey != null) {
                        for (i in payloadBytes.indices) {
                            payloadBytes[i] = (payloadBytes[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                        }
                    }
                }

                when (opcode) {
                    0x1 -> onClientMessage(clientId, String(payloadBytes, Charsets.UTF_8))
                    0x8 -> break
                    0x9 -> {
                        val pong = encodeFrame(0xA, payloadBytes)
                        synchronized(conn.writeLock) {
                            output.write(pong)
                            output.flush()
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // Client closed connection
        } finally {
            connectedClients.remove(clientId)
            runCatching { socket.close() }
            onClientDisconnected(clientId)
        }
    }

    private fun performWebSocketHandshake(input: BufferedInputStream, output: OutputStream): Boolean {
        val headerBuffer = ByteArrayOutputStream()
        var matchedEnd = 0
        while (headerBuffer.size() < 8192) {
            val ch = input.read()
            if (ch == -1) return false
            headerBuffer.write(ch)
            matchedEnd = when {
                (matchedEnd == 0 || matchedEnd == 2) && ch == '\r'.code -> matchedEnd + 1
                (matchedEnd == 1 || matchedEnd == 3) && ch == '\n'.code -> matchedEnd + 1
                else -> 0
            }
            if (matchedEnd == 4) break
        }
        val headersText = headerBuffer.toString(Charsets.UTF_8.name())
        val wsKey = headersText.lines()
            .firstOrNull { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return false

        val acceptHash = MessageDigest.getInstance("SHA-1")
            .digest((wsKey + WS_GUID).toByteArray(Charsets.UTF_8))
        val acceptKey = Base64.encodeToString(acceptHash, Base64.NO_WRAP)

        val response = buildString {
            append("HTTP/1.1 101 Switching Protocols\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Accept: $acceptKey\r\n\r\n")
        }
        output.write(response.toByteArray(Charsets.UTF_8))
        output.flush()
        return true
    }

    private fun encodeTextFrame(text: String): ByteArray =
        encodeFrame(0x1, text.toByteArray(Charsets.UTF_8))

    private fun encodeFrame(opcode: Int, payload: ByteArray): ByteArray {
        val len = payload.size
        val out = ByteArrayOutputStream(len + 10)
        out.write(0x80 or (opcode and 0x0F))
        when {
            len <= 125 -> out.write(len)
            len <= 65535 -> {
                out.write(126)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(127)
                for (shift in 56 downTo 0 step 8) {
                    out.write(((len.toLong() shr shift) and 0xFF).toInt())
                }
            }
        }
        out.write(payload)
        return out.toByteArray()
    }
}
