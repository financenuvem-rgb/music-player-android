package com.musicplayer.core.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.model.EqDefaults
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Test

@Suppress("DEPRECATION")
class CustomEqAudioProcessorTest {
    private fun pcm16(samples: ShortArray): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder()).apply {
            samples.forEach { putShort(it) }; flip()
        }

    private fun drain(p: CustomEqAudioProcessor): ShortArray {
        val out = p.output.order(ByteOrder.nativeOrder())
        return ShortArray(out.remaining() / 2) { out.getShort() }
    }

    private fun configured(): CustomEqAudioProcessor = CustomEqAudioProcessor().apply {
        configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        flush()
    }

    @Test fun disabled_isBitExactBypass() {
        val p = configured()
        val input = ShortArray(4_800) { ((it * 37) % 65_536 - 32_768).toShort() }
        p.queueInput(pcm16(input))
        assertThat(drain(p)).isEqualTo(input)
    }

    @Test fun enabledFlat_isBitExactBypassAfterTransition() {
        val p = configured()
        p.setPreset(EqDefaults.SYSTEM_PRESETS.first { it.name == "flat" })
        p.setEnabled(true)
        p.queueInput(pcm16(ShortArray(4_800))) // passa pela transição de 10 ms
        drain(p)
        val input = ShortArray(4_800) { (it * 3).toShort() }
        p.queueInput(pcm16(input))
        assertThat(drain(p)).isEqualTo(input)
    }

    @Test fun enabledPreset_changesSignal_andCountsCpu() {
        val p = configured()
        p.setPreset(EqDefaults.SYSTEM_PRESETS.first { it.name == "bass" })
        p.setEnabled(true)
        val input = ShortArray(9_600) { i -> (8_000 * kotlin.math.sin(2 * Math.PI * 60 * (i / 2) / 48_000.0)).toInt().toShort() }
        p.queueInput(pcm16(input))
        val out = drain(p)
        assertThat(out.size).isEqualTo(input.size)
        assertThat(out.contentEquals(input)).isFalse()
        assertThat(p.processedFrames).isEqualTo(4_800L)
    }

    @Test fun floatEncoding_supported() {
        val p = CustomEqAudioProcessor()
        val out = p.configure(AudioProcessor.AudioFormat(44_100, 1, C.ENCODING_PCM_FLOAT))
        assertThat(out.encoding).isEqualTo(C.ENCODING_PCM_FLOAT)
    }
}
