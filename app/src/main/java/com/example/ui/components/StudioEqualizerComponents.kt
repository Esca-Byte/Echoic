package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AppThemeState
import com.example.data.model.AppUpdateInfo
import com.example.data.model.AudioQualitySettings
import com.example.data.model.BluetoothBehaviorSettings
import com.example.data.model.EqualizerBand
import com.example.data.model.EqualizerState
import com.example.data.model.ScrobbleSettings
import com.example.data.model.StorageBreakdownData
import com.example.data.model.StreamingQualityMode
import com.example.data.model.StudioThemePreset
import com.example.jam.JamProtocolUtils
import com.example.jam.JamUiState
import com.example.ui.theme.AlabasterWhite
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DimSlate
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalMotionConfig
import com.example.ui.theme.MotionTokens
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.PitchBlack
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.ThemeOnPrimary
import com.example.ui.theme.resolveStudioPalette
import com.example.ui.theme.tactileSquashPress
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class SettingsCategory(
    val title: String,
    val tagKey: String,
    val icon: ImageVector
) {
    APPEARANCE("Appearance", "appearance", Icons.Outlined.Palette),
    PLAYBACK("Playback", "playback", Icons.Outlined.Tune),
    EQUALIZER("Equalizer", "equalizer", Icons.Outlined.Equalizer),
    AUDIO_QUALITY("Audio quality", "audio_quality", Icons.Outlined.GraphicEq),
    CAR_BLUETOOTH("Car and Bluetooth", "car_bluetooth", Icons.Outlined.DirectionsCar),
    JAM_SCROBBLING("Jam and scrobbling", "jam_scrobbling", Icons.Outlined.Group),
    BACKUP_UPDATES("Backup and about", "backup_updates", Icons.Outlined.Info)
}

/**
 * Spotify-inspired Settings Hub with 7 clean borderless categories and dedicated sub-screens.
 */
