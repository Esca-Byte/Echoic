package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BluetoothBehaviorSettings
import com.example.data.model.ScrobbleSettings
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

/**
 * Unified Car, Android Auto & Bluetooth card in Settings:
 * - Auto-Resume on Bluetooth audio connect
 * - Auto-Open Driving Mode on car/Bluetooth connect
 * - One-tap Launch Driving Mode button
 */
@Composable
fun BluetoothAndCarCard(
    settings: BluetoothBehaviorSettings,
    onSetAutoResume: (Boolean) -> Unit,
    onSetAutoDrivingMode: (Boolean) -> Unit,
    onOpenDrivingMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(0.75.dp, SubtleBorder.copy(alpha = 0.7f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_driving_mode_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(CyberCyan.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BluetoothAudio,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Car & Bluetooth",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = AlabasterWhite
                        )
                        Text(
                            text = "Android Auto ready · Bluetooth automation",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Button(
                    onClick = onOpenDrivingMode,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberCyan.copy(alpha = 0.18f),
                        contentColor = CyberCyan
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("settings_launch_driving_mode_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DirectionsCar,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Drive",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            HorizontalDivider(thickness = 0.6.dp, color = SubtleBorder.copy(alpha = 0.6f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Auto-Resume on Bluetooth",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Resume music when headphones or car audio connect",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
                Switch(
                    checked = settings.autoResumeOnConnect,
                    onCheckedChange = onSetAutoResume,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThemeOnPrimary,
                        checkedTrackColor = ElectricMint,
                        uncheckedThumbColor = MutedSlate,
                        uncheckedTrackColor = CarbonElevated,
                        uncheckedBorderColor = SubtleBorder
                    ),
                    modifier = Modifier.testTag("settings_bt_auto_resume_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Auto-Open Driving Mode",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Switch to Driving Mode on Bluetooth audio connect",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
                Switch(
                    checked = settings.autoDrivingModeOnConnect,
                    onCheckedChange = onSetAutoDrivingMode,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThemeOnPrimary,
                        checkedTrackColor = CyberCyan,
                        uncheckedThumbColor = MutedSlate,
                        uncheckedTrackColor = CarbonElevated,
                        uncheckedBorderColor = SubtleBorder
                    ),
                    modifier = Modifier.testTag("settings_bt_auto_drive_switch")
                )
            }
        }
    }
}

/**
 * ListenBrainz & Last.fm Scrobbling Card + Setup Sheet.
 */
@Composable
fun ScrobblingSettingsCard(
    scrobbleSettings: ScrobbleSettings,
    pendingScrobbleCount: Int,
    onSaveScrobbleSettings: (ScrobbleSettings) -> Unit,
    onSignInLastFm: (String, String, String, String, (Boolean, String) -> Unit) -> Unit,
    onFlushPendingScrobbles: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSetupSheet by remember { mutableStateOf(false) }

    val statusText = buildList {
        if (scrobbleSettings.listenBrainzEnabled && scrobbleSettings.listenBrainzToken.isNotBlank()) {
            add("ListenBrainz")
        }
        if (scrobbleSettings.isLastFmConfigured) {
            val user = scrobbleSettings.lastFmUsername.ifBlank { "Last.fm" }
            add("Last.fm ($user)")
        }
    }.joinToString(" · ").ifBlank { "ListenBrainz & Last.fm off" }

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(0.75.dp, SubtleBorder.copy(alpha = 0.7f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_scrobbling_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (scrobbleSettings.hasAnyActiveService) ElectricMint.copy(alpha = 0.16f)
                                else CarbonElevated
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Radio,
                            contentDescription = null,
                            tint = if (scrobbleSettings.hasAnyActiveService) ElectricMint else MutedSlate,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Scrobbling",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = AlabasterWhite
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (scrobbleSettings.hasAnyActiveService) ElectricMint else MutedSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showSetupSheet = true },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.75.dp, SubtleBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonElevated,
                        contentColor = AlabasterWhite
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("settings_configure_scrobble_button")
                ) {
                    Text(
                        text = "Configure",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }

            if (pendingScrobbleCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$pendingScrobbleCount offline scrobble${if (pendingScrobbleCount == 1) "" else "s"} queued",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = CyberCyan
                    )
                    Text(
                        text = "Sync Now",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = ElectricMint,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onFlushPendingScrobbles)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }

    if (showSetupSheet) {
        ScrobblingSetupBottomSheet(
            initial = scrobbleSettings,
            onSave = { updated ->
                onSaveScrobbleSettings(updated)
                showSetupSheet = false
            },
            onSignInLastFm = onSignInLastFm,
            onDismiss = { showSetupSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScrobblingSetupBottomSheet(
    initial: ScrobbleSettings,
    onSave: (ScrobbleSettings) -> Unit,
    onSignInLastFm: (String, String, String, String, (Boolean, String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var lbEnabled by remember(initial) { mutableStateOf(initial.listenBrainzEnabled) }
    var lbToken by remember(initial) { mutableStateOf(initial.listenBrainzToken) }

    var lfmEnabled by remember(initial) { mutableStateOf(initial.lastFmEnabled) }
    var lfmApiKey by remember(initial) { mutableStateOf(initial.lastFmApiKey) }
    var lfmApiSecret by remember(initial) { mutableStateOf(initial.lastFmApiSecret) }
    var lfmUsername by remember(initial) { mutableStateOf(initial.lastFmUsername) }
    var lfmPassword by remember { mutableStateOf("") }
    var lfmSessionKey by remember(initial) { mutableStateOf(initial.lastFmSessionKey) }
    var isSigningInLastFm by remember { mutableStateOf(false) }
    var lastFmStatusMsg by remember { mutableStateOf<String?>(null) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = CarbonElevated,
        unfocusedContainerColor = CarbonElevated,
        focusedBorderColor = ElectricMint,
        unfocusedBorderColor = SubtleBorder,
        focusedTextColor = AlabasterWhite,
        unfocusedTextColor = AlabasterWhite,
        cursorColor = ElectricMint
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CarbonSurface,
        contentColor = AlabasterWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("scrobbling_setup_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Scrobbling Setup",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = AlabasterWhite
            )

            // 1. ListenBrainz
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "ListenBrainz",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Paste your User Token from listenbrainz.org/settings",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
                Switch(
                    checked = lbEnabled,
                    onCheckedChange = { lbEnabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThemeOnPrimary,
                        checkedTrackColor = ElectricMint
                    ),
                    modifier = Modifier.testTag("scrobble_lb_switch")
                )
            }

            if (lbEnabled) {
                OutlinedTextField(
                    value = lbToken,
                    onValueChange = { lbToken = it },
                    label = { Text("ListenBrainz User Token") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scrobble_lb_token_input")
                )
            }

            HorizontalDivider(thickness = 0.6.dp, color = SubtleBorder.copy(alpha = 0.6f))

            // 2. Last.fm
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "Last.fm",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = if (lfmSessionKey.isNotBlank()) "Signed in · Session ready" else "Direct on-device API scrobbling",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lfmSessionKey.isNotBlank()) ElectricMint else MutedSlate
                    )
                }
                Switch(
                    checked = lfmEnabled,
                    onCheckedChange = { lfmEnabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThemeOnPrimary,
                        checkedTrackColor = ElectricMint
                    ),
                    modifier = Modifier.testTag("scrobble_lfm_switch")
                )
            }

            if (lfmEnabled) {
                OutlinedTextField(
                    value = lfmApiKey,
                    onValueChange = { lfmApiKey = it },
                    label = { Text("Last.fm API Key") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = lfmApiSecret,
                    onValueChange = { lfmApiSecret = it },
                    label = { Text("Last.fm Shared Secret") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = lfmUsername,
                    onValueChange = { lfmUsername = it },
                    label = { Text("Last.fm Username") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = lfmPassword,
                    onValueChange = { lfmPassword = it },
                    label = { Text("Password (used once to fetch session)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = {
                        isSigningInLastFm = true
                        lastFmStatusMsg = null
                        onSignInLastFm(lfmUsername, lfmPassword, lfmApiKey, lfmApiSecret) { ok, resultOrError ->
                            isSigningInLastFm = false
                            if (ok) {
                                lfmSessionKey = resultOrError
                                lfmPassword = ""
                                lastFmStatusMsg = "Connected to Last.fm"
                            } else {
                                lastFmStatusMsg = resultOrError
                            }
                        }
                    },
                    enabled = !isSigningInLastFm && lfmUsername.isNotBlank() && lfmPassword.isNotBlank() &&
                        lfmApiKey.isNotBlank() && lfmApiSecret.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isSigningInLastFm) {
                        CircularProgressIndicator(
                            color = ElectricMint,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connecting...")
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.CloudUpload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign in to Last.fm")
                    }
                }

                lastFmStatusMsg?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (msg.startsWith("Connected")) ElectricMint else SunsetCoral
                    )
                }
            }

            Button(
                onClick = {
                    onSave(
                        ScrobbleSettings(
                            listenBrainzEnabled = lbEnabled,
                            listenBrainzToken = lbToken.trim(),
                            lastFmEnabled = lfmEnabled,
                            lastFmApiKey = lfmApiKey.trim(),
                            lastFmApiSecret = lfmApiSecret.trim(),
                            lastFmSessionKey = lfmSessionKey.trim(),
                            lastFmUsername = lfmUsername.trim()
                        )
                    )
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricMint,
                    contentColor = ThemeOnPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .testTag("scrobble_save_button")
            ) {
                Text("Save Scrobbling Settings", fontWeight = FontWeight.Bold)
            }
        }
    }
}
