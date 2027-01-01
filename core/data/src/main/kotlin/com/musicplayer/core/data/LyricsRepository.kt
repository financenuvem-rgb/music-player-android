package com.musicplayer.core.data

import android.net.Uri
import com.musicplayer.core.database.dao.LyricsDao
import com.musicplayer.core.database.entity.LyricsEntity
import com.musicplayer.core.datastore.PreferencesRepository
import com.musicplayer.core.model.Lyrics
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

enum class LyricsLookup { IDLE, SEARCHING, NOT_FOUND, FAILED }

/** Letra de uma faixa. [saved] indica que está guardada no app e pode ser apagada; [lookup], como anda a busca na internet. */
data class TrackLyrics(val lyrics: Lyrics? = null, val saved: Boolean = false, val lookup: LyricsLookup = LyricsLookup.IDLE)

/**
 * Ordem: a letra que o usuário guardou, a do aparelho (arquivo .lrc ou gravada na música) e a da internet. Esta fica
 * guardada, mas cede a vez se a música ganhar letra própria. A busca só acontece com a letra aberta na tela.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class LyricsRepository @Inject constructor(
    private val dao: LyricsDao,
    private val library: LibraryRepository,
    private val device: DeviceLyrics,
    private val online: OnlineLyrics,
    private val preferences: PreferencesRepository,
) {
    /** Não repete, até o app fechar, a busca do que não existe. */
    private val missing: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    fun lyrics(trackId: Long): Flow<TrackLyrics> =
        combine(dao.observe(trackId), preferences.preferences.map { it.onlineLyrics }.distinctUntilChanged()) { row, allowed -> row to allowed }
            .distinctUntilChanged()
            .transformLatest { (row, allowed) ->
                if (row != null && row.source != ONLINE && row.source != DELETED) {
                    emit(TrackLyrics(Lyrics.parse(row.content), saved = true))
                    return@transformLatest
                }
                val track = library.track(trackId)
                val own = track?.let { device.find(it) }
                when {
                    own != null -> emit(TrackLyrics(own))
                    row?.source == ONLINE -> emit(TrackLyrics(Lyrics.parse(row.content), saved = true))
                    // Apagada de propósito: não volta sozinha.
                    track == null || !allowed || row != null -> emit(TrackLyrics())
                    trackId in missing -> emit(TrackLyrics(lookup = LyricsLookup.NOT_FOUND))
                    else -> {
                        emit(TrackLyrics(lookup = LyricsLookup.SEARCHING))
                        // Achando, a gravação no banco faz este fluxo emitir a letra.
                        val result = search(trackId)
                        if (result != LyricsLookup.IDLE) emit(TrackLyrics(lookup = result))
                    }
                }
            }.flowOn(Dispatchers.Default)

    /** Busca na internet e guarda. [LyricsLookup.IDLE] quando achou. */
    private suspend fun search(trackId: Long): LyricsLookup {
        val track = library.track(trackId) ?: return LyricsLookup.NOT_FOUND
        return when (val r = online.find(track.title, track.artist, track.durationMs)) {
            is OnlineResult.Found -> { store(trackId, r.lyrics, ONLINE); LyricsLookup.IDLE }
            OnlineResult.NotFound -> { missing += trackId; LyricsLookup.NOT_FOUND }
            OnlineResult.Failed -> LyricsLookup.FAILED
        }
    }

    /** Nova tentativa pedida pelo usuário, mesmo depois de apagar. Só para faixa sem letra. */
    suspend fun retry(trackId: Long): LyricsLookup {
        missing -= trackId
        return search(trackId)
    }

    /** Letra vazia apaga a guardada. */
    suspend fun save(trackId: Long, lyrics: Lyrics, fromFile: Boolean = false) {
        if (lyrics.lines.none { it.text.isNotBlank() }) delete(trackId) else store(trackId, lyrics, if (fromFile) "file" else "edited")
    }

    /** Deixa uma marca no lugar, para a busca automática não trazer de volta a letra apagada. */
    suspend fun delete(trackId: Long) = store(trackId, Lyrics(emptyList()), DELETED)

    private suspend fun store(trackId: Long, lyrics: Lyrics, source: String) = dao.save(
        LyricsEntity(
            trackId = trackId, source = source, format = if (lyrics.synced) "lrc" else "text",
            content = lyrics.serialize(), offsetMs = 0, updatedAt = System.currentTimeMillis(),
        ),
    )

    suspend fun read(file: Uri): Lyrics? = device.read(file)

    private companion object {
        const val ONLINE = "online"
        const val DELETED = "deleted"
    }
}
