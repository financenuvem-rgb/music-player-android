package com.musicplayer.core.audio

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.musicplayer.core.audio.dsp.EqProcessorCore
import com.musicplayer.core.audio.dsp.GraphicEqDesigner
import com.musicplayer.core.model.EqBandGain
import com.musicplayer.core.model.EqDefaults
import com.musicplayer.core.model.EqPreset
import kotlin.math.PI
import kotlin.math.abs
import org.junit.Test

/**
 * Critérios da opção B (seção 36): resposta medida com sinais sintéticos dentro de ±1 dB do configurado;
 * nenhuma amostra acima de 0 dBFS com o limitador; troca de preset em menos de 50 ms, sem estalo.
 * Os números impressos vão para o relatório da prova técnica (docs/relatorios/prova-eq.md).
 */
class EqProcessorCoreTest {
    private val rates = listOf(44_100, 48_000)
    private val centers = EqDefaults.TEN_BAND_CENTERS_HZ

    private fun preset(gains: List<Float>, preamp: Float = 0f) =
        EqPreset(0, "t", false, centers.mapIndexed { i, f -> EqBandGain(f, gains[i]) }, preampDb = preamp)

    /** Ganho medido (dB) de um seno em [hz] após processar com [p]. */
    private fun measuredGainDb(p: EqPreset, hz: Double, rate: Int, amplitude: Double = 0.02): Double {
        val core = EqProcessorCore(2, rate)
        core.setDesign(GraphicEqDesigner.design(p, rate))
        val seconds = maxOf(1.0, 40.0 / hz) // graves precisam de mais ciclos para estabilizar
        val input = Signals.sine(hz, seconds, rate, 2, amplitude)
        val out = input.copyOf()
        core.process(out, out.size / 2)
        val from = out.size / 4 // descarta o transitório (primeira metade)
        return Signals.db(Signals.rms(out, 2, 0, from) / Signals.rms(input, 2, 0, from))
    }

    @Test fun singleBand_responseAtCenter_withinOneDb() {
        var worst = 0.0
        for (rate in rates) for ((i, f) in centers.withIndex()) for (g in listOf(-12f, -6f, 6f, 12f)) {
            val gains = MutableList(10) { 0f }.also { it[i] = g }
            val measured = measuredGainDb(preset(gains), f.toDouble(), rate)
            worst = maxOf(worst, abs(measured - g))
            assertWithMessage("rate=%s f=%s g=%s medido=%s", rate, f, g, measured).that(abs(measured - g)).isAtMost(1.0)
        }
        println("EQ banda única: maior desvio no centro = %.3f dB".format(worst))
    }

    @Test fun systemPresets_responseAtCenters_withinOneDb() {
        var worst = 0.0
        for (rate in rates) for (p in EqDefaults.SYSTEM_PRESETS) for (b in p.bands) {
            val measured = measuredGainDb(p, b.frequencyHz.toDouble(), rate)
            worst = maxOf(worst, abs(measured - b.gainDb))
            assertWithMessage("%s rate=%s f=%s cfg=%s medido=%s", p.name, rate, b.frequencyHz, b.gainDb, measured)
                .that(abs(measured - b.gainDb)).isAtMost(1.0)
        }
        println("EQ presets de fábrica: maior desvio nos centros = %.3f dB".format(worst))
    }

    @Test fun measuredMatchesAnalyticDesign_betweenCenters() {
        val p = EqDefaults.SYSTEM_PRESETS.first { it.name == "rock" }
        val rate = 48_000
        val design = GraphicEqDesigner.design(p, rate)
        for (hz in listOf(45.0, 90.0, 180.0, 700.0, 1500.0, 3000.0, 6000.0, 12000.0)) {
            val measured = measuredGainDb(p, hz, rate)
            assertWithMessage("f=%s", hz).that(abs(measured - design.magnitudeDb(hz))).isAtMost(0.25)
        }
    }