@Composable
fun StudioEqualizerConsole(
    equalizerState: EqualizerState,
    innerPadding: PaddingValues,
    onSetEqEnabled: (Boolean) -> Unit,
    onSetBandLevel: (Short, Short) -> Unit,
    onSetBassBoost: (Int) -> Unit,
    onApplyPreset: (String) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetPitch: (Float) -> Unit,
    playbackSpeed: Float = equalizerState.playbackSpeed,
    playbackPitch: Float = equalizerState.playbackPitch,
    onSetCrossfadeSeconds: (Int) -> Unit = {},
    onSetGaplessPlayback: (Boolean) -> Unit = {},
    onSetLoudnessNormalizationEnabled: (Boolean) -> Unit = {},
    onSetLoudnessTargetGainMb: (Int) -> Unit = {},
    onSetSponsorBlockEnabled: (Boolean) -> Unit = {},
    onExportLibraryBackup: (Uri) -> Unit = {},
    onImportLibraryBackup: (Uri) -> Unit = {},
    bluetoothSettings: BluetoothBehaviorSettings = BluetoothBehaviorSettings(),
    onSetAutoResumeOnBluetooth: (Boolean) -> Unit = {},
    onSetAutoDrivingModeOnBluetooth: (Boolean) -> Unit = {},
    scrobbleSettings: ScrobbleSettings = ScrobbleSettings(),
    pendingScrobbleCount: Int = 0,
    onSaveScrobbleSettings: (ScrobbleSettings) -> Unit = {},
    onSignInLastFm: (String, String, String, String, (Boolean, String) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onFlushPendingScrobbles: () -> Unit = {},
    jamState: JamUiState = JamUiState(),
    onOpenJam: () -> Unit = {},
    themeState: AppThemeState = AppThemeState(),
    onSelectThemePreset: (StudioThemePreset) -> Unit = {},
    onSetAmoledPureBlack: (Boolean) -> Unit = {},
    onSetDynamicArtworkTint: (Boolean) -> Unit = {},
    audioQualitySettings: AudioQualitySettings = AudioQualitySettings(),
    onSelectStreamingQualityMode: (StreamingQualityMode) -> Unit = {},
    storageBreakdown: StorageBreakdownData = StorageBreakdownData(),
    onRefreshStorageBreakdown: () -> Unit = {},
    onClearCache: () -> Unit = {},
    appUpdateInfo: AppUpdateInfo = AppUpdateInfo(),
    onCheckForUpdates: () -> Unit = {},
    onOpenDrivingMode: () -> Unit = {},
    selectedTasteGenres: List<String> = emptyList(),
    onOpenTasteEditor: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    val eqPresets = remember {
        listOf(
            "Studio Warmth",
            "Bass Boost",
            "Desi Bass",
            "Vocal Clarity",
            "Treble Sparkle",
            "Late Night",
            "Flat"
        )
    }

    var activeCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    val activeCategory = remember(activeCategoryName) {
        activeCategoryName?.let { name -> SettingsCategory.entries.firstOrNull { it.name == name } }
    }

    BackHandler(enabled = activeCategory != null) {
        activeCategoryName = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PitchBlack)
            .padding(innerPadding)
    ) {
        AnimatedContent(
            targetState = activeCategory,
            transitionSpec = {
                if (targetState != null) {
                    (slideInHorizontally(tween(220)) { it / 4 } + fadeIn(tween(180)))
                        .togetherWith(fadeOut(tween(130)))
                } else {
                    (slideInHorizontally(tween(200)) { -it / 5 } + fadeIn(tween(180)))
                        .togetherWith(fadeOut(tween(130)))
                }
            },
            label = "settings_hub_navigation",
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter)
        ) { category ->
            if (category == null) {
                // Clean Spotify-style Settings Hub List
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("settings_eq_lazy_column"),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 32.dp)
                ) {
                    item(key = "settings_editorial_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .padding(bottom = 10.dp)
                                .testTag("settings_editorial_header")
                        ) {
                            Text(
                                text = "Settings",
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = AlabasterWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Subtle Update Available banner at top ONLY when a newer GitHub release exists
                    if (appUpdateInfo.isUpdateAvailable) {
                        item(key = "settings_update_banner_top") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                AppUpdateCheckerCard(
                                    updateInfo = appUpdateInfo,
                                    onCheckForUpdates = onCheckForUpdates
                                )
                            }
                        }
                    }

                    items(
                        items = SettingsCategory.entries,
                        key = { "settings_hub_row_${it.tagKey}" }
                    ) { item ->
                        val subtitle = when (item) {
                            SettingsCategory.APPEARANCE ->
                                "${themeState.selectedTheme.displayName} • Pure black • Artwork tint"
                            SettingsCategory.PLAYBACK ->
                                "Crossfade • Gapless • Loudness • SponsorBlock"
                            SettingsCategory.EQUALIZER -> if (equalizerState.isEnabled) {
                                "On • ${equalizerState.activePreset} • Bass boost"
                            } else {
                                "5-band EQ • Presets • Bass boost"
                            }
                            SettingsCategory.AUDIO_QUALITY ->
                                "${audioQualitySettings.wifiQuality.label} • Data saver"
                            SettingsCategory.CAR_BLUETOOTH ->
                                "Driving Mode • Auto-resume • Android Auto"
                            SettingsCategory.JAM_SCROBBLING -> if (jamState.isActive) {
                                "Jam live (${jamState.listenerCount}) • ListenBrainz • Last.fm"
                            } else {
                                "Listen Together • ListenBrainz • Last.fm"
                            }
                            SettingsCategory.BACKUP_UPDATES ->
                                "JSON & M3U backup • v${appUpdateInfo.currentVersionName} • GitHub"
                        }
                        val accentHighlight = (item == SettingsCategory.JAM_SCROBBLING && jamState.isActive) ||
                            (item == SettingsCategory.EQUALIZER && equalizerState.isEnabled)

                        SettingsHubRow(
                            icon = item.icon,
                            title = item.title,
                            subtitle = subtitle,
                            isHighlighted = accentHighlight,
                            onClick = { activeCategoryName = item.name },
                            modifier = Modifier.testTag("settings_category_${item.tagKey}")
                        )
                    }

                    item(key = "settings_hub_version_footer") {
                        Text(
                            text = "Echoic v${appUpdateInfo.currentVersionName}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MutedSlate.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp, bottom = 8.dp)
                        )
                    }
                }
            } else {
                // Dedicated Sub-Screen with ← Back Header
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SoftTonalCircleIconButton(
                            icon = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back to Settings",
                            onClick = { activeCategoryName = null },
                            size = 40.dp,
                            iconSize = 20.dp,
                            inactiveTint = AlabasterWhite,
                            containerColor = Color.Transparent,
                            modifier = Modifier.testTag("settings_subscreen_back_button")
                        )
                        Text(
                            text = category.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = AlabasterWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider(color = SubtleBorder.copy(alpha = 0.45f))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                            .testTag("settings_subscreen_lazy_column"),
                        contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        when (category) {
                            SettingsCategory.APPEARANCE -> {
                                item(key = "studio_appearance_themes") {
                                    AppearanceAndThemesCard(
                                        themeState = themeState,
                                        onSelectThemePreset = onSelectThemePreset,
                                        onSetAmoledPureBlack = onSetAmoledPureBlack,
                                        onSetDynamicArtworkTint = onSetDynamicArtworkTint
                                    )
                                }
                                item(key = "studio_music_taste_profile_card") {
                                    MusicTasteSettingsCard(
                                        selectedTasteGenres = selectedTasteGenres,
                                        onOpenTasteEditor = onOpenTasteEditor
                                    )
                                }
                            }

                            SettingsCategory.PLAYBACK -> {
                                item(key = "studio_playback_dynamics_card") {
                                    PlaybackAndDynamicsCard(
                                        equalizerState = equalizerState,
                                        playbackSpeed = playbackSpeed,
                                        playbackPitch = playbackPitch,
                                        onSetCrossfadeSeconds = onSetCrossfadeSeconds,
                                        onSetGaplessPlayback = onSetGaplessPlayback,
                                        onSetLoudnessNormEnabled = onSetLoudnessNormalizationEnabled,
                                        onSetLoudnessGainMb = onSetLoudnessTargetGainMb,
                                        onSetSponsorBlockEnabled = onSetSponsorBlockEnabled,
                                        onSetSpeed = onSetSpeed,
                                        onSetPitch = onSetPitch
                                    )
                                }
                            }

                            SettingsCategory.AUDIO_QUALITY -> {
                                item(key = "studio_audio_quality_data_saver") {
                                    AudioQualityAndDataSaverCard(
                                        settings = audioQualitySettings,
                                        onSelectQualityMode = onSelectStreamingQualityMode
                                    )
                                }
                            }

                            SettingsCategory.CAR_BLUETOOTH -> {
                                item(key = "studio_driving_mode_card") {
                                    BluetoothAndCarCard(
                                        settings = bluetoothSettings,
                                        onSetAutoResume = onSetAutoResumeOnBluetooth,
                                        onSetAutoDrivingMode = onSetAutoDrivingModeOnBluetooth,
                                        onOpenDrivingMode = onOpenDrivingMode
                                    )
                                }
                            }

                            SettingsCategory.JAM_SCROBBLING -> {
                                item(key = "studio_jam_listen_together_card") {
                                    JamSettingsEntryCard(
                                        jamState = jamState,
                                        onOpenJam = onOpenJam
                                    )
                                }
                                item(key = "studio_scrobbling_card") {
                                    ScrobblingSettingsCard(
                                        scrobbleSettings = scrobbleSettings,
                                        pendingScrobbleCount = pendingScrobbleCount,
                                        onSaveScrobbleSettings = onSaveScrobbleSettings,
                                        onSignInLastFm = onSignInLastFm,
                                        onFlushPendingScrobbles = onFlushPendingScrobbles
                                    )
                                }
                            }

                            SettingsCategory.BACKUP_UPDATES -> {
                                item(key = "studio_backup_restore_card") {
                                    BackupAndRestoreCard(
                                        onExportBackup = onExportLibraryBackup,
                                        onImportBackup = onImportLibraryBackup
                                    )
                                }
                                item(key = "studio_app_update_card") {
                                    AppUpdateCheckerCard(
                                        updateInfo = appUpdateInfo,
                                        onCheckForUpdates = onCheckForUpdates
                                    )
                                }
                            }

                            SettingsCategory.EQUALIZER -> {
                                item(key = "studio_eq_header") {
                Surface(
                    color = CarbonSurface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(0.75.dp, SubtleBorder.copy(alpha = 0.75f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (equalizerState.isEnabled) ElectricMint.copy(alpha = 0.16f)
                                        else CarbonElevated
                                    )
                                    .border(
                                        width = 0.75.dp,
                                        color = if (equalizerState.isEnabled) ElectricMint.copy(alpha = 0.55f)
                                        else SubtleBorder,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Equalizer,
                                    contentDescription = null,
                                    tint = if (equalizerState.isEnabled) ElectricMint else MutedSlate,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Equalizer",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = AlabasterWhite
                                )
                                Text(
                                    text = if (equalizerState.isEnabled) "Custom sound profile enabled" else "Sound profile disabled",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (equalizerState.isEnabled) ElectricMint.copy(alpha = 0.85f) else MutedSlate
                                )
                            }
                        }

                        Switch(
                            checked = equalizerState.isEnabled,
                            onCheckedChange = onSetEqEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ThemeOnPrimary,
                                checkedTrackColor = ElectricMint,
                                uncheckedThumbColor = MutedSlate,
                                uncheckedTrackColor = CarbonElevated,
                                uncheckedBorderColor = SubtleBorder
                            ),
                            modifier = Modifier.testTag("studio_eq_master_switch")
                        )
                    }
                }
            }

            item(key = "studio_eq_presets_ribbon") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = if (equalizerState.isEnabled) 1f else 0.56f
                        }
                        .clip(RoundedCornerShape(22.dp))
                        .background(CarbonSurface)
                        .border(0.75.dp, SubtleBorder.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
                        .padding(vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SOUND PRESETS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp
                            ),
                            color = MutedSlate
                        )
                        Text(
                            text = if (equalizerState.isEnabled) equalizerState.activePreset.uppercase() else "BYPASSED",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (equalizerState.isEnabled) ElectricMint else MutedSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        eqPresets.forEach { preset ->
                            val isSelected = equalizerState.activePreset.equals(preset, ignoreCase = true)
                            val chipInteraction = remember { MutableInteractionSource() }
                            Surface(
                                color = if (isSelected && equalizerState.isEnabled) ElectricMint.copy(alpha = 0.16f) else CarbonElevated,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tactileSquashPress(
                                        interactionSource = chipInteraction,
                                        pressedScaleX = 0.96f,
                                        pressedScaleY = 0.94f
                                    )
                                    .clip(RoundedCornerShape(50))
                                    .border(
                                        width = if (isSelected) 1.dp else 0.5.dp,
                                        color = if (isSelected) ElectricMint else SubtleBorder.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(50)
                                    )
                                    .clickable(
                                        interactionSource = chipInteraction,
                                        indication = null,
                                        enabled = equalizerState.isEnabled
                                    ) {
                                        onApplyPreset(preset)
                                    }
                                    .semantics { selected = isSelected }
                                    .testTag("eq_preset_chip_${preset.lowercase().replace(" ", "_")}")
                            ) {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) ElectricMint else AlabasterWhite.copy(alpha = 0.88f),
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Live EQ Frequency Response Curve Graph + 5-Band Vertical Studio Faders Console
            item(key = "studio_eq_curve_and_vertical_faders") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = if (equalizerState.isEnabled) 1f else 0.62f
                        }
                        .clip(RoundedCornerShape(24.dp))
                        .background(CarbonSurface)
                        .border(0.75.dp, SubtleBorder.copy(alpha = 0.75f), RoundedCornerShape(24.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                tint = CyberCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "FREQUENCY BANDS",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                ),
                                color = AlabasterWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "-15dB .. +15dB",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MutedSlate
                            )

                            val hasNonFlatGain = equalizerState.bands.any { it.currentLevelMb.toInt() != 0 }
                            if (equalizerState.isEnabled && hasNonFlatGain) {
                                Text(
                                    text = "Reset",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = ElectricMint,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .background(ElectricMint.copy(alpha = 0.14f))
                                        .border(0.5.dp, ElectricMint.copy(alpha = 0.45f), RoundedCornerShape(50))
                                        .clickable {
                                            onApplyPreset("Flat")
                                            onSetBassBoost(0)
                                            onSetSpeed(1.0f)
                                            onSetPitch(1.0f)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("studio_eq_reset_flat_button")
                                )
                            }
                        }
                    }

                    // Live Spline Frequency Response Graph
                    StudioEqCurveGraph(
                        bands = equalizerState.bands,
                        isEnabled = equalizerState.isEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(136.dp)
                    )

                    // 5-Band Vertical Studio Faders Row
                    StudioVerticalFaderBank(
                        bands = equalizerState.bands,
                        isEnabled = equalizerState.isEnabled,
                        onSetBandLevel = onSetBandLevel,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = SubtleBorder.copy(alpha = 0.6f)
                    )

                    // Bass Boost Strength Slider
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "BASS BOOST",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                ),
                                color = AlabasterWhite
                            )
                            Text(
                                text = "${equalizerState.bassBoostStrength / 10}%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (equalizerState.isEnabled) ElectricMint else MutedSlate
                            )
                        }
                        Slider(
                            value = equalizerState.bassBoostStrength.toFloat(),
                            onValueChange = { onSetBassBoost(it.roundToInt()) },
                            enabled = equalizerState.isEnabled,
                            valueRange = 0f..1000f,
                            colors = SliderDefaults.colors(
                                thumbColor = ElectricMint,
                                activeTrackColor = ElectricMint,
                                inactiveTrackColor = CarbonElevated
                            ),
                            modifier = Modifier.testTag("studio_bass_boost_slider")
                        )
                    }
                }
            }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsHubRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isHighlighted) ElectricMint else AlabasterWhite.copy(alpha = 0.88f),
            modifier = Modifier.size(24.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = AlabasterWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isHighlighted) ElectricMint else MutedSlate,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MutedSlate.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun JamSettingsEntryCard(
    jamState: JamUiState,
    onOpenJam: () -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(
            width = if (jamState.isActive) 1.dp else 0.75.dp,
            color = if (jamState.isActive) ElectricMint.copy(alpha = 0.55f) else SubtleBorder.copy(alpha = 0.75f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_jam_entry_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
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
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (jamState.isActive) "Room Jam Live" else "Room Jam (Multi-Speaker)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = if (jamState.isActive) {
                            "Code ${JamProtocolUtils.formatRoomCodeForDisplay(jamState.roomCode)} · ${jamState.listenerCount} phones synced"
                        } else {
                            "Sync phones in the same room over Wi-Fi or Hotspot"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (jamState.isActive) ElectricMint else MutedSlate
                    )
                }
            }

            Button(
                onClick = onOpenJam,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (jamState.isActive) ElectricMint else CyberCyan,
                    contentColor = ThemeOnPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .testTag("settings_open_jam_button")
            ) {
                Text(
                    text = if (jamState.isActive) "Open Active Jam" else "Start or Join a Jam",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun MusicTasteSettingsCard(
    selectedTasteGenres: List<String>,
    onOpenTasteEditor: () -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(0.75.dp, SubtleBorder.copy(alpha = 0.75f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenTasteEditor)
            .testTag("settings_edit_taste_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ElectricMint.copy(alpha = 0.14f))
                        .border(0.75.dp, ElectricMint.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = ElectricMint,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Music Taste & Artists",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = if (selectedTasteGenres.isNotEmpty()) {
                            selectedTasteGenres.take(4).joinToString(" • ")
                        } else {
                            "Pick genres & favorite artists to tune Home & Mixes"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Surface(
                color = ElectricMint,
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("settings_edit_taste_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Edit",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = ThemeOnPrimary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = ThemeOnPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaybackAndDynamicsCard(
    equalizerState: EqualizerState,
    playbackSpeed: Float,
    playbackPitch: Float,
    onSetCrossfadeSeconds: (Int) -> Unit,
    onSetGaplessPlayback: (Boolean) -> Unit,
    onSetLoudnessNormEnabled: (Boolean) -> Unit,
    onSetLoudnessGainMb: (Int) -> Unit,
    onSetSponsorBlockEnabled: (Boolean) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetPitch: (Float) -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(0.75.dp, SubtleBorder.copy(alpha = 0.75f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_playback_dynamics_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(CyberCyan.copy(alpha = 0.14f))
                        .border(0.75.dp, CyberCyan.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = CyberCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Playback",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Volume balance, crossfade, gapless & speed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
            }

            HorizontalDivider(thickness = 0.6.dp, color = SubtleBorder.copy(alpha = 0.6f))

            // Loudness Normalization (Audio Dynamics)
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
                        text = "Loudness Normalization",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Keep quiet and loud tracks at a steady volume",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
                Switch(
                    checked = equalizerState.loudnessNormalizationEnabled,
                    onCheckedChange = onSetLoudnessNormEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThemeOnPrimary,
                        checkedTrackColor = ElectricMint,
                        uncheckedThumbColor = MutedSlate,
                        uncheckedTrackColor = CarbonElevated,
                        uncheckedBorderColor = SubtleBorder
                    ),
                    modifier = Modifier.testTag("settings_loudness_norm_switch")
                )
            }

            if (equalizerState.loudnessNormalizationEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Normalization Level",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedSlate
                        )
                        Text(
                            text = String.format(Locale.US, "+%.1f dB", equalizerState.loudnessTargetGainMb / 100f),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = ElectricMint
                        )
                    }
                    Slider(
                        value = equalizerState.loudnessTargetGainMb.toFloat(),
                        onValueChange = { onSetLoudnessGainMb(it.roundToInt()) },
                        valueRange = 0f..800f,
                        colors = SliderDefaults.colors(
                            thumbColor = ElectricMint,
                            activeTrackColor = ElectricMint,
                            inactiveTrackColor = CarbonElevated
                        ),
                        modifier = Modifier.testTag("settings_loudness_gain_slider")
                    )
                }
            }

            HorizontalDivider(thickness = 0.6.dp, color = SubtleBorder.copy(alpha = 0.6f))

            // Crossfade Slider (0s - 12s)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Crossfade Transitions",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = if (equalizerState.crossfadeSeconds == 0) "Off" else "${equalizerState.crossfadeSeconds}s",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (equalizerState.crossfadeSeconds > 0) CyberCyan else MutedSlate
                    )
                }
                Slider(
                    value = equalizerState.crossfadeSeconds.toFloat(),
                    onValueChange = { onSetCrossfadeSeconds(it.roundToInt()) },
                    valueRange = 0f..12f,
                    steps = 11,
                    colors = SliderDefaults.colors(
                        thumbColor = CyberCyan,
                        activeTrackColor = CyberCyan,
                        inactiveTrackColor = CarbonElevated
                    ),
                    modifier = Modifier.testTag("settings_crossfade_slider")
                )
            }

            // Gapless Playback Toggle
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
                        text = "Gapless Playback",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Seamless 0ms track transitions when crossfade is off",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
                Switch(
                    checked = equalizerState.gaplessPlayback,
                    onCheckedChange = onSetGaplessPlayback,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThemeOnPrimary,
                        checkedTrackColor = CyberCyan,
                        uncheckedThumbColor = MutedSlate,
                        uncheckedTrackColor = CarbonElevated,
                        uncheckedBorderColor = SubtleBorder
                    ),
                    modifier = Modifier.testTag("settings_gapless_switch")
                )
            }

            // SponsorBlock Auto-Skip Toggle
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
                        text = "Skip Non-Music Segments",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Auto-skip intros, outros & talking parts via SponsorBlock",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
                Switch(
                    checked = equalizerState.sponsorBlockEnabled,
                    onCheckedChange = onSetSponsorBlockEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThemeOnPrimary,
                        checkedTrackColor = ElectricMint,
                        uncheckedThumbColor = MutedSlate,
                        uncheckedTrackColor = CarbonElevated,
                        uncheckedBorderColor = SubtleBorder
                    ),
                    modifier = Modifier.testTag("settings_sponsorblock_switch")
                )
            }

            HorizontalDivider(thickness = 0.6.dp, color = SubtleBorder.copy(alpha = 0.6f))

            // Playback Speed & Pitch
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                            imageVector = Icons.Outlined.Speed,
                            contentDescription = null,
                            tint = ElectricMint,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Playback Speed",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = AlabasterWhite
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2fx", playbackSpeed),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (abs(playbackSpeed - 1f) > 0.02f) ElectricMint else MutedSlate
                        )
                        if (abs(playbackSpeed - 1f) > 0.02f || abs(playbackPitch - 1f) > 0.02f) {
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = ElectricMint,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .background(ElectricMint.copy(alpha = 0.14f))
                                    .clickable {
                                        onSetSpeed(1.0f)
                                        onSetPitch(1.0f)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Slider(
                    value = playbackSpeed,
                    onValueChange = { onSetSpeed((it * 20f).roundToInt() / 20f) },
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricMint,
                        activeTrackColor = ElectricMint,
                        inactiveTrackColor = CarbonElevated
                    ),
                    modifier = Modifier.testTag("settings_speed_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Pitch Shift",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = String.format(Locale.US, "%.2fx", playbackPitch),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (abs(playbackPitch - 1f) > 0.02f) CyberCyan else MutedSlate
                    )
                }
                Slider(
                    value = playbackPitch,
                    onValueChange = { onSetPitch((it * 20f).roundToInt() / 20f) },
                    valueRange = 0.75f..1.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = CyberCyan,
                        activeTrackColor = CyberCyan,
                        inactiveTrackColor = CarbonElevated
                    ),
                    modifier = Modifier.testTag("settings_pitch_slider")
                )
            }
        }
    }
}

