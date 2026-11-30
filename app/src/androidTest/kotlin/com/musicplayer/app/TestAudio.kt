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

    fun cacheFile(context: Context, name: String, seconds: Int): File =
        File(context.cacheDir, name).apply { writeBytes(wav(seconds)) }

    /** Insere no MediaStore e espera o sistema calcular a duração. Retorna a URI do item. */
    suspend fun insertIntoMediaStore(context: Context, displayName: String, seconds: Int = 31): Uri {
        val bytes = wav(seconds)
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
                put(MediaStore.Audio.Media.RELATIVE_PATH, TEST_DIR)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val item = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)!!
            resolver.openOutputStream(item)!!.use { it.write(bytes) }
            resolver.update(item, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            item
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "MPF1Test").apply { mkdirs() }
            val file = File(dir, displayName).apply { writeBytes(bytes) }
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
