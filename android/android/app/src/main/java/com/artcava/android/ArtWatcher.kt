package com.artcava.android

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.service.notification.NotificationListenerService
import java.net.HttpURLConnection
import java.net.URL

/** Must exist (and be enabled by the user) for getActiveSessions() to work. Does nothing itself. */
class ArtListenerService : NotificationListenerService()

object ArtState {
    @Volatile var palette: List<Int> = DEFAULT_PALETTE
    @Volatile var status: String = "waiting for a media session"
}

/** Replacement for playerctl: reads album art, track info and playback state from the active MediaSession. */
class ArtWatcher(private val ctx: Context) : Thread() {
    @Volatile var running = true
    private var lastKey: String? = null
    private var empties = 0

    init { isDaemon = true }

    override fun run() {
        val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val cn = ComponentName(ctx, ArtListenerService::class.java)
        while (running) {
            try {
                poll(msm, cn)
            } catch (e: SecurityException) {
                ArtState.status = "album art: grant notification access"
            } catch (e: Exception) {
                ArtState.status = "album art error: ${e.message}"
            }
            sleep(500)
        }
    }

    private fun poll(msm: MediaSessionManager, cn: ComponentName) {
        val sessions = msm.getActiveSessions(cn)
        val ctl = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull()
        if (ctl == null) {
            NowPlaying.clear()
            Lyrics.ensure(ctx, null, false)
            ArtState.status = "no active media session"
            return
        }
        val md = ctl.metadata ?: return

        NowPlaying.update(ctl, md, ctl.playbackState)
        Lyrics.ensure(ctx, NowPlaying.track, Prefs.lyrics || Prefs.flyingLyrics)

        val bmp = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val uri = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        ).firstNotNullOfOrNull { md.getString(it)?.takeIf { s -> s.isNotEmpty() } }

        val key = listOf(
            ctl.packageName, md.getString(MediaMetadata.METADATA_KEY_TITLE),
            md.getString(MediaMetadata.METADATA_KEY_ALBUM), uri, bmp?.width, bmp?.height,
        ).joinToString("|")
        if (key == lastKey) return

        val img = bmp ?: uri?.let { loadUri(it) }
        if (img == null) {
            empties++
            if (empties >= 3) {
                ArtState.palette = DEFAULT_PALETTE
                ArtState.status = "no art from ${ctl.packageName}"
                lastKey = key
            }
            return
        }
        empties = 0
        ArtState.palette = extractPalette(img)
        ArtState.status = "art from ${ctl.packageName}"
        lastKey = key
    }

    private fun loadUri(u: String): Bitmap? = try {
        val uri = Uri.parse(u)
        if (uri.scheme == "http" || uri.scheme == "https") {
            val conn = URL(u).openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.setRequestProperty("User-Agent", "artcava")
            conn.inputStream.use { BitmapFactory.decodeStream(it) }
        } else {
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        }
    } catch (e: Exception) {
        null
    }
}
