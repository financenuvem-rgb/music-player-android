package com.musicplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.musicplayer.core.database.entity.PlaylistEntity
import com.musicplayer.core.database.entity.PlaylistEntryEntity
import com.musicplayer.core.database.entity.TrackRef
import com.musicplayer.core.database.entity.TrackStatsEntity
import kotlinx.coroutines.flow.Flow

/** Dados do usuário que a F2 já grava: favoritos (playlist do sistema) e contagem de reproduções. */
@Dao
abstract class UserDataDao {
    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM playlist_entry e JOIN playlist p ON p.id = e.playlistId
        WHERE p.type = '$SYSTEM' AND p.name = '$FAVORITES' AND e.trackId = :trackId)
        """,
    )
    abstract fun observeIsFavorite(trackId: Long): Flow<Boolean>

    @Query("SELECT id FROM playlist WHERE type = '$SYSTEM' AND name = '$FAVORITES' LIMIT 1")
    protected abstract suspend fun favoritesId(): Long?

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_entry WHERE playlistId = :playlistId")
    protected abstract suspend fun nextPosition(playlistId: Long): Int

    @Query("DELETE FROM playlist_entry WHERE playlistId = :playlistId AND trackId = :trackId")
    protected abstract suspend fun deleteEntry(playlistId: Long, trackId: Long): Int

    @Insert protected abstract suspend fun insertPlaylist(playlist: PlaylistEntity): Long
    @Insert protected abstract suspend fun insertEntry(entry: PlaylistEntryEntity)

    /** Alterna o favorito e devolve o novo estado. */
    @Transaction
    open suspend fun toggleFavorite(trackId: Long, ref: TrackRef, now: Long): Boolean {
        val id = favoritesId() ?: insertPlaylist(
            PlaylistEntity(name = FAVORITES, type = SYSTEM, rulesJson = null, coverUri = null, createdAt = now, updatedAt = now),
        )
        if (deleteEntry(id, trackId) > 0) return false
        insertEntry(PlaylistEntryEntity(playlistId = id, trackId = trackId, position = nextPosition(id), ref = ref))
        return true
    }

    @Query("SELECT * FROM track_stats WHERE trackId = :trackId")
    abstract suspend fun stats(trackId: Long): TrackStatsEntity?

    @Upsert protected abstract suspend fun upsertStats(stats: TrackStatsEntity)

    @Transaction
    open suspend fun countPlay(trackId: Long, ref: TrackRef, now: Long) {
        val current = stats(trackId) ?: TrackStatsEntity(trackId, 0, 0, 0, null, ref)
        upsertStats(current.copy(playCount = current.playCount + 1, lastPlayedAt = now, ref = ref))
    }

    companion object {
        const val SYSTEM = "system"
        const val FAVORITES = "favorites"
    }
}
