package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.EqualizerState
import com.example.ui.theme.AlabasterWhite
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.ThemeOnPrimary
import java.util.Locale
import kotlin.math.roundToInt

/**
 * In-player Quick Audio & Studio DSP Sheet:
 * Speed, Pitch, Bass Boost, Loudness Normalization, and quick Studio EQ presets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAudioControlsBottomSheet(
    equalizerState: EqualizerState,
    playbackSpeed: Float,
    playbackPitch: Float,
    onSetEqEnabled: (Boolean) -> Unit,
    onApplyEqPreset: (String) -> Unit,
    onSetBassBoost: (Int) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSetPlaybackPitch: (Float) -> Unit,
    onSetLoudnessNormEnabled: (Boolean) -> Unit,
    onSetLoudnessGainMb: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val speedPresets = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f) }
    val eqPresets = remember {
        listOf("Studio Warmth", "Bass Boost", "Desi Bass", "Vocal Clarity", "Late Night", "Flat")
    }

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
                .testTag("quick_audio_controls_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Equalizer,
                        contentDescription = null,
                        tint = ElectricMint,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Studio Audio Controls",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = AlabasterWhite
                    )
                }

                TextButton(
                    onClick = {
                        onSetPlaybackSpeed(1.0f)
                        onSetPlaybackPitch(1.0f)
                        onSetBassBoost(0)
                    }
                ) {
                    Text(
                        text = "Reset",
                        color = ElectricMint,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 1. Playback Speed & Pitch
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
                            imageVector = Icons.Outlined.Speed,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Playback Speed",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = AlabasterWhite
                        )
                    }
                    Text(
                        text = String.format(Locale.US, "%.2fx", playbackSpeed),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = CyberCyan
                    )
                }

                Slider(
                    value = playbackSpeed,
                    onValueChange = { onSetPlaybackSpeed((it * 20f).roundToInt() / 20f) },
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = CyberCyan,
                        activeTrackColor = CyberCyan,
                        inactiveTrackColor = CarbonElevated
                    ),
                    modifier = Modifier.testTag("quick_speed_slider")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    speedPresets.forEach { preset ->
                        val selected = kotlin.math.abs(playbackSpeed - preset) < 0.03f
                        Surface(
                            color = if (selected) CyberCyan.copy(alpha = 0.18f) else CarbonElevated,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                width = if (selected) 1.dp else 0.6.dp,
                                color = if (selected) CyberCyan else SubtleBorder
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { onSetPlaybackSpeed(preset) }
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.2gx", preset),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) CyberCyan else AlabasterWhite,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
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
                        color = ElectricMint
                    )
                }

                Slider(
                    value = playbackPitch,
                    onValueChange = { onSetPlaybackPitch((it * 20f).roundToInt() / 20f) },
                    valueRange = 0.75f..1.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricMint,
                        activeTrackColor = ElectricMint,
                        inactiveTrackColor = CarbonElevated
                    ),
                    modifier = Modifier.testTag("quick_pitch_slider")
                )
            }

            HorizontalDivider(color = SubtleBorder.copy(alpha = 0.6f), thickness = 0.6.dp)

            // 2. Loudness Normalization (Audio Dynamics)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Loudness Normalization",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = AlabasterWhite
                        )
                        Text(
                            text = "Balances quiet acoustic tracks & loud masters",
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
                        modifier = Modifier.testTag("quick_loudness_switch")
                    )
                }

                if (equalizerState.loudnessNormalizationEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Target Boost",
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
                        )
                    )
                }
            }

            HorizontalDivider(color = SubtleBorder.copy(alpha = 0.6f), thickness = 0.6.dp)

            // 3. Equalizer & Bass Boost
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            imageVector = Icons.Outlined.GraphicEq,
                            contentDescription = null,
                            tint = ElectricMint,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "5-Band Equalizer & Bass",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = AlabasterWhite
                        )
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
                        modifier = Modifier.testTag("quick_eq_switch")
                    )
                }

                if (equalizerState.isEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        eqPresets.forEach { preset ->
                            val selected = equalizerState.activePreset.equals(preset, ignoreCase = true)
                            Surface(
                                color = if (selected) ElectricMint.copy(alpha = 0.18f) else CarbonElevated,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    width = if (selected) 1.dp else 0.6.dp,
                                    color = if (selected) ElectricMint else SubtleBorder
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onApplyEqPreset(preset) }
                            ) {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) ElectricMint else AlabasterWhite,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Bass Boost",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedSlate
                        )
                        Text(
                            text = "${(equalizerState.bassBoostStrength / 10)}%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = ElectricMint
                        )
                    }
                    Slider(
                        value = equalizerState.bassBoostStrength.toFloat(),
                        onValueChange = { onSetBassBoost(it.roundToInt()) },
                        valueRange = 0f..1000f,
                        colors = SliderDefaults.colors(
                            thumbColor = ElectricMint,
                            activeTrackColor = ElectricMint,
                            inactiveTrackColor = CarbonElevated
                        ),
                        modifier = Modifier.testTag("quick_bass_boost_slider")
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