    @Test fun limiter_neverExceedsZeroDbfs() {
        val hot = preset(List(10) { 12f }, preamp = 6f)
        for (rate in rates) {
            val core = EqProcessorCore(2, rate)
            core.setDesign(GraphicEqDesigner.design(hot, rate))
            val signals = listOf(Signals.sine(100.0, 1.0, rate, 2, 1.0), Signals.noise(1.0, rate, 2, 1.0), Signals.sine(8000.0, 1.0, rate, 2, 0.9))
            for (s in signals) {
                core.process(s, s.size / 2)
                val peak = s.maxOf { abs(it) }
                assertThat(peak.toDouble()).isAtMost(1.0)
                assertThat(peak.toDouble()).isAtMost(core.ceiling + 1e-6)
            }
            assertThat(core.minLimiterGain).isLessThan(1.0) // o limitador de fato atuou
        }
    }

    @Test fun presetSwitch_isSmooth_andCompletesUnder50ms() {
        val rate = 48_000
        val hz = 1000.0
        val amp = 0.2
        val core = EqProcessorCore(1, rate)
        core.setDesign(GraphicEqDesigner.design(EqDefaults.SYSTEM_PRESETS.first { it.name == "flat" }, rate))
        val warm = Signals.sine(hz, 0.5, rate, 1, amp).also { core.process(it, it.size) }

        // Troca brusca para +12 dB em 1 kHz no meio da reprodução.
        val boosted = preset(MutableList(10) { 0f }.also { it[5] = 12f })
        core.setDesign(GraphicEqDesigner.design(boosted, rate))
        val block = Signals.sine(hz, 0.5, rate, 1, amp).let { s ->
            // continua a fase do bloco anterior
            FloatArray(s.size) { i -> (amp * kotlin.math.sin(2 * PI * hz * (i + warm.size) / rate)).toFloat() }
        }
        core.process(block, block.size)

        // Estalo = salto entre amostras acima da maior inclinação possível do seno de saída (amplitude final).
        val maxSlope = 2 * PI * hz / rate * amp * Math.pow(10.0, 12.0 / 20)
        val maxJump = (1 until block.size).maxOf { abs(block[it] - block[it - 1]).toDouble() }
        assertWithMessage("salto=%s limite=%s", maxJump, maxSlope * 1.1).that(maxJump).isAtMost(maxSlope * 1.1)

        // Após 50 ms a saída já está no ganho novo (±1 dB).
        val after50 = (0.05 * rate).toInt()
        val gain = Signals.db(Signals.rms(block, 1, 0, after50) / (amp / Math.sqrt(2.0)))
        assertThat(abs(gain - 12)).isAtMost(1.0)
    }

    @Test fun flatDesign_isIdentity() {
        val design = GraphicEqDesigner.design(EqDefaults.SYSTEM_PRESETS.first { it.name == "flat" }, 48_000)
        assertThat(design.isIdentity).isTrue()
    }

    @Test fun lowSampleRate_skipsBandsAboveNyquist() {
        val p = preset(List(10) { 6f })
        val design = GraphicEqDesigner.design(p, 22_050)
        assertThat(design.filters.size).isLessThan(10)
    }

    @Test fun cpuCost_realtimeFactor() {
        val rate = 48_000
        val core = EqProcessorCore(2, rate)
        core.setDesign(GraphicEqDesigner.design(EqDefaults.SYSTEM_PRESETS.first { it.name == "rock" }, rate))
        val buf = Signals.noise(10.0, rate, 2, 0.3)
        repeat(3) { core.process(buf.copyOf(), buf.size / 2) } // aquecimento do JIT
        val t0 = System.nanoTime()
        core.process(buf, buf.size / 2)
        val sec = (System.nanoTime() - t0) / 1e9
        val factor = 10.0 / sec
        println("EQ próprio (JVM do CI): 10 s estéreo 48 kHz em %.1f ms → %.0fx tempo real".format(sec * 1000, factor))
        assertThat(factor).isGreaterThan(20.0)
    }

    @Test fun interpolation_logFrequency() {
        val bands = listOf(EqBandGain(100f, 0f), EqBandGain(400f, 6f))
        assertThat(GraphicEqDesigner.interpolateDb(bands, 200f).toDouble()).isWithin(0.01).of(3.0)
        assertThat(GraphicEqDesigner.interpolateDb(bands, 50f)).isEqualTo(0f)
        assertThat(GraphicEqDesigner.interpolateDb(bands, 1000f)).isEqualTo(6f)
    }
}
