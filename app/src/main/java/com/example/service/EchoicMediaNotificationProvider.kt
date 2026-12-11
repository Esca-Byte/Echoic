package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.R
import com.example.data.model.SongItem
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.future

/**
 * Coil-backed Media3 [BitmapLoader] that serves cached, software-backed (ARGB_8888) cover art
 * to the Android lockscreen media tile, Wear OS / Galaxy Watch, and Bluetooth AVRCP.
 *
 * Critically disables hardware bitmaps (`allowHardware(false)`) because Android's Notification
 * and Platform MediaSession Binder IPC reject `Bitmap.Config.HARDWARE`, which otherwise leaves
 * lockscreen and smartwatch artwork blank.
 */
@OptIn(UnstableApi::class)
internal class CoilMediaBitmapLoader(
    context: Context
) : BitmapLoader {

    private val appContext = context.applicationContext
    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun supportsMimeType(mimeType: String): Boolean {
        return mimeType.startsWith("image/", ignoreCase = true) ||
            Util.isBitmapFactorySupportedMimeType(mimeType)
    }

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        return loaderScope.future {
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(data, 0, data.size, options)
                ?: throw IllegalArgumentException("Could not decode media artwork bytes")
            ensureSoftwareBitmap(decoded)
        }
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        return loaderScope.future {
            val request = ImageRequest.Builder(appContext)
                .data(uri)
                .size(ARTWORK_TARGET_PX, ARTWORK_TARGET_PX)
                .allowHardware(false)
                .build()

            val result = Coil.imageLoader(appContext).execute(request)
            if (result !is SuccessResult) {
                throw IllegalStateException("Failed to load artwork bitmap from $uri")
            }
            val drawable = result.drawable
            val bitmap = when (drawable) {
                is BitmapDrawable -> drawable.bitmap
                else -> {
                    val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(ARTWORK_TARGET_PX)
                        ?: ARTWORK_TARGET_PX
                    val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(ARTWORK_TARGET_PX)
                        ?: ARTWORK_TARGET_PX
                    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { canvasBitmap ->
                        val canvas = Canvas(canvasBitmap)
                        drawable.setBounds(0, 0, canvas.width, canvas.height)
                        drawable.draw(canvas)
                    }
                }
            }
            ensureSoftwareBitmap(bitmap)
        }
    }

    private fun ensureSoftwareBitmap(source: Bitmap): Bitmap {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
    }

    companion object {
        private const val ARTWORK_TARGET_PX = 512
    }
}

/**
 * Custom Media3 [MediaNotification.Provider] that:
 * 1. Uses a dedicated silent `IMPORTANCE_DEFAULT` notification channel with
 *    `lockscreenVisibility = VISIBILITY_PUBLIC` so Android 12–16 and OEM lockscreens
 *    (Samsung One UI, Xiaomi HyperOS, OnePlus/Realme, Pixel) display the full expanded
 *    media player tile immediately instead of collapsing it to an app icon pill.
 * 2. Explicitly stamps `VISIBILITY_PUBLIC`, `CATEGORY_TRANSPORT`, and standard
 *    `EXTRA_TITLE` / `EXTRA_TEXT` / `EXTRA_SUB_TEXT` fields on every posted notification
 *    so fitness-watch companion apps reading via NotificationListenerService always receive
 *    the active song details.
 */