@Composable
private fun BackupAndRestoreCard(
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit
) {
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportBackup(uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportBackup(uri)
    }

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(0.75.dp, SubtleBorder.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_backup_restore_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(ElectricMint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Backup,
                        contentDescription = null,
                        tint = ElectricMint,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "Backup & Restore",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Save or restore playlists, liked songs & M3U files",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { exportLauncher.launch("echoic-backup.json") },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricMint,
                        contentColor = ThemeOnPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .testTag("settings_export_backup_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FileUpload,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Export JSON",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }

                OutlinedButton(
                    onClick = {
                        importLauncher.launch(
                            arrayOf("application/json", "audio/x-mpegurl", "audio/mpegurl", "text/plain", "*/*")
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.75.dp, SubtleBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonElevated,
                        contentColor = AlabasterWhite
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .testTag("settings_import_backup_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FileDownload,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Restore / M3U",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}

/**
 * Live Cubic Bezier EQ Frequency Response Curve Graph
 */
@Composable
private fun StudioEqCurveGraph(
    bands: List<EqualizerBand>,
    isEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalMotionConfig.current.reduceMotion
    val animatedFractions = bands.map { band ->
        val range = (band.maxLevelMb - band.minLevelMb).coerceAtLeast(1)
        val norm = ((band.currentLevelMb - band.minLevelMb).toFloat() / range.toFloat()).coerceIn(0f, 1f)
        val state by animateFloatAsState(
            targetValue = if (isEnabled) norm else 0.5f,
            animationSpec = MotionTokens.gentleSpring(reduceMotion),
            label = "eqCurveNode_${band.index}"
        )
        state
    }

    val curveBorder = SubtleBorder
    val curvePrimary = ElectricMint
    val curveCyan = CyberCyan
    val curveViolet = NeonViolet
    val curveMuted = MutedSlate
    val curveDim = DimSlate
    val curveText = AlabasterWhite

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(PitchBlack.copy(alpha = 0.78f))
            .border(0.75.dp, curveBorder.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centerY = h * 0.5f

            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

            // Reference Horizontal Grid Lines (+15dB, +7.5dB, 0dB, -7.5dB, -15dB)
            val gridRatios = listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f)
            gridRatios.forEachIndexed { idx, ratio ->
                val y = h * ratio
                val isZeroLine = idx == 2
                drawLine(
                    color = if (isZeroLine) curveBorder.copy(alpha = 0.9f) else curveBorder.copy(alpha = 0.38f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = if (isZeroLine) 1.2.dp.toPx() else 0.75.dp.toPx(),
                    pathEffect = if (isZeroLine) null else dashEffect
                )
            }

            if (animatedFractions.isEmpty()) return@Canvas

            val count = animatedFractions.size
            val points = List(count) { i ->
                val x = if (count == 1) w / 2f else {
                    val horizontalPad = w * 0.08f
                    horizontalPad + (w - horizontalPad * 2f) * (i.toFloat() / (count - 1).toFloat())
                }
                // fraction 1.0 -> top (0.10 * h), fraction 0.0 -> bottom (0.90 * h)
                val y = h * (0.90f - animatedFractions[i] * 0.80f)
                Offset(x, y)
            }

            // Build Smooth Cubic Bezier Spline Path
            val curvePath = Path().apply {
                moveTo(0f, centerY)
                val first = points.first()
                cubicTo(
                    first.x * 0.35f,
                    centerY,
                    first.x * 0.65f,
                    first.y,
                    first.x,
                    first.y
                )
                for (i in 0 until points.size - 1) {
                    val p0 = points[i]
                    val p1 = points[i + 1]
                    val midX = (p0.x + p1.x) / 2f
                    cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                }
                val last = points.last()
                cubicTo(
                    last.x + (w - last.x) * 0.35f,
                    last.y,
                    last.x + (w - last.x) * 0.65f,
                    centerY,
                    w,
                    centerY
                )
            }

            // Area Fill Path under the Spline Curve
            val fillPath = Path().apply {
                addPath(curvePath)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }

            val primaryStrokeBrush = Brush.horizontalGradient(
                colors = if (isEnabled) {
                    listOf(curvePrimary, curveCyan, curveViolet)
                } else {
                    listOf(curveMuted.copy(alpha = 0.5f), curveDim.copy(alpha = 0.5f))
                }
            )

            val areaFillBrush = Brush.verticalGradient(
                colors = if (isEnabled) {
                    listOf(
                        curvePrimary.copy(alpha = 0.28f),
                        curveCyan.copy(alpha = 0.10f),
                        Color.Transparent
                    )
                } else {
                    listOf(
                        curveMuted.copy(alpha = 0.10f),
                        Color.Transparent
                    )
                }
            )

            drawPath(path = fillPath, brush = areaFillBrush)

            drawPath(
                path = curvePath,
                brush = primaryStrokeBrush,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Draw Glowing Control Nodes at each Frequency Band
            points.forEach { pt ->
                // Vertical guide line to node
                drawLine(
                    color = curveBorder.copy(alpha = 0.45f),
                    start = Offset(pt.x, 0f),
                    end = Offset(pt.x, h),
                    strokeWidth = 0.75.dp.toPx()
                )
                if (isEnabled) {
                    drawCircle(
                        color = curvePrimary.copy(alpha = 0.26f),
                        radius = 7.dp.toPx(),
                        center = pt
                    )
                }
                drawCircle(
                    color = if (isEnabled) curveText else curveMuted,
                    radius = 3.5.dp.toPx(),
                    center = pt
                )
            }
        }
    }
}

/**
 * 5-Band Vertical Studio Faders Bank
 */
@Composable
private fun StudioVerticalFaderBank(
    bands: List<EqualizerBand>,
    isEnabled: Boolean,
    onSetBandLevel: (Short, Short) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        bands.forEach { band ->
            StudioVerticalFaderChannel(
                band = band,
                isEnabled = isEnabled,
                onLevelChanged = { newMb -> onSetBandLevel(band.index, newMb) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StudioVerticalFaderChannel(
    band: EqualizerBand,
    isEnabled: Boolean,
    onLevelChanged: (Short) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalMotionConfig.current.reduceMotion
    val minMb = band.minLevelMb.toInt()
    val maxMb = band.maxLevelMb.toInt()
    val rangeMb = (maxMb - minMb).coerceAtLeast(1)
    val currentFraction = ((band.currentLevelMb.toInt() - minMb).toFloat() / rangeMb.toFloat())
        .coerceIn(0f, 1f)

    val animatedFraction by animateFloatAsState(
        targetValue = if (isEnabled) currentFraction else 0.5f,
        animationSpec = MotionTokens.snappySpring(reduceMotion),
        label = "verticalFader_${band.index}"
    )

    val currentOnLevelChanged by rememberUpdatedState(onLevelChanged)
    val dbValue = band.currentLevelMb / 100f

    Column(
        modifier = modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Live Monospace dB Readout Pill
        Surface(
            color = CarbonElevated,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.border(
                width = 0.5.dp,
                color = if (isEnabled && band.currentLevelMb.toInt() != 0) {
                    ElectricMint.copy(alpha = 0.45f)
                } else {
                    SubtleBorder.copy(alpha = 0.6f)
                },
                shape = RoundedCornerShape(8.dp)
            )
        ) {
            Text(
                text = String.format(Locale.US, "%+.0fdB", dbValue),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp
                ),
                color = if (!isEnabled) DimSlate
                else if (band.currentLevelMb > 0) ElectricMint
                else if (band.currentLevelMb < 0) CyberCyan
                else AlabasterWhite.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp)
            )
        }

        // Tactile Vertical Fader Track Canvas with Drag & Tap Gestures (responsive width for 360dp phones)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 38.dp, max = 48.dp)
                .height(176.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(PitchBlack.copy(alpha = 0.68f))
                .border(0.75.dp, SubtleBorder.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                .pointerInput(isEnabled, minMb, maxMb) {
                    if (!isEnabled) return@pointerInput
                    detectTapGestures { offset ->
                        val h = size.height.coerceAtLeast(1).toFloat()
                        val pad = 16.dp.toPx()
                        val usableH = (h - pad * 2f).coerceAtLeast(1f)
                        val normY = ((offset.y - pad) / usableH).coerceIn(0f, 1f)
                        val newFraction = 1f - normY
                        val newMb = (minMb + newFraction * rangeMb).roundToInt()
                            .coerceIn(minMb, maxMb)
                            .toShort()
                        currentOnLevelChanged(newMb)
                    }
                }
                .pointerInput(isEnabled, minMb, maxMb) {
                    if (!isEnabled) return@pointerInput
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        val pad = 16.dp.toPx()
                        val usableH = (h - pad * 2f).coerceAtLeast(1f)
                        val normY = ((change.position.y - pad) / usableH).coerceIn(0f, 1f)
                        val newFraction = 1f - normY
                        val newMb = (minMb + newFraction * rangeMb).roundToInt()
                            .coerceIn(minMb, maxMb)
                            .toShort()
                        currentOnLevelChanged(newMb)
                    }
                }
                .testTag("studio_vertical_fader_${band.index}")
        ) {
            val faderTextPrimary = AlabasterWhite
            val faderBorder = SubtleBorder
            val faderElevated = CarbonElevated
            val faderPrimary = ElectricMint
            val faderCyan = CyberCyan
            val faderViolet = NeonViolet
            val faderMuted = MutedSlate

            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 16.dp.toPx()
                val usableH = (size.height - pad * 2f).coerceAtLeast(1f)
                val centerX = size.width / 2f
                val centerY = pad + usableH * 0.5f
                val thumbY = pad + usableH * (1f - animatedFraction)

                // Studio Fader Tick Marks on Left & Right
                val tickSteps = 10
                for (t in 0..tickSteps) {
                    val ty = pad + usableH * (t.toFloat() / tickSteps.toFloat())
                    val isCenter = t == tickSteps / 2
                    val tickLen = if (isCenter) 7.dp.toPx() else 4.dp.toPx()
                    val tickColor = if (isCenter) faderTextPrimary.copy(alpha = 0.55f)
                    else faderBorder.copy(alpha = 0.65f)

                    drawLine(
                        color = tickColor,
                        start = Offset(6.dp.toPx(), ty),
                        end = Offset(6.dp.toPx() + tickLen, ty),
                        strokeWidth = if (isCenter) 1.5.dp.toPx() else 1.dp.toPx()
                    )
                    drawLine(
                        color = tickColor,
                        start = Offset(size.width - 6.dp.toPx() - tickLen, ty),
                        end = Offset(size.width - 6.dp.toPx(), ty),
                        strokeWidth = if (isCenter) 1.5.dp.toPx() else 1.dp.toPx()
                    )
                }

                // Center Track Groove
                val grooveWidth = 6.dp.toPx()
                drawRoundRect(
                    color = faderElevated,
                    topLeft = Offset(centerX - grooveWidth / 2f, pad),
                    size = Size(grooveWidth, usableH),
                    cornerRadius = CornerRadius(grooveWidth / 2f, grooveWidth / 2f)
                )

                // Bipolar Active Fill Bar (From 0dB center line to Thumb)
                if (isEnabled && abs(thumbY - centerY) > 1.dp.toPx()) {
                    val topY = minOf(centerY, thumbY)
                    val barH = abs(thumbY - centerY)
                    val activeBrush = if (thumbY <= centerY) {
                        Brush.verticalGradient(listOf(faderPrimary, faderCyan))
                    } else {
                        Brush.verticalGradient(listOf(faderCyan, faderViolet))
                    }
                    drawRoundRect(
                        brush = activeBrush,
                        topLeft = Offset(centerX - grooveWidth / 2f, topY),
                        size = Size(grooveWidth, barH),
                        cornerRadius = CornerRadius(grooveWidth / 2f, grooveWidth / 2f)
                    )
                }

                // Studio Fader Cap Thumb
                val capWidth = 28.dp.toPx()
                val capHeight = 16.dp.toPx()
                val capTopLeft = Offset(centerX - capWidth / 2f, thumbY - capHeight / 2f)

                drawRoundRect(
                    color = faderElevated,
                    topLeft = capTopLeft,
                    size = Size(capWidth, capHeight),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                )
                drawRoundRect(
                    color = if (isEnabled) faderPrimary else faderBorder,
                    topLeft = capTopLeft,
                    size = Size(capWidth, capHeight),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                    style = Stroke(width = 1.2.dp.toPx())
                )
                // Center indicator slit on fader cap
                drawLine(
                    color = if (isEnabled) faderPrimary else faderMuted,
                    start = Offset(centerX - 7.dp.toPx(), thumbY),
                    end = Offset(centerX + 7.dp.toPx(), thumbY),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        // Frequency Band Label at Bottom (60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz)
        Text(
            text = band.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = if (isEnabled) AlabasterWhite else MutedSlate,
            maxLines = 1
        )
    }
}

@Composable
private fun AppearanceAndThemesCard(
    themeState: AppThemeState,
    onSelectThemePreset: (StudioThemePreset) -> Unit,
    onSetAmoledPureBlack: (Boolean) -> Unit,
    onSetDynamicArtworkTint: (Boolean) -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(0.75.dp, SubtleBorder.copy(alpha = 0.75f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appearance_themes_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(ElectricMint.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Palette,
                            contentDescription = null,
                            tint = ElectricMint,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Appearance",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = AlabasterWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Theme & colors",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Text(
                    text = themeState.selectedTheme.displayName,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ElectricMint,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ElectricMint.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            // Interactive Horizontal Theme Preview Cards Carousel
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(end = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("theme_carousel")
            ) {
                items(
                    items = StudioThemePreset.entries,
                    key = { it.name }
                ) { preset ->
                    StudioThemePreviewCard(
                        preset = preset,
                        isSelected = themeState.selectedTheme == preset,
                        amoledPureBlack = themeState.amoledPureBlack,
                        onClick = { onSelectThemePreset(preset) }
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = SubtleBorder.copy(alpha = 0.65f)
            )

            // Pure Black Switch (for dark themes)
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
                        text = "Pure Black",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (themeState.selectedTheme.isLight) MutedSlate else AlabasterWhite
                    )
                    Text(
                        text = if (themeState.selectedTheme.isLight) {
                            "Switch to a dark theme to use Pure Black"
                        } else {
                            "True black background for OLED screens"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
                Switch(
                    checked = themeState.amoledPureBlack && !themeState.selectedTheme.isLight,
                    onCheckedChange = onSetAmoledPureBlack,
                    enabled = !themeState.selectedTheme.isLight,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThemeOnPrimary,
                        checkedTrackColor = ElectricMint,
                        uncheckedThumbColor = MutedSlate,
                        uncheckedTrackColor = CarbonElevated,
                        uncheckedBorderColor = SubtleBorder
                    ),
                    modifier = Modifier.testTag("theme_amoled_switch")
                )
            }

            // Artwork Colors Switch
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
                        text = "Artwork Colors",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = AlabasterWhite
                    )
                    Text(
                        text = "Tint the player background using album art",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedSlate
                    )
                }
                Switch(
                    checked = themeState.dynamicArtworkTint,
                    onCheckedChange = onSetDynamicArtworkTint,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThemeOnPrimary,
                        checkedTrackColor = ElectricMint,
                        uncheckedThumbColor = MutedSlate,
                        uncheckedTrackColor = CarbonElevated,
                        uncheckedBorderColor = SubtleBorder
                    ),
                    modifier = Modifier.testTag("theme_dynamic_artwork_switch")
                )
            }
        }
    }
}

@Composable
private fun StudioThemePreviewCard(
    preset: StudioThemePreset,
    isSelected: Boolean,
    amoledPureBlack: Boolean,
    onClick: () -> Unit
) {
    val previewPalette = remember(preset, amoledPureBlack) {
        resolveStudioPalette(
            preset = preset,
            amoledPureBlack = amoledPureBlack,
            dynamicArtworkTint = false
        )
    }
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .width(104.dp)
            .tactileSquashPress(interactionSource, pressedScaleX = 0.96f, pressedScaleY = 0.95f)
            .clip(RoundedCornerShape(16.dp))
            .background(previewPalette.background)
            .border(
                width = if (isSelected) 1.75.dp else 0.75.dp,
                color = if (isSelected) previewPalette.primary else previewPalette.subtleBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .semantics { selected = isSelected }
            .padding(9.dp)
            .testTag("theme_preview_card_${preset.name.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(previewPalette.surface)
                .border(0.6.dp, previewPalette.subtleBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(previewPalette.primary)
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(previewPalette.tertiary)
                    )
                }

                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(previewPalette.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected theme",
                            tint = previewPalette.onPrimary,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = preset.displayName,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = previewPalette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = preset.vibeSubtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = previewPalette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
