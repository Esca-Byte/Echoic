package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.SongItem
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalMotionConfig
import com.example.ui.theme.MotionTokens
import com.example.ui.theme.PitchBlack
import com.example.ui.theme.SunsetCoral
import com.example.ui.theme.ThemeOnPrimary
import com.example.ui.theme.rubberBandDrag
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Road-safe high-contrast Driving / Car Mode overlay:
 * - Keeps screen awake while active (FLAG_KEEP_SCREEN_ON)
 * - Swipe left/right on the center stage to skip Next/Previous without looking
 * - Tap artwork to Play/Pause
 * - Live progress bar with clear elapsed/total timestamps and Up Next preview
 * - Oversized Play/Pause, Previous, Next, Favorite, and one-tap Voice Search buttons
 */
@Composable
fun DrivingModeOverlay(
    currentTrack: SongItem?,
    isPlaying: Boolean,
    progressProvider: () -> Long,
    durationProvider: () -> Long,
    nextTrack: SongItem? = null,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleFavorite: (SongItem) -> Unit,
    onVoiceSearchQuery: (String) -> Unit,
    onExitDrivingMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onExitDrivingMode)

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val reduceMotion = LocalMotionConfig.current.reduceMotion
    val coroutineScope = rememberCoroutineScope()
    val voicePrompt = stringResource(R.string.voice_search_prompt)
    val voiceUnavailableText = stringResource(R.string.voice_search_unavailable)

    // Keep the screen awake while Driving Mode is visible
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val (ambientPrimary, ambientSecondary) = rememberDynamicArtworkGlow(currentTrack?.artworkUrl.orEmpty())
    val swipeOffsetX = remember(currentTrack?.id) { Animatable(0f) }
    var rawSwipeX by remember(currentTrack?.id) { mutableFloatStateOf(0f) }
    var triggeredSwipeHaptic by remember(currentTrack?.id) { mutableStateOf(false) }
    val skipThresholdPx = with(density) { 82.dp.toPx() }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotBlank()) {
                onVoiceSearchQuery(spoken)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06080C))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ambientPrimary.copy(alpha = 0.22f),
                        ambientSecondary.copy(alpha = 0.08f),
                        Color(0xFF06080C)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("driving_mode_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 580.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar: Mode Pill + Oversized Exit Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0xFF141922),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, ElectricMint.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DirectionsCar,
                            contentDescription = null,
                            tint = ElectricMint,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "DRIVING MODE",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.9.sp
                            ),
                            color = ElectricMint
                        )
                    }
                }

                OutlinedButton(
                    onClick = onExitDrivingMode,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.35f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xFF141820),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("driving_mode_exit_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Exit",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            // Center Track Focus: Swipe Left/Right to Skip, Tap Art to Play/Pause
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(currentTrack?.id) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                triggeredSwipeHaptic = false
                                coroutineScope.launch { swipeOffsetX.stop() }
                                rawSwipeX = swipeOffsetX.value
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                rawSwipeX += dragAmount
                                val damped = rubberBandDrag(
                                    rawOffset = rawSwipeX,
                                    softLimit = skipThresholdPx,
                                    maxOverflow = skipThresholdPx * 0.6f
                                )
                                coroutineScope.launch { swipeOffsetX.snapTo(damped) }
                                if (!triggeredSwipeHaptic && abs(damped) >= skipThresholdPx) {
                                    triggeredSwipeHaptic = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },
                            onDragEnd = {
                                val finalX = swipeOffsetX.value
                                rawSwipeX = 0f
                                if (finalX <= -skipThresholdPx) {
                                    onSkipNext()
                                } else if (finalX >= skipThresholdPx) {
                                    onSkipPrevious()
                                }
                                coroutineScope.launch {
                                    swipeOffsetX.animateTo(0f, MotionTokens.fluidSpring(reduceMotion))
                                }
                            },
                            onDragCancel = {
                                rawSwipeX = 0f
                                coroutineScope.launch {
                                    swipeOffsetX.animateTo(0f, MotionTokens.fluidSpring(reduceMotion))
                                }
                            }
                        )
                    }
                    .graphicsLayer {
                        translationX = swipeOffsetX.value
                        if (!reduceMotion) {
                            rotationZ = (swipeOffsetX.value / skipThresholdPx).coerceIn(-1.4f, 1.4f) * 2.5f
                        }
                    }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(168.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(CarbonSurface)
                        .border(1.5.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(26.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onTogglePlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (currentTrack != null && currentTrack.artworkUrl.isNotBlank()) {
                        OptimizedArtworkImage(
                            artworkUrl = currentTrack.artworkUrl,
                            contentDescription = currentTrack.title,
                            targetSizeDp = 168.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.DirectionsCar,
                            contentDescription = null,
                            tint = ElectricMint,
                            modifier = Modifier.size(56.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = currentTrack?.title ?: "Ready to Drive",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = currentTrack?.artist ?: "Tap Voice Search to play a song",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = Color(0xFFB8C4D4),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Swipe left or right to skip · Tap cover to play/pause",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF7D8BA1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // High-visibility progress bar with timestamps
                if (currentTrack != null) {
                    val elapsedMs = progressProvider().coerceAtLeast(0L)
                    val totalMs = durationProvider().coerceAtLeast(1L)
                    val trackBg = Color(0xFF232A36)
                    val accent = ElectricMint

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                        ) {
                            val frac = (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                            val r = CornerRadius(size.height / 2f, size.height / 2f)
                            drawRoundRect(color = trackBg, size = size, cornerRadius = r)
                            if (frac > 0f) {
                                drawRoundRect(
                                    color = accent,
                                    size = Size((size.width * frac).coerceAtLeast(size.height), size.height),
                                    cornerRadius = r
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatDurationTimestamp(elapsedMs),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color(0xFFB8C4D4)
                            )
                            Text(
                                text = formatDurationTimestamp(totalMs),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color(0xFF7D8BA1)
                            )
                        }
                    }
                }

                // Up Next Preview Strip
                if (nextTrack != null) {
                    Surface(
                        color = Color(0xFF121720),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "NEXT",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = CyberCyan
                            )
                            Text(
                                text = "${nextTrack.title} · ${nextTrack.artist}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = Color(0xFFD5DFEC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Oversized Primary Transport Controls (High Contrast, No-Look Tapping)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF171D27))
                        .border(1.5.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSkipPrevious()
                        }
                        .testTag("driving_mode_prev_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(ElectricMint)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onTogglePlayPause()
                        }
                        .testTag("driving_mode_play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = ThemeOnPrimary,
                        modifier = Modifier.size(52.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF171D27))
                        .border(1.5.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSkipNext()
                        }
                        .testTag("driving_mode_next_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Next track",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            // Oversized Voice Search + Favorite Action Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                            )
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                            putExtra(RecognizerIntent.EXTRA_PROMPT, voicePrompt)
                        }
                        runCatching { speechLauncher.launch(intent) }
                            .onFailure {
                                Toast.makeText(context, voiceUnavailableText, Toast.LENGTH_SHORT).show()
                            }
                    },
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberCyan,
                        contentColor = PitchBlack
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(64.dp)
                        .testTag("driving_mode_voice_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Voice Search",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                }

                if (currentTrack != null) {
                    val isFav = currentTrack.isFavorite
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                if (isFav) SunsetCoral.copy(alpha = 0.22f) else Color(0xFF171D27)
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (isFav) SunsetCoral else Color.White.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(22.dp)
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onToggleFavorite(currentTrack)
                            }
                            .testTag("driving_mode_favorite_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Toggle Favorite",
                            tint = if (isFav) SunsetCoral else Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
        }
    }
}
