package com.artcava.android

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.SystemClock
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class Track(val title: String, val artist: String, val album: String, val length: Double, val pkg: String) {
    val key: String get() = "$pkg|$title|$artist|$album|${length.roundToInt()}"
}

/** Replaces playerctl's status/metadata/position/seek/next/previous. */
object NowPlaying {
    @Volatile var track: Track? = null
    @Volatile var playing = false
    @Volatile var controller: MediaController? = null
    @Volatile var seekPreview: Double? = null
    @Volatile var message: String? = null

    private val lock = Any()
    private var anchorPos = 0.0
    private var anchorT = SystemClock.elapsedRealtime()
    private var speed = 1.0
    private var holdUntil = 0L

    fun position(): Double {
        seekPreview?.let { return it }
        synchronized(lock) {
            return if (playing) anchorPos + (SystemClock.elapsedRealtime() - anchorT) / 1000.0 * speed else anchorPos
        }
    }

    fun clear() {
        track = null; playing = false; controller = null; seekPreview = null
    }

    fun update(ctl: MediaController, md: MediaMetadata, state: PlaybackState?) {
        val title = (md.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "").trim()
        val artistRaw = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val artist = artistRaw.replace(Regex("\\s*-\\s*Topic$"), "").trim()
        val album = (md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "").trim()
        val length = max(0L, md.getLong(MediaMetadata.METADATA_KEY_DURATION)) / 1000.0
        val t = if (title.isEmpty()) null else Track(title, artist, album, length, ctl.packageName ?: "")
        val changed = t?.key != track?.key
        controller = ctl
        track = t
        val now = SystemClock.elapsedRealtime()
        synchronized(lock) {
            if (changed) { holdUntil = 0L; anchorPos = 0.0; anchorT = now }
            val isPlaying = state?.state == PlaybackState.STATE_PLAYING
            playing = isPlaying
            if (state != null && now >= holdUntil && state.position >= 0) {
                speed = state.playbackSpeed.toDouble().let { if (it > 0.0) it else 1.0 }
                var pos = state.position / 1000.0
                if (isPlaying) pos += (now - state.lastPositionUpdateTime) / 1000.0 * speed
                if (length > 0) pos = min(pos, length)
                anchorPos = max(0.0, pos)
                anchorT = now
            }
        }
    }

    fun seek(seconds: Double, resume: Boolean = false) {
        val t = track
        var s = max(0.0, seconds)
        if (t != null && t.length > 0) s = min(s, max(0.0, t.length - 0.5))
        val now = SystemClock.elapsedRealtime()
        synchronized(lock) { anchorPos = s; anchorT = now; holdUntil = now + 1200 }
        try {
            val c = controller?.transportControls
            c?.seekTo((s * 1000).toLong())
            if (resume) c?.play()
        } catch (e: Exception) {
            message = "Could not seek in this player."
        }
    }

    fun prev() { try { controller?.transportControls?.skipToPrevious() } catch (e: Exception) {} }
    fun next() { try { controller?.transportControls?.skipToNext() } catch (e: Exception) {} }
    fun playPause() {
        try {
            val c = controller?.transportControls ?: return
            if (playing) c.pause() else c.play()
        } catch (e: Exception) {}
    }
}
