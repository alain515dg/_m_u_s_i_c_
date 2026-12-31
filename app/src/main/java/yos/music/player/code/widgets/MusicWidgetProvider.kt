package yos.music.player.code.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.BitmapShader
import android.graphics.Shader
import android.net.Uri
import android.widget.RemoteViews
import androidx.media3.common.Player
import androidx.media3.session.SessionToken
import androidx.media3.session.MediaController as SessionMediaController
import com.google.common.util.concurrent.MoreExecutors
import yos.music.player.R
import yos.music.player.code.YosPlaybackService

/**
 * Compact home-screen player. The widget talks to the existing Media3 session;
 * it never creates a second player or stores a separate playback state.
 */
class MusicWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        val token = SessionToken(
            context.applicationContext,
            ComponentName(context, YosPlaybackService::class.java)
        )
        val future = SessionMediaController.Builder(context.applicationContext, token).buildAsync()
        future.addListener({
            try {
                updateWidgets(context, appWidgetIds, future.get())
            } catch (_: Exception) {
                updateWidgets(context, appWidgetIds, null)
            } finally {
                SessionMediaController.releaseFuture(future)
                pendingResult.finish()
            }
        }, MoreExecutors.directExecutor())
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PREVIOUS, ACTION_PLAY_PAUSE, ACTION_NEXT -> {
                handlePlaybackAction(context, intent.action!!, goAsync())
            }
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        private const val ACTION_PREVIOUS = "yos.music.player.widget.PREVIOUS"
        private const val ACTION_PLAY_PAUSE = "yos.music.player.widget.PLAY_PAUSE"
        private const val ACTION_NEXT = "yos.music.player.widget.NEXT"

        /** Refresh every instance after a Media3 player event. */
        fun refresh(context: Context, player: Player? = null) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, MusicWidgetProvider::class.java)
            )
            if (ids.isNotEmpty()) updateWidgets(context, ids, player)
        }

        private fun updateWidgets(context: Context, ids: IntArray, player: Player?) {
            val manager = AppWidgetManager.getInstance(context)
            val item = player?.currentMediaItem
            val metadata = item?.mediaMetadata
            val title = metadata?.title?.toString()?.takeIf(String::isNotBlank)
                ?: context.getString(R.string.widget_nothing_playing)
            val artist = metadata?.artist?.toString()?.takeIf(String::isNotBlank)
                ?: context.getString(R.string.widget_unknown_artist)
            val playing = player?.isPlaying == true
            val artwork = metadata?.artworkUri?.let { loadArtwork(context, it) }

            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_music)
                views.setTextViewText(R.id.widget_track_title, title)
                views.setTextViewText(R.id.widget_track_artist, artist)
                views.setTextViewText(
                    R.id.widget_play_pause,
                    if (playing) context.getString(R.string.widget_pause)
                    else context.getString(R.string.widget_play)
                )
                if (artwork != null) {
                    views.setImageViewBitmap(R.id.widget_album_art, artwork)
                } else {
                    views.setImageViewResource(R.id.widget_album_art, R.drawable.widget_art_placeholder)
                }
                views.setOnClickPendingIntent(
                    R.id.widget_previous,
                    actionIntent(context, ACTION_PREVIOUS, id * 10 + 1)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_play_pause,
                    actionIntent(context, ACTION_PLAY_PAUSE, id * 10 + 2)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_next,
                    actionIntent(context, ACTION_NEXT, id * 10 + 3)
                )
                manager.updateAppWidget(id, views)
            }
        }

        private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MusicWidgetProvider::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun handlePlaybackAction(
            context: Context,
            action: String,
            pendingResult: android.content.BroadcastReceiver.PendingResult
        ) {
            // goAsync keeps the receiver alive while Media3 connects to the session.
            MusicWidgetReceiverWork.start(context, action, pendingResult)
        }

        private fun loadArtwork(context: Context, uri: Uri): Bitmap? {
            return runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val source = BitmapFactory.decodeStream(input) ?: return null
                    val size = (64 * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(source, size, size, true)
                    if (scaled !== source) source.recycle()
                    val rounded = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    }
                    Canvas(rounded).drawRoundRect(
                        RectF(0f, 0f, size.toFloat(), size.toFloat()),
                        12 * context.resources.displayMetrics.density,
                        12 * context.resources.displayMetrics.density,
                        paint
                    )
                    scaled.recycle()
                    rounded
                }
            }.getOrNull()
        }
    }
}

/** Kept separate so the asynchronous Media3 connection is easy to test. */
private object MusicWidgetReceiverWork {
    fun start(
        context: Context,
        action: String,
        pendingResult: android.content.BroadcastReceiver.PendingResult
    ) {
        val token = SessionToken(
            context.applicationContext,
            ComponentName(context, YosPlaybackService::class.java)
        )
        val future = SessionMediaController.Builder(context.applicationContext, token).buildAsync()
        future.addListener({
            runCatching {
                val controller = future.get()
                when (action) {
                    "yos.music.player.widget.PREVIOUS" -> controller.seekToPreviousMediaItem()
                    "yos.music.player.widget.PLAY_PAUSE" -> {
                        if (controller.isPlaying || controller.playWhenReady) controller.pause()
                        else controller.play()
                    }
                    "yos.music.player.widget.NEXT" -> controller.seekToNextMediaItem()
                }
                MusicWidgetProvider.refresh(context, controller)
            }.onFailure {
                // The widget remains usable if the session is temporarily unavailable.
            }.also {
                SessionMediaController.releaseFuture(future)
                pendingResult.finish()
            }
        }, MoreExecutors.directExecutor())
    }
}
