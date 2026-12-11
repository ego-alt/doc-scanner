package com.scanner.app.record

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.scanner.app.MainActivity
import java.io.File
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Records in the foreground (a notification shows it, with Stop), so it carries on with the screen
 * off or another app in front. One microphone stream feeds the file, the waveform and live text.
 */
class RecordingService : Service() {

    companion object {
        const val RATE = 16_000
        const val ACTION_START = "com.scanner.app.record.START"
        const val ACTION_PAUSE = "com.scanner.app.record.PAUSE"
        const val ACTION_RESUME = "com.scanner.app.record.RESUME"
        const val ACTION_STOP = "com.scanner.app.record.STOP"
        private const val EXTRA_LANGUAGE = "language"
        private const val CHANNEL = "recording"
        private const val NOTE_ID = 7

        fun start(context: Context, languageTag: String) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, RecordingService::class.java).setAction(ACTION_START).putExtra(EXTRA_LANGUAGE, languageTag)
            )
        }

        fun send(context: Context, action: String) {
            context.startService(Intent(context, RecordingService::class.java).setAction(action))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var transcriber: LiveTranscriber? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var startedAt = 0L
    private var file: File? = null
    private var shownSecond = -1L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> begin(intent.getStringExtra(EXTRA_LANGUAGE) ?: LiveLanguage.English.tags.first())
            ACTION_PAUSE -> setPaused(true)
            ACTION_RESUME -> setPaused(false)
            ACTION_STOP -> finish()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun begin(language: String) {
        if (running) return
        createChannel()
        val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        try {
            // Android 14 refuses a microphone service without the permission, or from the background.
            ServiceCompat.startForeground(this, NOTE_ID, notification(0, false), type)
        } catch (e: Exception) {
            quit("Recording needs the microphone, started from the app.")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            quit("Recording needs the microphone.")
            return
        }
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE * 2))
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            quit("Couldn't open the microphone.")
            return
        }
        // Only the latest recording is kept: a new one replaces it.
        val dir = File(cacheDir, "record").apply { deleteRecursively(); mkdirs() }
        val out = File(dir, "recording.m4a")
        val writer = try {
            AacWriter(out, RATE)
        } catch (e: Exception) {
            record.release()
            quit("Couldn't start the audio encoder.")
            return
        }

        RecordingSession.reset()
        RecordingSession.finished.value = null
        startedAt = System.currentTimeMillis()
        file = out
        transcriber = if (Build.VERSION.SDK_INT >= 33) {
            LiveTranscriber(applicationContext, language) { RecordingSession.elapsedMs.value }.also { it.start() }
        } else {
            RecordingSession.note.value = "Live text needs Android 13 or newer. Recording only."
            null
        }
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "capture:recording")
            .apply { acquire(6 * 60 * 60 * 1000L) }
        paused = false
        running = true
        RecordingSession.state.value = RecState.Recording
        thread = Thread({ loop(record, writer) }, "capture-audio").apply { start() }
    }

    private fun loop(record: AudioRecord, writer: AacWriter) {
        val buffer = ByteArray(RATE / 20 * 2)            // 50 ms
        var samples = 0L
        try {
            record.startRecording()
            while (running) {
                val n = record.read(buffer, 0, buffer.size)
                if (n < 0) {
                    Thread.sleep(20)
                    continue
                }
                if (n == 0 || paused) continue
                writer.write(buffer, n)
                transcriber?.feed(buffer, n)
                samples += n / 2
                val ms = samples * 1000 / RATE
                RecordingSession.elapsedMs.value = ms
                RecordingSession.pushLevel(level(buffer, n))
                if (ms / 1000 != shownSecond) {
                    shownSecond = ms / 1000
                    main.post { if (running) notify(ms) }
                }
            }
        } catch (e: Exception) {
            main.post { RecordingSession.note.value = "The microphone stopped. What was recorded is kept." }
        } finally {
            runCatching { record.stop() }
            record.release()
            runCatching { writer.finish() }
        }
    }

    /** Loudness of a buffer, 0..1 on a decibel scale (-60 dB is silence), for the waveform. */
    private fun level(pcm: ByteArray, length: Int): Float {
        var sum = 0.0
        val count = length / 2
        for (i in 0 until count) {
            val s = ((pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xff)).toShort().toDouble()
            sum += s * s
        }
        val rms = sqrt(sum / maxOf(count, 1)) / 32768.0
        val db = 20 * log10(rms + 1e-9)
        return ((db + 60) / 60).coerceIn(0.0, 1.0).toFloat()
    }

    private fun setPaused(value: Boolean) {
        if (!running) return
        paused = value
        RecordingSession.state.value = if (value) RecState.Paused else RecState.Recording
        notify(RecordingSession.elapsedMs.value)
    }

    private fun finish() {
        if (!running) {
            stopSelf()
            return
        }
        running = false
        thread?.join(5_000)
        thread = null
        val engine = RecordingSession.engine.value
        transcriber?.stop()
        transcriber = null
        val audio = file
        if (audio != null) {
            RecordingSession.finished.value = Recording(
                audio = audio,
                startedAt = startedAt,
                durationMs = RecordingSession.elapsedMs.value,
                lines = RecordingSession.lines.value,
                engine = engine
            )
        }
        RecordingSession.state.value = RecState.Idle
        release()
    }

    private fun quit(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        RecordingSession.state.value = RecState.Idle
        release()
    }

    private fun release() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running) finish()
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Recording", NotificationManager.IMPORTANCE_LOW))
    }

    private fun notify(ms: Long) {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTE_ID, notification(ms, paused))
    }

    private fun notification(ms: Long, paused: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RecordingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(if (paused) "Recording paused" else "Recording")
            .setContentText(clock(ms))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .build()
    }
}
