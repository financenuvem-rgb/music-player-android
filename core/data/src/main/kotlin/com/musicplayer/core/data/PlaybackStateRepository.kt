package com.musicplayer.core.data

import com.musicplayer.core.database.dao.PlaybackDao
import com.musicplayer.core.database.entity.PlaybackStateEntity
import com.musicplayer.core.database.entity.QueueItemEntity
import com.musicplayer.core.database.entity.TrackRef
import com.musicplayer.core.model.Track
import javax.inject.Inject
import javax.inject.Singleton

data class SavedQueue(val tracks: List<Track>, val index: Int, val positionMs: Long, val shuffle: Boolean, val repeatMode: Int)

/** Fila e posição para retomada (seção 12). Faixas que sumiram do índice são descartadas na restauração. */
@Singleton
class PlaybackStateRepository @Inject constructor(
    private val dao: PlaybackDao,
    private val library: LibraryRepository,
) {
    suspend fun save(tracks: List<Track>, index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int) {
        val items = tracks.mapIndexed { i, t ->
            QueueItemEntity(i, t.id, TrackRef(t.relativePath, t.fileName, t.title, t.artist, t.durationMs))
        }
        dao.replaceQueue(items, PlaybackStateEntity(0, index, positionMs, shuffle, repeatMode, System.currentTimeMillis()))
    }

    suspend fun savePosition(index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int) {
        dao.saveState(PlaybackStateEntity(0, index, positionMs, shuffle, repeatMode, System.currentTimeMillis()))
    }

    suspend fun restore(): SavedQueue? {
        val state = dao.state() ?: return null
        val queue = dao.queue()
        if (queue.isEmpty()) return null
        val current = queue.getOrNull(state.currentIndex)?.trackId
        val tracks = library.tracks(queue.map { it.trackId })
        if (tracks.isEmpty()) return null
        val index = tracks.indexOfFirst { it.id == current }
        return SavedQueue(tracks, index.coerceAtLeast(0), if (index >= 0) state.positionMs else 0, state.shuffle, state.repeatMode)
    }
}
