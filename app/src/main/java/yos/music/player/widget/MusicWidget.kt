package yos.music.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.widget.RemoteViews
import androidx.media3.common.Player
import androidx.media3.session.MediaController as SessionMediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import yos.music.player.MainActivity
import yos.music.player.R
import yos.music.player.code.YosPlaybackService
import yos.music.player.data.libraries.MusicLibrary
import java.util.concurrent.Executors

private const val ACTION_PREVIOUS = "yos.music.player.widget.PREVIOUS"
private const val ACTION_PLAY_PAUSE = "yos.music.player.widget.PLAY_PAUSE"
private const val ACTION_NEXT = "yos.music.player.widget.NEXT"
private const val ART_SIZE = 192

/**
 * RemoteViews-based home-screen widget. Playback commands are sent to the app's
 * existing Media3 session; the widget never creates or owns a second player.
 */
object MusicWidget {

    private val renderExecutor = Executors.newSingleThreadExecutor()

    private data class Content(
        val title: String?,
        val artist: String?,
        val art: Uri?,
        val playing: Boolean,
    )

    /** Called by the service's Player.Listener on the player application thread. */
    fun listener(context: Context) = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                )
            ) {
                update(context, player)
            }
        }
    }

    fun update(context: Context, player: Player?) {
        val item = player?.currentMediaItem
        val content = if (item != null) {
            Content(
                title = item.mediaMetadata.title?.toString(),
                artist = item.mediaMetadata.artist?.toString(),
                art = item.mediaMetadata.artworkUri,
                playing = player.isPlaying,
            )
        } else {
            lastPlayed()
        }
        val app = context.applicationContext
        renderExecutor.execute { runCatching { render(app, content) } }
    }

    fun showIdle(context: Context) {
        val app = context.applicationContext
        renderExecutor.execute { runCatching { render(app, lastPlayed()) } }
    }

    private fun lastPlayed(): Content {
        val song = runCatching { MusicLibrary.loadPlayStatus().music }.getOrNull()
        return Content(
            title = song?.title?.toString(),
            artist = song?.artists?.toString(),
            art = song?.thumb,
            playing = false,
        )
    }

    private fun render(context: Context, content: Content) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, MusicWidgetProvider::class.java))
        if (ids.isEmpty()) return

        val views = RemoteViews(context.packageName, R.layout.widget_music)
        views.setTextViewText(
            R.id.widget_title,
            content.title?.takeIf(String::isNotBlank)
                ?: context.getString(R.string.widget_not_playing),
        )
        views.setTextViewText(
            R.id.widget_artist,
            content.artist?.takeIf(String::isNotBlank)
                ?: context.getString(R.string.widget_unknown_artist),
        )
        val art = content.art?.let { loadArt(context, it) }
        if (art != null) {
            views.setImageViewBitmap(R.id.widget_cover, art)
        } else {
            views.setImageViewResource(R.id.widget_cover, R.drawable.ic_widget_note)
        }
        views.setTextViewText(
            R.id.widget_play,
            if (content.playing) context.getString(R.string.widget_pause)
            else context.getString(R.string.widget_play),
        )

        val openApp = PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widget_root, openApp)
        views.setOnClickPendingIntent(R.id.widget_previous, control(context, ACTION_PREVIOUS, 1))
        views.setOnClickPendingIntent(R.id.widget_play, control(context, ACTION_PLAY_PAUSE, 2))
        views.setOnClickPendingIntent(R.id.widget_next, control(context, ACTION_NEXT, 3))
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    private fun control(context: Context, action: String, requestCode: Int) = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, WidgetControlReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun loadArt(context: Context, uri: Uri): Bitmap? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= ART_SIZE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val source = resolver.openInputStream(uri)
            ?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return@runCatching null

        val side = minOf(source.width, source.height)
        val square = Bitmap.createBitmap(
            source, (source.width - side) / 2, (source.height - side) / 2, side, side,
        )
        val scaled = Bitmap.createScaledBitmap(square, ART_SIZE, ART_SIZE, true)
        if (square !== source) source.recycle()
        if (scaled !== square) square.recycle()

        val output = Bitmap.createBitmap(ART_SIZE, ART_SIZE, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val radius = ART_SIZE * 0.1f
        Canvas(output).drawRoundRect(
            RectF(0f, 0f, ART_SIZE.toFloat(), ART_SIZE.toFloat()), radius, radius, paint,
        )
        scaled.recycle()
        output
    }.getOrNull()
}

class MusicWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        MusicWidget.showIdle(context)
        val pending = goAsync()
        connect(context, action = { controller ->
            MusicWidget.update(context, controller)
            pending.finish()
        }, onFailure = { pending.finish() })
    }

    companion object {
        internal fun connect(
            context: Context,
            action: (SessionMediaController) -> Unit,
            onFailure: () -> Unit,
        ) {
            val app = context.applicationContext
            val token = SessionToken(app, ComponentName(app, YosPlaybackService::class.java))
            val future = SessionMediaController.Builder(app, token).buildAsync()
            future.addListener({
                try {
                    action(future.get())
                } catch (_: Exception) {
                    onFailure()
                } finally {
                    SessionMediaController.releaseFuture(future)
                }
            }, MoreExecutors.directExecutor())
        }
    }
}

class WidgetControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        MusicWidgetProvider.connect(context, action = { controller ->
            when (intent.action) {
                ACTION_PREVIOUS -> controller.seekToPreviousMediaItem()
                ACTION_PLAY_PAUSE -> {
                    if (controller.isPlaying || controller.playWhenReady) controller.pause()
                    else controller.play()
                }
                ACTION_NEXT -> controller.seekToNextMediaItem()
            }
            MusicWidget.update(context, controller)
            pending.finish()
        }, onFailure = { pending.finish() })
    }
}
