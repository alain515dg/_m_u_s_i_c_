package yos.music.player.widget

import yos.music.player.data.libraries.artistsName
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
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.widget.RemoteViews
import androidx.media3.common.Player
import yos.music.player.MainActivity
import yos.music.player.R
import yos.music.player.code.MediaController
import yos.music.player.data.libraries.MusicLibrary
import java.util.concurrent.Executors

private const val ACTION_PLAY_PAUSE = "yos.music.player.widget.PLAY_PAUSE"
private const val ACTION_PREVIOUS = "yos.music.player.widget.PREVIOUS"
private const val ACTION_NEXT = "yos.music.player.widget.NEXT"
private const val ART_SIZE = 256
private val IDLE_COLOR = Color.rgb(0xE6, 0x1E, 0x45)

object MusicWidget {
    // One thread, so renders reach the launcher in order.
    private val executor = Executors.newSingleThreadExecutor()

    private data class Content(
        val title: String?,
        val artist: String?,
        val art: Uri?,
        val playing: Boolean,
        // Without a loaded player the button opens the app.
        val live: Boolean,
    )

    fun listener(context: Context) = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                )
            ) {
                update(context, player)
            }
        }
    }

    /** Call on the player's thread. */
    fun update(context: Context, player: Player?, done: () -> Unit = {}) {
        val item = player?.currentMediaItem
        val content = if (player != null && item != null) {
            Content(
                title = item.mediaMetadata.title?.toString(),
                artist = item.artistsName,
                art = item.mediaMetadata.artworkUri,
                playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
                live = true,
            )
        } else {
            null
        }
        post(context, content, done)
    }

    fun showIdle(context: Context) = post(context, null) {}

    private fun post(context: Context, content: Content?, done: () -> Unit) {
        val app = context.applicationContext
        executor.execute {
            // A widget failure must never take playback down with it.
            runCatching { render(app, content ?: lastPlayed()) }
            done()
        }
    }

    private fun lastPlayed(): Content {
        val song = runCatching { MusicLibrary.loadPlayStatus().music }.getOrNull()
        return Content(song?.title?.toString(), song?.artists?.toString(), song?.thumb, false, false)
    }

    private fun render(context: Context, content: Content) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, MusicWidgetProvider::class.java))
        if (ids.isEmpty()) return

        val views = RemoteViews(context.packageName, R.layout.widget_music)
        views.setTextViewText(
            R.id.widget_title,
            content.title?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.widget_not_playing),
        )
        views.setTextViewText(
            R.id.widget_artist,
            content.artist?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.widget_unknown_artist),
        )

        val art = content.art?.let { loadArt(context, it) }
        if (art != null) {
            views.setImageViewBitmap(R.id.widget_cover, art)
        } else {
            views.setImageViewResource(R.id.widget_cover, R.drawable.ic_widget_note)
        }
        views.setInt(R.id.widget_bg, "setColorFilter", art?.let { tint(it) } ?: IDLE_COLOR)

        views.setImageViewResource(
            R.id.widget_play_icon,
            if (content.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
        )
        views.setTextViewText(
            R.id.widget_play_label,
            context.getString(if (content.playing) R.string.widget_pause else R.string.widget_play),
        )

        val openApp = PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun control(action: String) = if (content.live) {
            PendingIntent.getBroadcast(
                context,
                2,
                Intent(context, WidgetControlReceiver::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        } else {
            openApp
        }
        views.setOnClickPendingIntent(R.id.widget_root, openApp)
        views.setOnClickPendingIntent(R.id.widget_previous, control(ACTION_PREVIOUS))
        views.setOnClickPendingIntent(R.id.widget_play_area, control(ACTION_PLAY_PAUSE))
        views.setOnClickPendingIntent(R.id.widget_next, control(ACTION_NEXT))
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    // Average artwork colour, darkened so that white text stays readable.
    private fun tint(art: Bitmap): Int {
        val small = Bitmap.createScaledBitmap(art, 8, 8, true)
        var red = 0
        var green = 0
        var blue = 0
        var count = 0
        for (x in 0 until 8) {
            for (y in 0 until 8) {
                val pixel = small.getPixel(x, y)
                if (Color.alpha(pixel) < 128) continue
                red += Color.red(pixel)
                green += Color.green(pixel)
                blue += Color.blue(pixel)
                count++
            }
        }
        if (count == 0) return IDLE_COLOR
        val hsv = FloatArray(3)
        Color.RGBToHSV(red / count, green / count, blue / count, hsv)
        hsv[1] = minOf(hsv[1] * 1.2f, 0.75f)
        hsv[2] = hsv[2].coerceIn(0.18f, 0.38f)
        return Color.HSVToColor(hsv)
    }

    // Small and rounded: a RemoteViews bitmap has a size limit and cannot be clipped before API 31.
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
        val output = Bitmap.createBitmap(ART_SIZE, ART_SIZE, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val radius = ART_SIZE * 0.08f
        Canvas(output).drawRoundRect(
            RectF(0f, 0f, ART_SIZE.toFloat(), ART_SIZE.toFloat()), radius, radius, paint,
        )
        output
    }.getOrNull()
}

class MusicWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        MusicWidget.update(context, MediaController.mediaSession?.player) { pending.finish() }
    }
}

class WidgetControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val player = MediaController.mediaSession?.player
        if (player == null || player.mediaItemCount == 0) {
            // The process was restarted: redraw so the next tap opens the app.
            MusicWidget.showIdle(context)
            return
        }
        when (intent.action) {
            ACTION_PREVIOUS -> player.seekToPrevious()
            ACTION_NEXT -> player.seekToNext()
            ACTION_PLAY_PAUSE ->
                if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) {
                    player.pause()
                } else {
                    if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
                    player.play()
                }
        }
    }
}
