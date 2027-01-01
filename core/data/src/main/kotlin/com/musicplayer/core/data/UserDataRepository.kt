package com.musicplayer.core.data

import com.musicplayer.core.database.dao.UserDataDao
import com.musicplayer.core.database.entity.TrackRef
import com.musicplayer.core.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** Favoritos e contagem de reproduções. As telas de playlists e de histórico chegam na F3 e leem os mesmos dados. */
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

    private fun Track.ref() = TrackRef(relativePath, fileName, title, artist, durationMs)
}
