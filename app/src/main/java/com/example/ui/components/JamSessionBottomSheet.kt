package com.example.ui.components

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.jam.BluetoothJamTransport
import com.example.jam.JamConnectionState
import com.example.jam.JamLinkType
import com.example.jam.JamProtocolUtils
import com.example.jam.JamUiState
import com.example.jam.NearbyJamRoom
import com.example.jam.PairedBluetoothPeer
import com.example.ui.theme.AlabasterWhite
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SunsetCoral
import com.example.ui.theme.ThemeOnPrimary
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JamSessionBottomSheet(
    jamState: JamUiState,
    onStartHost: (String) -> Unit,
    onJoinByCodeOrLink: (String, String) -> Unit,
    onJoinNearbyRoom: (NearbyJamRoom, String) -> Unit,
    onJoinBluetoothHost: (PairedBluetoothPeer, String) -> Unit = { _, _ -> },
    onRefreshBluetoothState: () -> Unit = {},
    onSetAllowGuestControl: (Boolean) -> Unit,
    onSetManualSyncTrimMs: (Long) -> Unit,
    onLeaveOrEndJam: () -> Unit,
    onStartNearbyDiscovery: () -> Unit,
    onStopNearbyDiscovery: () -> Unit,
    onCopyCodeFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val requiredBtPermission = remember { BluetoothJamTransport.requiredBluetoothPermission() }
    var showPermissionDialog by remember {
        mutableStateOf(requiredBtPermission != null && !jamState.hasBluetoothPermission)
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onRefreshBluetoothState()
    }

    LaunchedEffect(jamState.hasBluetoothPermission) {
        if (jamState.hasBluetoothPermission) {
            showPermissionDialog = false
        }
    }

    DisposableEffect(Unit) {
        onStartNearbyDiscovery()
        onDispose { onStopNearbyDiscovery() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CarbonSurface,
        contentColor = AlabasterWhite
    ) {
        JamSessionSheetContent(
            jamState = jamState,
            onStartHost = onStartHost,
            onJoinByCodeOrLink = onJoinByCodeOrLink,
            onJoinNearbyRoom = onJoinNearbyRoom,
            onJoinBluetoothHost = onJoinBluetoothHost,
            onRequestBluetoothPermission = {
                if (requiredBtPermission != null) {
                    btPermissionLauncher.launch(requiredBtPermission)
                } else {
                    onRefreshBluetoothState()
                }
            },
            onSetAllowGuestControl = onSetAllowGuestControl,
            onSetManualSyncTrimMs = onSetManualSyncTrimMs,
            onLeaveOrEndJam = onLeaveOrEndJam,
            onCopyCodeFeedback = onCopyCodeFeedback
        )
    }

    if (showPermissionDialog && requiredBtPermission != null) {
        JamPermissionDialog(
            onAllow = {
                showPermissionDialog = false
                btPermissionLauncher.launch(requiredBtPermission)
            },
            onDismiss = { showPermissionDialog = false }
        )
    }
}

@Composable
internal fun JamPermissionDialog(
    onAllow: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CarbonSurface,
        titleContentColor = AlabasterWhite,
        textContentColor = MutedSlate,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Bluetooth,
                contentDescription = null,
                tint = ElectricMint,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Allow Nearby Devices?",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = AlabasterWhite
            )
        },
        text = {
            Text(
                text = "Room Jam needs Nearby Devices (Bluetooth) permission to sync phones directly in the same room — even on hostel or public Wi-Fi where routers block Wi-Fi connections. No location or personal data is collected.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlate
            )
        },
        confirmButton = {
            Button(
                onClick = onAllow,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = ThemeOnPrimary
                ),
                modifier = Modifier.testTag("jam_permission_dialog_allow")
            ) {
                Text(
                    text = "Allow",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("jam_permission_dialog_dismiss")
            ) {
                Text(text = "Not Now", color = MutedSlate)
            }
        },
        modifier = Modifier.testTag("jam_permission_dialog")
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JamSessionSheetContent(
    jamState: JamUiState,
    onStartHost: (String) -> Unit,
    onJoinByCodeOrLink: (String, String) -> Unit,
    onJoinNearbyRoom: (NearbyJamRoom, String) -> Unit,
    onJoinBluetoothHost: (PairedBluetoothPeer, String) -> Unit = { _, _ -> },
    onRequestBluetoothPermission: () -> Unit = {},
    onSetAllowGuestControl: (Boolean) -> Unit,
    onSetManualSyncTrimMs: (Long) -> Unit = {},
    onLeaveOrEndJam: () -> Unit,
    onCopyCodeFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var nicknameInput by remember(jamState.displayName) { mutableStateOf(jamState.displayName) }
    var joinInput by remember { mutableStateOf("") }
    var showQrCode by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
            .testTag("jam_session_sheet_content"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (jamState.isActive) ElectricMint.copy(alpha = 0.16f)
                            else CyberCyan.copy(alpha = 0.14f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Group,
                        contentDescription = null,
                        tint = if (jamState.isActive) ElectricMint else CyberCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = if (jamState.isActive) "Room Jam Live" else "Room Jam",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = if (jamState.isActive) {
                            jamState.statusText.ifBlank { "${jamState.listenerCount} phones synced in room" }
                        } else {
                            "Sync phones on the same Wi-Fi or Hotspot for room sound"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (jamState.isActive) ElectricMint else MutedSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (jamState.isActive) {
                Surface(
                    color = ElectricMint.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.6.dp, ElectricMint.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = if (jamState.isHost) "HOST" else "SPEAKER",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ElectricMint,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }

        if (!jamState.errorMessage.isNullOrBlank()) {
            Surface(
                color = SunsetCoral.copy(alpha = 0.12f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.6.dp, SunsetCoral.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = jamState.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = SunsetCoral,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        if (jamState.isActive) {
            val formattedCode = JamProtocolUtils.formatRoomCodeForDisplay(jamState.roomCode)
            Surface(
                color = CarbonElevated,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(0.75.dp, ElectricMint.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("jam_active_room_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "ROOM CODE",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MutedSlate
                            )
                            Text(
                                text = formattedCode,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = ElectricMint,
                                modifier = Modifier.testTag("jam_room_code_text")
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val copyValue = jamState.lanHostAddress.ifBlank { formattedCode }
                                    clipboard.setText(AnnotatedString(copyValue))
                                    onCopyCodeFeedback("Copied $copyValue")
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.75.dp, SubtleBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy room address",
                                    tint = AlabasterWhite,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    val shareText = buildString {
                                        append("Join my Echoic Room Jam on Wi-Fi! Code: $formattedCode")
                                        if (jamState.inviteUri.isNotBlank()) {
                                            append("\n${jamState.inviteUri}")
                                        }
                                    }
                                    runCatching {
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                        }
                                        context.startActivity(Intent.createChooser(sendIntent, "Share Room Jam"))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.75.dp, CyberCyan.copy(alpha = 0.5f)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .testTag("jam_share_invite_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Share,
                                    contentDescription = null,
                                    tint = CyberCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Share",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = CyberCyan
                                )
                            }
                        }
                    }

                    // Local LAN Address & Sync Telemetry
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (jamState.activeLinkType == JamLinkType.BLUETOOTH) {
                                    Icons.Outlined.Bluetooth
                                } else {
                                    Icons.Outlined.Wifi
                                },
                                contentDescription = null,
                                tint = CyberCyan,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = when {
                                    jamState.isHost && jamState.isBluetoothHostListening && jamState.lanHostAddress.isNotBlank() ->
                                        "Wi-Fi (${jamState.lanHostAddress}) + Bluetooth"
                                    jamState.activeLinkType == JamLinkType.BLUETOOTH ->
                                        "Bluetooth Direct · ${jamState.hostName.ifBlank { "Room Sync" }}"
                                    jamState.lanHostAddress.isNotBlank() ->
                                        "Wi-Fi · ${jamState.lanHostAddress}"
                                    else -> "Local Room Sync"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MutedSlate,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (jamState.isGuest && jamState.connectionState == JamConnectionState.CONNECTED) {
                            val syncLabel = if (jamState.estimatedDriftMs <= JamProtocolUtils.DRIFT_IGNORE_THRESHOLD_MS) {
                                "Locked · ${jamState.estimatedDriftMs} ms"
                            } else {
                                "Syncing · ${jamState.estimatedDriftMs} ms"
                            }
                            Text(
                                text = syncLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = if (jamState.estimatedDriftMs <= JamProtocolUtils.DRIFT_IGNORE_THRESHOLD_MS) {
                                    ElectricMint
                                } else {
                                    CyberCyan
                                }
                            )
                        }
                    }

                    // On-Device QR Code Toggle & Preview
                    if (jamState.inviteUri.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showQrCode = !showQrCode }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.QrCode2,
                                    contentDescription = null,
                                    tint = AlabasterWhite,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (showQrCode) "Hide Room QR Code" else "Show Room QR Code",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = AlabasterWhite
                                )
                            }
                        }

                        if (showQrCode) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    color = Color.White,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("jam_qr_code_box")
                                ) {
                                    QrCodeCanvas(
                                        content = jamState.inviteUri,
                                        size = 156.dp,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Host Control Switch OR Guest Speaker Sync Micro-Trim
            if (jamState.isHost) {
                Surface(
                    color = CarbonElevated,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(0.6.dp, SubtleBorder.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Allow guests to control playback",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = AlabasterWhite
                            )
                            Text(
                                text = "Everyone can always add songs to the room queue",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlate
                            )
                        }
                        Switch(
                            checked = jamState.allowGuestPlaybackControl,
                            onCheckedChange = onSetAllowGuestControl,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ThemeOnPrimary,
                                checkedTrackColor = ElectricMint,
                                uncheckedThumbColor = MutedSlate,
                                uncheckedTrackColor = CarbonSurface
                            ),
                            modifier = Modifier.testTag("jam_guest_control_switch")
                        )
                    }
                }
            } else {
                Surface(
                    color = CarbonElevated,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(0.6.dp, SubtleBorder.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Speaker Sync Fine-Tune",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = AlabasterWhite
                            )
                            Text(
                                text = "${if (jamState.manualSyncTrimMs > 0) "+" else ""}${jamState.manualSyncTrimMs} ms",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = ElectricMint
                            )
                        }
                        Text(
                            text = "Nudge if this phone's speaker or Bluetooth sounds slightly early or late",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlate
                        )
                        Slider(
                            value = jamState.manualSyncTrimMs.toFloat(),
                            onValueChange = { raw ->
                                val stepped = ((raw / 10f).roundToInt() * 10L).coerceIn(-250L, 250L)
                                onSetManualSyncTrimMs(stepped)
                            },
                            valueRange = -250f..250f,
                            steps = 49,
                            colors = SliderDefaults.colors(
                                thumbColor = ElectricMint,
                                activeTrackColor = ElectricMint,
                                inactiveTrackColor = CarbonSurface
                            ),
                            modifier = Modifier.testTag("jam_sync_trim_slider")
                        )
                    }
                }
            }

            // Connected Room Speakers
            if (jamState.peers.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Synced Phones (${jamState.peers.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AlabasterWhite
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        jamState.peers.forEach { peer ->
                            Surface(
                                color = if (peer.isHost) ElectricMint.copy(alpha = 0.14f) else CarbonElevated,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    width = 0.6.dp,
                                    color = if (peer.isHost) ElectricMint.copy(alpha = 0.45f) else SubtleBorder
                                )
                            ) {
                                Text(
                                    text = if (peer.isHost) "${peer.displayName} (Host)" else peer.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (peer.isHost) ElectricMint else AlabasterWhite,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onLeaveOrEndJam,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.85.dp, SunsetCoral.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = SunsetCoral.copy(alpha = 0.12f),
                    contentColor = SunsetCoral
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("jam_leave_end_button")
            ) {
                Text(
                    text = if (jamState.isHost) "End Room Jam" else "Leave Room Jam",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
        } else {
            // Idle State: Nickname + 1-tap Start Room Jam + Nearby Discovery + Join Address/Code
            OutlinedTextField(
                value = nicknameInput,
                onValueChange = { nicknameInput = it.take(24) },
                label = { Text("Device Name", color = MutedSlate) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CarbonElevated,
                    unfocusedContainerColor = CarbonElevated,
                    focusedBorderColor = ElectricMint,
                    unfocusedBorderColor = SubtleBorder,
                    focusedTextColor = AlabasterWhite,
                    unfocusedTextColor = AlabasterWhite,
                    cursorColor = ElectricMint
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { onStartHost(nicknameInput) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = ThemeOnPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("jam_start_host_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Wifi,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Start Room Jam (Wi-Fi + Bluetooth)",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }

            // Bluetooth Direct Sync (Bypasses Hostel / College / Public Wi-Fi AP Isolation!)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Bluetooth,
                            contentDescription = null,
                            tint = ElectricMint,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Bluetooth Direct (Best for Hostel Wi-Fi)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = AlabasterWhite
                        )
                    }
                }

                when {
                    !jamState.hasBluetoothPermission -> {
                        Surface(
                            color = CarbonElevated,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.6.dp, ElectricMint.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("jam_bt_permission_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Bypasses Hostel/Public Wi-Fi router blocks using direct Bluetooth sync.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MutedSlate,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 10.dp)
                                )
                                Button(
                                    onClick = onRequestBluetoothPermission,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricMint,
                                        contentColor = ThemeOnPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("jam_bt_grant_button")
                                ) {
                                    Text(
                                        text = "Enable",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                    }

                    !jamState.isBluetoothEnabled -> {
                        Surface(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                }
                            },
                            color = CarbonElevated,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.5.dp, SubtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Turn on Bluetooth & pair the Host phone once to sync on any Hostel/Public Wi-Fi (tap to open Bluetooth settings).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlate,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }

                    jamState.pairedBluetoothDevices.isEmpty() -> {
                        Surface(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                }
                            },
                            color = CarbonElevated,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.5.dp, SubtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Pair both phones in Android Bluetooth Settings once, then tap the Host phone here to lock sync.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlate,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }

                    else -> {
                        jamState.pairedBluetoothDevices.take(15).forEach { peer ->
                            Surface(
                                onClick = { onJoinBluetoothHost(peer, nicknameInput) },
                                color = CarbonElevated,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.75.dp, ElectricMint.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("jam_bt_peer_${peer.address}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = peer.name,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = AlabasterWhite
                                        )
                                        Text(
                                            text = "Paired phone · Tap when hosting Jam",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MutedSlate
                                        )
                                    }
                                    Text(
                                        text = "Sync",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = ElectricMint
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Nearby Wi-Fi Auto-Discovered Rooms
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Nearby in Room",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = AlabasterWhite
                    )
                    if (jamState.isDiscoveringNearby) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CircularProgressIndicator(
                                color = CyberCyan,
                                strokeWidth = 1.8.dp,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Scanning Wi-Fi...",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyberCyan
                            )
                        }
                    }
                }

                if (jamState.nearbyRooms.isEmpty()) {
                    Surface(
                        color = CarbonElevated.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.5.dp, SubtleBorder.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Connect all phones to the same Wi-Fi or one phone's Hotspot. Active rooms appear here automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlate,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                } else {
                    jamState.nearbyRooms.forEach { room ->
                        Surface(
                            onClick = { onJoinNearbyRoom(room, nicknameInput) },
                            color = CarbonElevated,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.75.dp, CyberCyan.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("jam_nearby_room_${room.roomCode}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${room.hostName}'s Room Jam",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = AlabasterWhite
                                    )
                                    Text(
                                        text = "Code ${JamProtocolUtils.formatRoomCodeForDisplay(room.roomCode)} · ${room.hostIp}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = MutedSlate
                                    )
                                }
                                Text(
                                    text = "Join",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = CyberCyan
                                )
                            }
                        }
                    }
                }
            }

            // Join with Host IP:Port, Room Code, or Invite Link
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Join with Link or Host IP",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = AlabasterWhite
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = joinInput,
                        onValueChange = { joinInput = it },
                        placeholder = {
                            Text(
                                text = "192.168.1.24:8765 or link",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlate.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = CarbonElevated,
                            unfocusedContainerColor = CarbonElevated,
                            focusedBorderColor = CyberCyan,
                            unfocusedBorderColor = SubtleBorder,
                            focusedTextColor = AlabasterWhite,
                            unfocusedTextColor = AlabasterWhite,
                            cursorColor = CyberCyan
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("jam_join_code_input")
                    )

                    Button(
                        onClick = { onJoinByCodeOrLink(joinInput, nicknameInput) },
                        enabled = joinInput.trim().length >= 4,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyberCyan,
                            contentColor = ThemeOnPrimary
                        ),
                        modifier = Modifier
                            .heightIn(min = 52.dp)
                            .testTag("jam_join_submit_button")
                    ) {
                        Text(
                            text = "Join",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QrCodeCanvas(
    content: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val bitMatrix: BitMatrix? = remember(content) {
        runCatching {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 64, 64, hints)
        }.getOrNull()
    }
    Canvas(modifier = modifier.size(size)) {
        val matrix = bitMatrix ?: return@Canvas
        val cols = matrix.width
        val rows = matrix.height
        if (cols <= 0 || rows <= 0) return@Canvas
        val cellW = this.size.width / cols
        val cellH = this.size.height / rows
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                if (matrix.get(x, y)) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * cellW, y * cellH),
                        size = Size(cellW + 0.5f, cellH + 0.5f)
                    )
                }
            }
        }
    }
}
