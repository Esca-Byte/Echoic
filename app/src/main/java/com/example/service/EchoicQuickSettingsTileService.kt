package com.example.service

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.local.PlaybackSessionStore
import com.example.widget.MiniPlayerWidgetProvider

/**
 * Android Quick Settings Tile ("Echoic") for instant 1-tap Play/Pause
 * straight from the notification shade.
 */
class EchoicQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisualState()
    }

    override fun onClick() {
        super.onClick()
        val hasSong = PlaybackService.activeServiceSong != null ||
            PlaybackSessionStore.loadSession(applicationContext)?.currentTrack != null

        if (!hasSong) {
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    201,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(launchIntent)
            }
            return
        }

        val toggleIntent = Intent(this, PlaybackService::class.java).apply {
            action = MiniPlayerWidgetProvider.ACTION_WIDGET_PLAY_PAUSE
        }
        if (PlaybackService.activeServiceSong != null) {
            runCatching { startService(toggleIntent) }
                .onFailure { ContextCompat.startForegroundService(this, toggleIntent) }
        } else {
            ContextCompat.startForegroundService(this, toggleIntent)
        }

        // Optimistically flip visual tile state; PlaybackService will sync exact state on change
        val tile = qsTile ?: return
        val nextPlaying = !PlaybackService.isServiceCurrentlyPlaying
        tile.state = if (nextPlaying) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    private fun refreshTileVisualState() {
        val tile = qsTile ?: return
        val activeSong = PlaybackService.activeServiceSong
            ?: PlaybackSessionStore.loadSession(applicationContext)?.currentTrack
        val isPlaying = PlaybackService.isServiceCurrentlyPlaying

        tile.label = "Echoic"
        tile.state = when {
            isPlaying -> Tile.STATE_ACTIVE
            activeSong != null -> Tile.STATE_INACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                isPlaying && activeSong != null -> activeSong.title
                activeSong != null -> "Paused · ${activeSong.title}"
                else -> "Tap to open"
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileSync(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, EchoicQuickSettingsTileService::class.java)
                )
            }
        }
    }
}
