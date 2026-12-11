package com.scanner.app.record

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Live text from the phone's own speech recogniser (Android 13+), fed the same audio that's being
 * recorded, through a pipe ([RecognizerIntent.EXTRA_AUDIO_SOURCE]), so the two never fight over the
 * microphone. The recogniser on the phone is preferred; if it lacks the language, the online one.
 *
 * Recognisers end sessions on their own (after silence, or a time limit): each end opens a new one.
 * Trouble here never touches the recording: audio for the recogniser waits in a short queue and is
 * dropped when the recogniser falls behind. Everything but [feed] runs on the main thread.
 */
@RequiresApi(33)
class LiveTranscriber(
    private val context: Context,
    private val language: String,
    private val elapsed: () -> Long
) {
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayBlockingQueue<ByteArray>(100)        // ~5 s of audio
    private val feeder = Thread({ pump() }, "live-text-feed")
    @Volatile private var stopped = false
    @Volatile private var writeEnd: OutputStream? = null
    private var readEnd: ParcelFileDescriptor? = null
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    private var everHeard = false
    private var misses = 0
    private var segmentStart = -1L

    fun start() {
        feeder.start()
        main.post { open() }
    }

    /** From the audio thread: never blocks. */
    fun feed(pcm: ByteArray, length: Int) {
        if (!stopped) queue.offer(pcm.copyOf(length))
    }

    fun stop() {
        stopped = true
        commit(RecordingSession.partial.value)
        close()
        queue.clear()
    }

    private fun pump() {
        while (!stopped) {
            val chunk = queue.poll(200, TimeUnit.MILLISECONDS) ?: continue
            val out = writeEnd ?: continue                // between sessions: dropped
            try {
                out.write(chunk)
            } catch (e: IOException) {
                if (writeEnd === out) writeEnd = null
            }
        }
    }

    private fun open() {
        if (stopped) return
        val r = try {
            when {
                onDevice -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
                else -> null
            }
        } catch (e: Exception) {
            null
        }
        if (r == null) {
            RecordingSession.note.value = "Live text isn't available: this phone has no speech recogniser. Recording carries on."
            return
        }
        RecordingSession.engine.value = if (onDevice) "on this phone" else "online"
        val pipe = ParcelFileDescriptor.createPipe()
        readEnd = pipe[0]
        writeEnd = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
        r.setRecognitionListener(listener)
        recognizer = r
        r.startListening(intent(pipe[0]))
    }

    private fun close() {
        val out = writeEnd
        writeEnd = null
        runCatching { out?.close() }
        recognizer?.let { runCatching { it.destroy() } }
        recognizer = null
        runCatching { readEnd?.close() }
        readEnd = null
    }

    private fun reopen(delayMs: Long) {
        commit(RecordingSession.partial.value)
        close()
        if (!stopped) main.postDelayed({ open() }, delayMs)
    }

    private fun intent(source: ParcelFileDescriptor) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RecordingService.RATE)
        // One long session that reports each sentence, ending only when the audio does.
        putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
    }

    private fun best(results: Bundle?): String? =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    /** A sentence settles: it joins the transcript, stamped from when it was first heard. */
    private fun commit(text: String?) {
        val t = text?.trim()
        if (!t.isNullOrEmpty()) {
            RecordingSession.addLine(Line(if (segmentStart >= 0) segmentStart else elapsed(), t))
            everHeard = true
            misses = 0
        }
        RecordingSession.partial.value = ""
        segmentStart = -1L
    }

    private fun giveUp(why: String) {
        RecordingSession.note.value = "$why Recording carries on."
        RecordingSession.engine.value = null
        close()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            val t = best(partialResults) ?: return
            if (segmentStart < 0) segmentStart = elapsed()
            everHeard = true
            RecordingSession.note.value = null
            RecordingSession.partial.value = t
        }

        override fun onSegmentResults(segmentResults: Bundle) = commit(best(segmentResults))

        override fun onEndOfSegmentedSession() = reopen(0)

        override fun onResults(results: Bundle?) {
            commit(best(results))
            reopen(0)
        }

        override fun onError(error: Int) {
            if (stopped) return
            when (error) {
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                    if (onDevice && SpeechRecognizer.isRecognitionAvailable(context)) {
                        onDevice = false
                        RecordingSession.note.value = "This language isn't on the phone: live text is using the online recogniser."
                        reopen(0)
                    } else {
                        giveUp("Live text isn't available for this language on this phone.")
                    }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> giveUp("Live text needs the microphone permission.")
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    // Silence: normal once it has worked. Never having heard anything is a sign it can't.
                    if (everHeard || ++misses < 8) reopen(300) else tryOnline(error)
                else -> if (++misses < 5) reopen(500L * misses) else tryOnline(error)
            }
        }
    }

    /** The phone's recogniser keeps failing: try the online one before giving up. */
    private fun tryOnline(error: Int) {
        if (onDevice && !everHeard && SpeechRecognizer.isRecognitionAvailable(context)) {
            onDevice = false
            misses = 0
            RecordingSession.note.value = "The phone's recogniser didn't respond: trying the online one."
            reopen(0)
        } else {
            giveUp("Live text stopped (${errorName(error)}).")
        }
    }

    private fun errorName(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "no connection"
        SpeechRecognizer.ERROR_AUDIO -> "audio error"
        SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "recogniser error"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "recogniser busy"
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "too many requests"
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "heard nothing"
        else -> "error $error"
    }
}
