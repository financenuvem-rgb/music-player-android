package com.musicplayer.core.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.musicplayer.core.audio.dsp.EqProcessorCore
import com.musicplayer.core.audio.dsp.GraphicEqDesigner
import com.musicplayer.core.model.EqDefaults
import com.musicplayer.core.model.EqPreset
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Opção B da prova técnica (seção 14): EQ próprio no pipeline do Media3.
 *
 * O processador fica sempre no pipeline para permitir ligar/trocar o EQ durante a reprodução
 * (o Media3 só reavalia processadores ao reconfigurar o áudio). Bypass real: desligado ou plano,
 * os bytes são copiados sem alteração (saída idêntica à entrada, verificado em teste).
 * Ligar, desligar e trocar preset usam transição de [EqProcessorCore] (10 ms), sem estalo.
 */
@OptIn(UnstableApi::class)
class CustomEqAudioProcessor : BaseAudioProcessor() {

    @Volatile private var enabled = false
    @Volatile private var preset: EqPreset = EqDefaults.SYSTEM_PRESETS.first()
    @Volatile private var dirty = true

    private var core: EqProcessorCore? = null
    private var floatScratch = FloatArray(0)

    /** Tempo de CPU acumulado em processamento (ns) e áudio processado (frames), para a prova técnica. */
    @Volatile var processingNanos = 0L
        private set
    @Volatile var processedFrames = 0L
        private set
    val minLimiterGain: Double get() = core?.minLimiterGain ?: 1.0

    fun setEnabled(value: Boolean) { enabled = value; dirty = true }

    fun setPreset(value: EqPreset) { preset = value; dirty = true }

    fun resetStats() { processingNanos = 0; processedFrames = 0; core?.resetStats() }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        core = EqProcessorCore(inputAudioFormat.channelCount, inputAudioFormat.sampleRate)
        dirty = true
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val c = core
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        if (c == null) {
            replaceOutputBuffer(remaining).put(inputBuffer).flip()
            return
        }
        if (dirty) {
            dirty = false
            val target = if (enabled) preset else EqDefaults.SYSTEM_PRESETS.first()
            val design = GraphicEqDesigner.design(target, format.sampleRate)
            // Já em bypass e continua plano: nada a fazer (evita transição desnecessária).
            if (!(design.isIdentity && c.isIdentity)) c.setDesign(design)
        }
        if (c.isIdentity) {
            // Bypass bit a bit.
            replaceOutputBuffer(remaining).put(inputBuffer).flip()
            return
        }
        val t0 = System.nanoTime()
        val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val samples = remaining / bytesPerSample
        if (floatScratch.size < samples) floatScratch = FloatArray(samples)
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        if (isFloat) {
            for (i in 0 until samples) floatScratch[i] = input.getFloat()
        } else {
            for (i in 0 until samples) floatScratch[i] = input.getShort() / 32768f
        }
        val frames = samples / format.channelCount
        c.process(floatScratch, frames)
        val out = replaceOutputBuffer(remaining).order(ByteOrder.nativeOrder())
        if (isFloat) {
            for (i in 0 until samples) out.putFloat(floatScratch[i])
        } else {
            for (i in 0 until samples) out.putShort((floatScratch[i] * 32768f).toInt().coerceIn(-32768, 32767).toShort())
        }
        out.flip()
        processingNanos += System.nanoTime() - t0
        processedFrames += frames
    }

    override fun onFlush() {
        core?.reset()
    }

    override fun onReset() {
        core = null
        floatScratch = FloatArray(0)
    }
}
