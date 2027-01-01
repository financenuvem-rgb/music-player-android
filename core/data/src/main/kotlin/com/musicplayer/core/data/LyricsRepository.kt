package com.musicplayer.core.data

import android.net.Uri
import com.musicplayer.core.database.dao.LyricsDao
import com.musicplayer.core.database.entity.LyricsEntity
import com.musicplayer.core.model.Lyrics
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Letra de uma faixa. [saved] indica que está guardada no app e pode ser apagada. */
data class TrackLyrics(val lyrics: Lyrics, val saved: Boolean)

/** A letra guardada pelo usuário vale mais que a do arquivo .lrc ou a gravada na música. */
@Singleton
class LyricsRepository @Inject constructor(
    private val dao: LyricsDao,
    private val library: LibraryRepository,
    private val device: DeviceLyrics,
) {
    fun lyrics(trackId: Long): Flow<TrackLyrics?> = dao.observe(trackId).map { row ->
        if (row != null) TrackLyrics(Lyrics.parse(row.content), saved = true)
        else library.track(trackId)?.let { device.find(it) }?.let { TrackLyrics(it, saved = false) }
    }.flowOn(Dispatchers.Default)

    /** Letra vazia apaga a guardada. */
    suspend fun save(trackId: Long, lyrics: Lyrics, fromFile: Boolean = false) {
        if (lyrics.lines.none { it.text.isNotBlank() }) return delete(trackId)
        dao.save(
            LyricsEntity(
                trackId = trackId, source = if (fromFile) "file" else "edited", format = if (lyrics.synced) "lrc" else "text",
                content = lyrics.serialize(), offsetMs = 0, updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun delete(trackId: Long) = dao.delete(trackId)

    suspend fun read(file: Uri): Lyrics? = device.read(file)
}
