package com.artcava.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder

/** Replacement for `parec -d @DEFAULT_MONITOR@`: captures what other apps are playing. */
class CaptureService : Service() {
    companion object {
        const val ACTION_STOP = "com.artcava.android.STOP"
        private const val CHANNEL = "artcava_capture"
    }

    private var projection: MediaProjection? = null
    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    private fun projectionData(i: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra("data", Intent::class.java)
        else i.getParcelableExtra("data")

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Audio capture", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, CHANNEL)
            .setContentTitle("Artcava")
            .setContentText("Visualizing system audio")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        // Must be foreground (type mediaProjection) BEFORE getMediaProjection() on Android 14+
        startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)

        val data = projectionData(intent)
        if (data == null) {
            AudioBus.error = "no projection data"
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val proj = mpm.getMediaProjection(intent.getIntExtra("code", 0), data)
            proj.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
            }, null)
            projection = proj
            startReading(proj)
        } catch (e: Exception) {
            AudioBus.error = e.message ?: e.toString()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startReading(proj: MediaProjection) {
        val cfg = AudioPlaybackCaptureConfiguration.Builder(proj)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val fmt = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord.Builder()
            .setAudioFormat(fmt)
            .setBufferSizeInBytes(maxOf(minBuf, 4096) * 2)
            .setAudioPlaybackCaptureConfig(cfg)
            .build()
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            AudioBus.error = "AudioRecord failed to initialise"
            rec.release()
            stopSelf()
            return
        }
        running = true
        AudioBus.error = null
        AudioBus.active = true
        Thread {
            try {
                rec.startRecording()
                val buf = ShortArray(512)
                while (running) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n > 0) AudioBus.push(buf, n)
                    else if (n < 0) { AudioBus.error = "read error $n"; break }
                }
            } catch (e: Exception) {
                AudioBus.error = e.message ?: e.toString()
            } finally {
                try { rec.stop() } catch (ignored: Exception) {}
                rec.release()
                AudioBus.active = false
                AudioBus.clear()
            }
        }.also { it.isDaemon = true; it.start() }
    }

    override fun onDestroy() {
        running = false
        try { projection?.stop() } catch (ignored: Exception) {}
        projection = null
        super.onDestroy()
    }
}
