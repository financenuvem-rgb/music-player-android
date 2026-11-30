package com.musicplayer.core.audio

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** Sinais sintéticos para os testes do EQ (seção 29: "testes de processador com sinais sintéticos"). */
object Signals {
    fun sine(hz: Double, seconds: Double, sampleRate: Int, channels: Int, amplitude: Double): FloatArray {
        val frames = (seconds * sampleRate).toInt()
        return FloatArray(frames * channels) { i ->
            val f = i / channels
            (amplitude * sin(2 * PI * hz * f / sampleRate)).toFloat()
        }
    }

    fun noise(seconds: Double, sampleRate: Int, channels: Int, amplitude: Double, seed: Long = 42): FloatArray {
        val rnd = java.util.Random(seed)
        return FloatArray((seconds * sampleRate).toInt() * channels) { (amplitude * (rnd.nextDouble() * 2 - 1)).toFloat() }
    }

    /** RMS de um canal a partir do frame [fromFrame]. */
    fun rms(buf: FloatArray, channels: Int, channel: Int = 0, fromFrame: Int = 0): Double {
        var sum = 0.0; var n = 0
        var i = fromFrame * channels + channel
        while (i < buf.size) { sum += buf[i] * buf[i].toDouble(); n++; i += channels }
        return sqrt(sum / n)
    }

    fun db(ratio: Double) = 20 * log10(ratio)
}
