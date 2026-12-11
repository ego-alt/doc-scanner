package com.scanner.app.record

import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.Locale

/** One line of live text, at the moment into the recording it began. */
data class Line(val atMs: Long, val text: String)

enum class RecState { Idle, Recording, Paused }

/** A finished recording: the audio and the live text taken down while it ran. Only the latest is kept. */
data class Recording(
    val audio: File,
    val startedAt: Long,
    val durationMs: Long,
    val lines: List<Line>,
    val engine: String?
) {
    /** The lines with their times, one per line: "[0:12] Hello." */
    fun transcript(): String = lines.joinToString("\n") { "[${clock(it.atMs)}] ${it.text}" }

    /** The transcript as a file to share: a heading (the recording's [title] and length), then the lines. */
    fun transcriptDocument(title: String): String = "Recording, $title (${clock(durationMs)})\n\n${transcript()}\n"
}

/** How long something lasted, in words: "45 s", "12 min 34 s", "1 h 2 min". */
fun duration(ms: Long): String {
    val s = ms / 1000
    return when {
        s < 60 -> "$s s"
        s < 3600 -> "${s / 60} min ${s % 60} s"
        else -> "${s / 3600} h ${(s % 3600) / 60} min"
    }
}

/** A position in a recording, as a clock: 0:42, 12:48, 1:02:03. */
fun clock(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

/**
 * What's being recorded right now. [RecordingService] writes it (the audio thread the clock and
 * levels, the main thread the text); the screens read it. It lives as long as the process, so the
 * recording carries on while the activity is gone (screen off, another app in front).
 */
object RecordingSession {
    /** How many level readings the waveform keeps (20 a second). */
    const val LEVELS = 240

    val state = MutableStateFlow(RecState.Idle)
    val elapsedMs = MutableStateFlow(0L)
    val levels = MutableStateFlow<List<Float>>(emptyList())
    val lines = MutableStateFlow<List<Line>>(emptyList())
    /** The line still being heard: grey, and rewritten until the speaker pauses. */
    val partial = MutableStateFlow("")
    /** Why live text isn't showing (or where it's coming from), when that's worth saying. */
    val note = MutableStateFlow<String?>(null)
    /** "on this phone" or "online", once a recogniser is listening. */
    val engine = MutableStateFlow<String?>(null)
    val finished = MutableStateFlow<Recording?>(null)

    private val ring = ArrayDeque<Float>()

    @Synchronized
    fun pushLevel(level: Float) {
        ring.addLast(level)
        while (ring.size > LEVELS) ring.removeFirst()
        levels.value = ring.toList()
    }

    fun addLine(line: Line) {
        lines.value = lines.value + line
    }

    @Synchronized
    fun reset() {
        ring.clear()
        levels.value = emptyList()
        elapsedMs.value = 0L
        lines.value = emptyList()
        partial.value = ""
        note.value = null
        engine.value = null
    }

    /** Let go of the finished recording (its file too): back to the home screen. */
    fun discard() {
        finished.value?.audio?.delete()
        finished.value = null
        reset()
    }
}
