package com.musicplayer.core.data

import com.musicplayer.core.common.TextNormalizer
import com.musicplayer.core.database.dao.NewEntry
import com.musicplayer.core.database.dao.UserDataDao
import com.musicplayer.core.database.entity.TrackRef
import com.musicplayer.core.model.PlaylistSummary
import com.musicplayer.core.model.PlaylistTrack
import com.musicplayer.core.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Listas de reprodução, favoritos e contagem de reproduções. A tela de histórico chega na F3 e lê os mesmos dados. */
@Singleton
class UserDataRepository @Inject constructor(
    private val dao: UserDataDao,
    private val library: LibraryRepository,
) {
    fun isFavorite(trackId: Long): Flow<Boolean> = dao.observeIsFavorite(trackId)

    suspend fun toggleFavorite(trackId: Long) {
        val track = library.track(trackId) ?: return
        dao.toggleFavorite(trackId, track.ref(), System.currentTimeMillis())
    }

    suspend fun countPlay(trackId: Long) {
        val track = library.track(trackId) ?: return
        dao.countPlay(trackId, track.ref(), System.currentTimeMillis())
    }

    /** Favoritos primeiro, depois em ordem alfabética. */
    val playlists: Flow<List<PlaylistSummary>> = dao.observePlaylists().map { rows ->
        rows.map { PlaylistSummary(it.id, it.name, it.type == UserDataDao.SYSTEM, it.trackCount, it.durationMs, it.artUris?.split(' ').orEmpty()) }
            .sortedWith(compareBy({ !it.isFavorites }, { TextNormalizer.key(it.name) }))
    }

    fun playlistTracks(id: Long): Flow<List<PlaylistTrack>> =
        dao.observePlaylistTracks(id).map { rows -> rows.map { PlaylistTrack(it.entryId, it.track.asModel()) } }

    suspend fun ensureFavorites() { dao.ensureFavorites(System.currentTimeMillis()) }
    suspend fun createPlaylist(name: String): Long = dao.createPlaylist(name.trim(), System.currentTimeMillis())
    suspend fun renamePlaylist(id: Long, name: String) = dao.renamePlaylist(id, name.trim(), System.currentTimeMillis())
    suspend fun deletePlaylist(id: Long) = dao.deletePlaylist(id)
    suspend fun addToPlaylist(id: Long, tracks: List<Track>): Int = dao.addToPlaylist(id, tracks.map { NewEntry(it.id, it.ref()) }, System.currentTimeMillis())
    suspend fun removeEntry(entryId: Long) = dao.removeEntry(entryId)
    suspend fun moveEntry(playlistId: Long, entryId: Long, targetId: Long) = dao.moveEntry(playlistId, entryId, targetId, System.currentTimeMillis())

    private fun Track.ref() = TrackRef(relativePath, fileName, title, artist, durationMs)
}
