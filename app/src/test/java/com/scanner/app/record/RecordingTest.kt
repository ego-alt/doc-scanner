package com.scanner.app.record

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class RecordingTest {

    @Test
    fun clockCountsMinutesThenHours() {
        assertEquals("0:00", clock(0))
        assertEquals("0:42", clock(42_999))
        assertEquals("12:48", clock((12 * 60 + 48) * 1000L))
        assertEquals("1:02:03", clock((3600 + 2 * 60 + 3) * 1000L))
    }

    @Test
    fun durationReadsAsALength() {
        assertEquals("0 s", duration(0))
        assertEquals("45 s", duration(45_000))
        assertEquals("12 min 34 s", duration(754_000))
        assertEquals("1 h 2 min", duration(3_725_000))
    }

    @Test
    fun transcriptHasOneTimedLineEach() {
        val recording = Recording(
            audio = File("x.m4a"),
            startedAt = 0,
            durationMs = 95_000,
            lines = listOf(Line(1_000, "Hello."), Line(64_000, "Still here?")),
            engine = "on this phone"
        )
        assertEquals("[0:01] Hello.\n[1:04] Still here?", recording.transcript())
        assertEquals("Recording, Thu 1 Jan (1:35)\n\n[0:01] Hello.\n[1:04] Still here?\n", recording.transcriptDocument("Thu 1 Jan"))
    }

    private fun pcm(amplitude: Double, samples: Int = 1600): ByteArray {
        val out = ByteArray(samples * 2)
        for (i in 0 until samples) {
            val v = (amplitude * 32767 * sin(2 * PI * 440 * i / 16_000)).toInt()
            out[2 * i] = (v and 0xff).toByte()
            out[2 * i + 1] = (v shr 8).toByte()
        }
        return out
    }

    @Test
    fun silenceIsZeroAndLouderIsHigher() {
        assertEquals(0f, audioLevel(ByteArray(3200), 3200), 0f)
        val quiet = audioLevel(pcm(0.01), 3200)
        val loud = audioLevel(pcm(0.5), 3200)
        assertTrue("quiet=$quiet loud=$loud", quiet in 0.1f..0.6f && loud > quiet && loud <= 1f)
    }

    @Test
    fun noSamplesMeansNoLevel() {
        assertEquals(0f, audioLevel(ByteArray(0), 0), 0f)
        assertEquals(0f, audioLevel(ByteArray(1), 1), 0f)
    }

    @Test
    fun unknownLanguageNamesFallBackToEnglish() {
        assertEquals(LiveLanguage.Cantonese, LiveLanguage.named("Cantonese"))
        assertEquals(LiveLanguage.English, LiveLanguage.named(null))
        assertEquals(LiveLanguage.English, LiveLanguage.named("Klingon"))
    }
}
