package com.musicplayer.app.trim

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Volume da música ao longo do tempo, de 0 a 1, para desenhar a onda. Decodifica no próprio aparelho. */
object WaveformReader {
    const val BARS = 120
    private const val TIMEOUT_US = 10_000L
    private const val PUBLISH_EVERY_MS = 200L
    /** Basta uma amostra a cada tantas para achar o pico de uma barra. */
    private const val STRIDE = 16

    /** Entrega a onda aos poucos em [onBars], a partir de uma thread de fundo. */
    suspend fun read(context: Context, uri: Uri, durationMs: Long, onBars: (FloatArray) -> Unit) = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val peaks = FloatArray(BARS)
            val info = MediaCodec.BufferInfo()
            var float = false
            var samplesPerSecond = samplesPerSecond(format)
            var inputDone = false
            var published = System.nanoTime()
            while (true) {
                ensureActive()
                if (!inputDone) {
                    val i = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (i >= 0) {
                        val size = extractor.readSampleData(decoder.getInputBuffer(i)!!, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val out = decoder.outputFormat
                    samplesPerSecond = samplesPerSecond(out)
                    float = out.containsKey(MediaFormat.KEY_PCM_ENCODING) && out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    if (info.size > 0) {
                        // Em WAV um bloco cobre segundos de música, então cada amostra vai para a barra do seu instante.
                        val buffer = decoder.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        val floats = if (float) buffer.asFloatBuffer() else null
                        val shorts = if (float) null else buffer.asShortBuffer()
                        val count = floats?.remaining() ?: shorts!!.remaining()
                        for (n in 0 until count step STRIDE) {
                            val timeUs = info.presentationTimeUs + n * 1_000_000L / samplesPerSecond
                            val bar = (timeUs * BARS / (durationMs.coerceAtLeast(1) * 1_000)).toInt().coerceIn(0, BARS - 1)
                            val level = floats?.let { abs(it.get(n)) } ?: (abs(shorts!!.get(n).toInt()) / 32_768f)
                            if (level > peaks[bar]) peaks[bar] = level.coerceAtMost(1f)
                        }
                    }
                    decoder.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    val now = System.nanoTime()
                    if ((now - published) / 1_000_000 >= PUBLISH_EVERY_MS) {
                        published = now
                        onBars(peaks.copyOf())
                    }
                }
            }
            onBars(peaks.copyOf())
        } finally {
            codec?.release()
            extractor.release()
        }
    }

    /** Amostras por segundo somando os canais, que vêm intercalados. */
    private fun samplesPerSecond(f: MediaFormat) =
        (f.getInteger(MediaFormat.KEY_SAMPLE_RATE).toLong() * f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)).coerceAtLeast(1)
}
