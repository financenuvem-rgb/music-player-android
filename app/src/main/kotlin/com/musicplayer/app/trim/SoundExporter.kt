package com.musicplayer.app.trim

import android.content.ContentValues
import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.musicplayer.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

enum class SoundKind { RINGTONE, NOTIFICATION, MUSIC }

internal fun Track.clip(range: TrimRange): MediaItem = MediaItem.Builder().setUri(uri).setMimeType(mimeType)
    .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(range.startMs).setEndPositionMs(range.endMs).build())
    .build()

/** Grava o trecho como um arquivo M4A novo. A música original é só lida, nunca alterada. */
@OptIn(UnstableApi::class)
class SoundExporter @Inject constructor(@ApplicationContext private val context: Context) {

    /** Android 10 ou mais novo: salva direto na pasta certa, sem permissão de armazenamento. */
    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun saveToLibrary(track: Track, range: TrimRange, name: String, kind: SoundKind): Uri = withExport(track, range) { file ->
        val resolver = context.contentResolver
        val folder = when (kind) {
            SoundKind.RINGTONE -> Environment.DIRECTORY_RINGTONES
            SoundKind.NOTIFICATION -> Environment.DIRECTORY_NOTIFICATIONS
            SoundKind.MUSIC -> Environment.DIRECTORY_MUSIC + "/Cortes"
        }
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.m4a")
            put(MediaStore.Audio.Media.MIME_TYPE, MIME)
            put(MediaStore.Audio.Media.RELATIVE_PATH, folder)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values))
        try {
            copy(file, uri)
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        uri
    }

    /** Android 8 e 9: o usuário escolhe onde salvar, e [target] é o arquivo que ele criou. */
    suspend fun saveTo(track: Track, range: TrimRange, target: Uri) = withExport(track, range) { copy(it, target) }

    fun canSetDefault(): Boolean = Settings.System.canWrite(context)

    /** Define o som padrão do aparelho. Devolve false se o Android recusar. */
    fun setDefault(uri: Uri, kind: SoundKind): Boolean {
        val type = when (kind) {
            SoundKind.RINGTONE -> RingtoneManager.TYPE_RINGTONE
            SoundKind.NOTIFICATION -> RingtoneManager.TYPE_NOTIFICATION
            SoundKind.MUSIC -> return false
        }
        if (!canSetDefault()) return false
        return runCatching { RingtoneManager.setActualDefaultRingtoneUri(context, type, uri) }.isSuccess
    }

    private fun copy(file: File, target: Uri) {
        checkNotNull(context.contentResolver.openOutputStream(target, "w")).use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    private suspend fun <T> withExport(track: Track, range: TrimRange, use: (File) -> T): T {
        val file = withContext(Dispatchers.IO) { File.createTempFile("corte", ".m4a", context.cacheDir) }
        try {
            export(track, range, file)
            return withContext(Dispatchers.IO) { use(file) }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
    }

    /** Recodifica para AAC: funciona com todo formato que o aparelho toca e corta no ponto exato. */
    private suspend fun export(track: Track, range: TrimRange, file: File) = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { cont ->
            val transformer = Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(Unit) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (cont.isActive) cont.resumeWithException(exportException)
                    }
                })
                .build()
            transformer.start(EditedMediaItem.Builder(track.clip(range)).setRemoveVideo(true).build(), file.absolutePath)
            cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { transformer.cancel() } }
        }
    }

    companion object {
        const val MIME = "audio/mp4"
    }
}
