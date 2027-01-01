package com.musicplayer.core.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.inspector.MetadataRetriever
import com.musicplayer.core.common.IoDispatcher
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.model.Lyrics
import com.musicplayer.core.model.LyricsBytes
import com.musicplayer.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext

/** Letras que já estão no aparelho: arquivo .lrc com o nome da música, na mesma pasta, ou gravada no próprio áudio. */
@Singleton
class DeviceLyrics @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun find(track: Track): Lyrics? = attempt("lrc") { sidecar(track) } ?: attempt("embedded") { embedded(track) }

    /** Lê um arquivo escolhido pelo usuário. Nulo se não for letra. */
    suspend fun read(uri: Uri): Lyrics? = attempt("file") { context.contentResolver.openInputStream(uri)?.use(::parse) }

    private suspend fun attempt(what: String, block: suspend () -> Lyrics?): Lyrics? = withContext(io) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(PROBE_LOG_TAG, "lyrics_${what}_failed", e)
            null
        }
    }

    private fun parse(input: InputStream): Lyrics? {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            buffer.write(chunk, 0, n)
            if (buffer.size() > MAX_FILE) return null
        }
        return LyricsBytes.decodeFile(buffer.toByteArray())?.let(Lyrics::parse)?.orNull()
    }

    private fun sidecar(track: Track): Lyrics? {
        val name = track.fileName.substringBeforeLast('.')
        // O Android trata .lrc como legenda, que a permissão de áudio já deixa ler. Pelo caminho aparece até o arquivo
        // recém-copiado, que o índice do sistema ainda esconde.
        @Suppress("DEPRECATION")
        val path = context.contentResolver.query(Uri.parse(track.uri), arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        val folder = path?.let { File(it).parentFile }
        for (extension in listOf("lrc", "LRC")) {
            try {
                File(folder, "$name.$extension").inputStream().use(::parse)?.let { return it }
            } catch (_: IOException) {
                // Não existe ou este Android não lê pelo caminho.
            }
        }
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.Q) return null
        val files = MediaStore.Files.getContentUri(track.volume)
        val id = context.contentResolver.query(
            files, arrayOf(MediaStore.Files.FileColumns._ID),
            "${MediaStore.Files.FileColumns.RELATIVE_PATH} = ? AND ${MediaStore.Files.FileColumns.DISPLAY_NAME} IN (?, ?)",
            arrayOf(track.relativePath, "$name.lrc", "$name.LRC"), null,
        )?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return null
        return context.contentResolver.openInputStream(MediaStore.Files.getContentUri(track.volume, id))?.use(::parse)
    }

    /** MP3 (USLT e SYLT), M4A, FLAC, OGG e Opus. Entre várias, prefere a que tem tempo marcado. */
    @OptIn(UnstableApi::class)
    private suspend fun embedded(track: Track): Lyrics? {
        val groups = MetadataRetriever.Builder(context, MediaItem.fromUri(track.uri)).build().use { it.retrieveTrackGroups().await() }
        val found = ArrayList<Lyrics>()
        for (g in 0 until groups.length) {
            val group = groups[g]
            for (f in 0 until group.length) {
                val metadata = group.getFormat(f).metadata ?: continue
                for (i in 0 until metadata.length()) lyrics(metadata.get(i))?.orNull()?.let(found::add)
            }
        }
        return found.firstOrNull { it.synced } ?: found.firstOrNull()
    }

    @OptIn(UnstableApi::class)
    private fun lyrics(entry: Metadata.Entry): Lyrics? = when (entry) {
        is BinaryFrame -> when (entry.id) {
            "USLT", "ULT" -> LyricsBytes.uslt(entry.data)?.let(Lyrics::parse)
            "SYLT", "SLT" -> LyricsBytes.sylt(entry.data)
            else -> null
        }
        is TextInformationFrame ->
            if (entry.id == "USLT" || (entry.id == "TXXX" && entry.description.isLyrics())) Lyrics.parse(entry.values.joinToString("\n")) else null
        is VorbisComment -> if (entry.key.isLyrics()) Lyrics.parse(entry.value) else null
        else -> null
    }

    private fun String?.isLyrics() = this != null && uppercase().replace(" ", "") in KEYS
    private fun Lyrics.orNull() = takeIf { l -> l.lines.any { it.text.isNotBlank() } }

    private companion object {
        const val MAX_FILE = 1 shl 20
        val KEYS = setOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "UNSYNCED_LYRICS", "SYNCED_LYRICS")
    }
}