@OptIn(UnstableApi::class)
internal class EchoicMediaNotificationProvider(
    context: Context
) : MediaNotification.Provider {

    private val appContext = context.applicationContext

    private val delegate: DefaultMediaNotificationProvider

    init {
        ensurePlaybackNotificationChannel(appContext)
        delegate = DefaultMediaNotificationProvider.Builder(appContext)
            .setChannelId(PLAYBACK_CHANNEL_ID)
            .setChannelName(R.string.playback_channel_name)
            .setNotificationId(PLAYBACK_NOTIFICATION_ID)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_notif_spiral)
            }
    }

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback
    ): MediaNotification {
        ensurePlaybackNotificationChannel(appContext)

        val wrappedCallback = MediaNotification.Provider.Callback { updatedNotification ->
            onNotificationChangedCallback.onNotificationChanged(
                hardenLockscreenAndWatchNotification(updatedNotification, mediaSession)
            )
        }

        val initial = delegate.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            wrappedCallback
        )
        return hardenLockscreenAndWatchNotification(initial, mediaSession)
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: Bundle
    ): Boolean {
        return delegate.handleCustomCommand(session, action, extras)
    }

    private fun hardenLockscreenAndWatchNotification(
        mediaNotification: MediaNotification,
        mediaSession: MediaSession
    ): MediaNotification {
        val notification = mediaNotification.notification
        notification.visibility = Notification.VISIBILITY_PUBLIC
        notification.category = Notification.CATEGORY_TRANSPORT

        val metadata = mediaSession.player.mediaMetadata
        val title = metadata.displayTitle?.toString()?.takeIf { it.isNotBlank() }
            ?: metadata.title?.toString()?.takeIf { it.isNotBlank() }
        val artist = metadata.artist?.toString()?.takeIf { it.isNotBlank() }
            ?: metadata.subtitle?.toString()?.takeIf { it.isNotBlank() }
        val album = metadata.albumTitle?.toString()?.takeIf { it.isNotBlank() }

        val extras = notification.extras
        if (title != null && extras.getCharSequence(Notification.EXTRA_TITLE).isNullOrBlank()) {
            extras.putCharSequence(Notification.EXTRA_TITLE, title)
        }
        if (artist != null && extras.getCharSequence(Notification.EXTRA_TEXT).isNullOrBlank()) {
            extras.putCharSequence(Notification.EXTRA_TEXT, artist)
        }
        if (album != null && extras.getCharSequence(Notification.EXTRA_SUB_TEXT).isNullOrBlank()) {
            extras.putCharSequence(Notification.EXTRA_SUB_TEXT, album)
        }
        return mediaNotification
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "echoic_now_playing_v2"
        const val PLAYBACK_NOTIFICATION_ID = 1001

        fun ensurePlaybackNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(PLAYBACK_CHANNEL_ID)
            if (existing != null) return

            val channel = NotificationChannel(
                PLAYBACK_CHANNEL_ID,
                context.getString(R.string.playback_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.playback_channel_description)
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
    }
}

/**
 * Broadcasts standard legacy AVRCP music metadata and play-state intents alongside the modern
 * Media3 Platform MediaSession so companion apps for Amazfit/Zepp, Noise, boAt, Mi Band,
 * Huawei, Garmin, and older Bluetooth car head units stay in sync with Echoic's current track.
 */
internal object AvrcpMetadataBroadcaster {

    private const val ACTION_META_CHANGED = "com.android.music.metachanged"
    private const val ACTION_PLAYSTATE_CHANGED = "com.android.music.playstatechanged"

    fun broadcastNowPlaying(
        context: Context,
        song: SongItem?,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        queueSize: Int,
        queuePosition: Int
    ) {
        if (song == null) return
        val resolvedDuration = durationMs.takeIf { it > 0L } ?: song.durationMs.coerceAtLeast(0L)
        val resolvedPosition = positionMs.coerceAtLeast(0L)
        val cleanTitle = song.title.ifBlank { "Echoic Track" }
        val cleanArtist = song.artist.ifBlank { "Unknown Artist" }
        val cleanAlbum = song.albumName.ifBlank { cleanArtist }

        listOf(ACTION_META_CHANGED, ACTION_PLAYSTATE_CHANGED).forEach { action ->
            runCatching {
                val intent = Intent(action).apply {
                    putExtra("id", song.id.hashCode().toLong())
                    putExtra("track", cleanTitle)
                    putExtra("artist", cleanArtist)
                    putExtra("album", cleanAlbum)
                    putExtra("duration", resolvedDuration)
                    putExtra("position", resolvedPosition)
                    putExtra("playing", isPlaying)
                    putExtra("package", context.packageName)
                    putExtra("ListSize", queueSize.coerceAtLeast(1))
                    putExtra("ListPosition", queuePosition.coerceAtLeast(0))
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
