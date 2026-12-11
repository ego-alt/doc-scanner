package com.scanner.app.record

import kotlin.math.log10
import kotlin.math.sqrt

/** How loud a buffer of 16-bit little-endian PCM is, 0..1 on a decibel scale (-60 dB and below is 0), for the waveform. */
fun audioLevel(pcm: ByteArray, length: Int): Float {
    val count = length / 2
    if (count == 0) return 0f
    var sum = 0.0
    for (i in 0 until count) {
        val s = ((pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xff)).toShort().toDouble()
        sum += s * s
    }
    val rms = sqrt(sum / count) / 32768.0
    val db = 20 * log10(rms + 1e-9)
    return ((db + 60) / 60).coerceIn(0.0, 1.0).toFloat()
}
