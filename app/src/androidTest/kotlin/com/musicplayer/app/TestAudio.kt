package com.musicplayer.app

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout

/** Gera WAVs de teste (seno) e os insere no MediaStore do emulador. Nunca toca em arquivos pessoais. */
object TestAudio {
    const val TEST_DIR = "Music/MPF1Test/"

    fun wav(seconds: Int, hz: Double = 440.0, sampleRate: Int = 8_000): ByteArray {
        val samples = seconds * sampleRate
        val pcm = ByteBuffer.allocate(samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until samples) pcm.putShort((0.3 * Short.MAX_VALUE * sin(2 * PI * hz * i / sampleRate)).toInt().toShort())
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + samples * 2); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(sampleRate); putInt(sampleRate * 2)
            putShort(2); putShort(16); put("data".toByteArray()); putInt(samples * 2)
        }
        return ByteArrayOutputStream().apply { write(header.array()); write(pcm.array()) }.toByteArray()
    }

    /** MP3 mudo com etiquetas e, se houver, capa embutida, como uma música comprada ou baixada. */
    fun mp3(title: String, artist: String, album: String, trackNo: Int, cover: ByteArray?, seconds: Int = 31, lyrics: String? = null): ByteArray {
        fun frame(id: String, body: ByteArray) = ByteArrayOutputStream().apply {
            write(id.toByteArray()); write(ByteBuffer.allocate(4).putInt(body.size).array()); write(byteArrayOf(0, 0)); write(body)
        }.toByteArray()
        fun text(id: String, value: String) = frame(id, byteArrayOf(1) + value.toByteArray(Charsets.UTF_16))
        val frames = ByteArrayOutputStream().apply {
            write(text("TIT2", title)); write(text("TPE1", artist)); write(text("TALB", album)); write(text("TRCK", trackNo.toString()))
            // Letra sem tempo (USLT): codificação, idioma, descrição vazia e texto.
            if (lyrics != null) write(frame("USLT", byteArrayOf(1) + "por".toByteArray() + byteArrayOf(-2, -1, 0, 0) + lyrics.toByteArray(Charsets.UTF_16)))
            if (cover != null) write(frame("APIC", byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + cover))
        }.toByteArray()
        val size = frames.size
        return ByteArrayOutputStream().apply {
            write("ID3".toByteArray()); write(byteArrayOf(3, 0, 0))
            for (shift in intArrayOf(21, 14, 7, 0)) write((size shr shift) and 0x7F)
            write(frames)
            // MPEG-1 Layer III, 128 kbps, 44,1 kHz: 417 bytes por quadro de 26,12 ms, todo em zero (silêncio).
            val audio = ByteArray(417).also { it[0] = 0xFF.toByte(); it[1] = 0xFB.toByte(); it[2] = 0x90.toByte() }
            repeat(seconds * 44_100 / 1_152 + 1) { write(audio) }
        }.toByteArray()
    }

    fun cacheFile(context: Context, name: String, seconds: Int): File =
        File(context.cacheDir, name).apply { writeBytes(wav(seconds)) }

    /** Insere no MediaStore e espera o sistema calcular a duração. Retorna a URI do item. */
    suspend fun insertIntoMediaStore(
        context: Context, displayName: String, seconds: Int = 31, dir: String = TEST_DIR, mime: String = "audio/x-wav", bytes: ByteArray = wav(seconds),
    ): Uri {
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, dir)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val item = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)!!
            resolver.openOutputStream(item)!!.use { it.write(bytes) }
            resolver.update(item, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            item
        } else {
            @Suppress("DEPRECATION")
            val folder = File(Environment.getExternalStorageDirectory(), dir).apply { mkdirs() }
            val file = File(folder, displayName).apply { writeBytes(bytes) }
            scan(context, file) ?: error("scanner não indexou $file")
        }
        waitForDuration(context, uri)
        return uri
    }

    fun delete(context: Context, uri: Uri) {
        runCatching { context.contentResolver.delete(uri, null, null) }
    }

    private suspend fun scan(context: Context, file: File): Uri? = suspendCancellableCoroutine { cont ->
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("audio/x-wav")) { _, uri -> cont.resume(uri) }
    }

    private suspend fun waitForDuration(context: Context, uri: Uri) = withTimeout(30_000) {
        while (true) {
            val duration = context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DURATION), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
            }
            if (duration != null && duration > 0) return@withTimeout
            delay(250)
        }
    }

    @Suppress("unused")
    private fun OutputStream.writeAll(b: ByteArray) = write(b)
}
