package com.groovio.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.groovio.app.MainActivity
import com.groovio.app.R
import com.groovio.app.playback.GroovioPlaybackService

/**
 * Home-screen "now playing" widget. The playback service pushes the current song with
 * [update]; buttons are sent back here and forwarded to the player via a MediaController.
 */
class PlayerWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, lastTitle, lastArtist, lastPlaying, lastArt)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action !in setOf(ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREVIOUS)) {
            super.onReceive(context, intent)
            return
        }
        val pending = goAsync()
        val app = context.applicationContext
        val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, GroovioPlaybackService::class.java))).buildAsync()
        future.addListener({
            try {
                val c = future.get()
                when (action) {
                    ACTION_PLAY_PAUSE -> if (c.isPlaying) c.pause() else {
                        if (c.playbackState == androidx.media3.common.Player.STATE_IDLE) c.prepare()
                        c.play()
                    }
                    ACTION_NEXT -> c.seekToNextMediaItem()
                    ACTION_PREVIOUS -> c.seekToPrevious()
                }
                c.release()
            } catch (_: Exception) {
                // Player unavailable: nothing to control.
            } finally {
                pending.finish()
            }
        }, ContextCompat.getMainExecutor(app))
    }

    companion object {
        private const val ACTION_PLAY_PAUSE = "com.groovio.app.widget.PLAY_PAUSE"
        private const val ACTION_NEXT = "com.groovio.app.widget.NEXT"
        private const val ACTION_PREVIOUS = "com.groovio.app.widget.PREVIOUS"

        @Volatile private var lastTitle: String? = null
        @Volatile private var lastArtist: String? = null
        @Volatile private var lastPlaying = false
        @Volatile private var lastArt: Bitmap? = null
        @Volatile private var lastKey: String? = null

        /** Called by the playback service when the song or play state changes. */
        fun update(context: Context, title: String?, artist: String?, playing: Boolean, artworkData: ByteArray?) {
            val key = "$title|$artist|$playing|${artworkData?.size}"
            if (key == lastKey) return
            lastKey = key
            lastTitle = title; lastArtist = artist; lastPlaying = playing
            lastArt = artworkData?.let { decodeSmall(it) }
            render(context, title, artist, playing, lastArt)
        }

        private fun decodeSmall(data: ByteArray): Bitmap? = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 192 || bounds.outHeight / sample > 192) sample *= 2
            BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()

        private fun render(context: Context, title: String?, artist: String?, playing: Boolean, art: Bitmap?) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidget::class.java))
            if (ids.isEmpty()) return
            val views = RemoteViews(context.packageName, R.layout.widget_player).apply {
                setTextViewText(R.id.widget_title, title ?: "Groovio")
                setTextViewText(R.id.widget_artist, artist ?: if (title == null) "Tap to open" else "")
                setImageViewResource(R.id.widget_play,
                    if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
                setContentDescription(R.id.widget_play, if (playing) "Pause" else "Play")
                if (art != null) setImageViewBitmap(R.id.widget_art, art)
                else setImageViewResource(R.id.widget_art, R.drawable.groovio_mark)
                setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 0,
                    Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                setOnClickPendingIntent(R.id.widget_play, action(context, ACTION_PLAY_PAUSE, 1))
                setOnClickPendingIntent(R.id.widget_next, action(context, ACTION_NEXT, 2))
                setOnClickPendingIntent(R.id.widget_previous, action(context, ACTION_PREVIOUS, 3))
            }
            manager.updateAppWidget(ids, views)
        }

        private fun action(context: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getBroadcast(context, code,
                Intent(context, PlayerWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
