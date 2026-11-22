package com.example.mpbr

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Sample rate of [gunshotPcm]. */
const val GUNSHOT_SAMPLE_RATE = 44100

/**
 * The easter-egg gunshot: 500 ms of 16-bit mono PCM — a sharp white-noise crack with
 * fast decay over a decaying 65 Hz boom. Synthesised fresh on each call.
 */
fun gunshotPcm(random: Random = Random.Default): ShortArray {
    val numSamples = GUNSHOT_SAMPLE_RATE / 2
    val buf = ShortArray(numSamples)
    for (i in buf.indices) {
        val t     = i.toDouble() / GUNSHOT_SAMPLE_RATE
        // Box–Muller standard normal (was java.util.Random.nextGaussian)
        val gauss = sqrt(-2.0 * ln(1.0 - random.nextDouble())) * cos(2 * PI * random.nextDouble())
        val crack = gauss * exp(-t * 40.0)
        val boom  = sin(2 * PI * 65.0 * t) * exp(-t * 10.0) * 0.55
        val s     = ((crack + boom) * Short.MAX_VALUE * 0.85)
            .toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        buf[i] = s.toShort()
    }
    return buf
}

/** Wraps 16-bit mono PCM in a minimal RIFF/WAVE container (for players that need a file). */
fun pcm16MonoToWav(samples: ShortArray, sampleRate: Int): ByteArray {
    val dataLen = samples.size * 2
    val out = ByteArray(44 + dataLen)
    var o = 0
    fun str(s: String) { for (c in s) out[o++] = c.code.toByte() }
    fun le32(v: Int) { for (k in 0 until 4) out[o++] = (v shr (8 * k)).toByte() }
    fun le16(v: Int) { for (k in 0 until 2) out[o++] = (v shr (8 * k)).toByte() }
    str("RIFF"); le32(36 + dataLen); str("WAVE")
    str("fmt "); le32(16); le16(1); le16(1); le32(sampleRate); le32(sampleRate * 2); le16(2); le16(16)
    str("data"); le32(dataLen)
    for (v in samples) le16(v.toInt())
    return out
}
