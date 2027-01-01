package com.musicplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.musicplayer.core.database.entity.PlaylistEntity
import com.musicplayer.core.database.entity.PlaylistEntryEntity
import com.musicplayer.core.database.entity.TrackEntity
import com.musicplayer.core.database.entity.TrackRef
import com.musicplayer.core.database.entity.TrackStatsEntity
import kotlinx.coroutines.flow.Flow

data class PlaylistRow(val id: Long, val name: String, val type: String, val trackCount: Int, val durationMs: Long, val artUris: String?)

data class PlaylistTrackRow(val entryId: Long, @Embedded val track: TrackEntity)

data class NewEntry(val trackId: Long, val ref: TrackRef)

/** Dados do usuário: listas de reprodução, favoritos (lista do sistema) e contagem de reproduções. */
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
        val id = ensureFavorites(now)
        if (deleteEntry(id, trackId) > 0) return false
        insertEntry(PlaylistEntryEntity(playlistId = id, trackId = trackId, position = nextPosition(id), ref = ref))
        return true
    }

    @Transaction
    open suspend fun ensureFavorites(now: Long): Long = favoritesId() ?: insertPlaylist(
        PlaylistEntity(name = FAVORITES, type = SYSTEM, rulesJson = null, coverUri = null, createdAt = now, updatedAt = now),
    )

    /**
     * Contagem, duração e capas só das faixas que estão no aparelho; as demais continuam guardadas na lista.
     * As capas vêm separadas por espaço, uma por álbum, na ordem da lista.
     */
    @Query(
        """
        SELECT p.id, p.name, p.type,
            (SELECT COUNT(*) FROM playlist_entry e JOIN track t ON t.id = e.trackId WHERE e.playlistId = p.id AND t.isHidden = 0) AS trackCount,
            (SELECT COALESCE(SUM(t.durationMs), 0) FROM playlist_entry e JOIN track t ON t.id = e.trackId WHERE e.playlistId = p.id AND t.isHidden = 0) AS durationMs,
            (SELECT GROUP_CONCAT(uri, ' ') FROM (
                SELECT t.uri AS uri, MIN(e.position) AS pos FROM playlist_entry e JOIN track t ON t.id = e.trackId
                WHERE e.playlistId = p.id AND t.isHidden = 0 GROUP BY COALESCE(t.albumKey, t.id) ORDER BY pos LIMIT 4)) AS artUris
        FROM playlist p WHERE p.type IN ('$SYSTEM', '$MANUAL')
        """,
    )
    abstract fun observePlaylists(): Flow<List<PlaylistRow>>

    @Query(
        """
        SELECT e.id AS entryId, t.* FROM playlist_entry e JOIN track t ON t.id = e.trackId
        WHERE e.playlistId = :playlistId AND t.isHidden = 0 ORDER BY e.position, e.id
        """,
    )
    abstract fun observePlaylistTracks(playlistId: Long): Flow<List<PlaylistTrackRow>>

    suspend fun createPlaylist(name: String, now: Long): Long =
        insertPlaylist(PlaylistEntity(name = name, type = MANUAL, rulesJson = null, coverUri = null, createdAt = now, updatedAt = now))

    @Query("UPDATE playlist SET name = :name, updatedAt = :now WHERE id = :id AND type = '$MANUAL'")
    abstract suspend fun renamePlaylist(id: Long, name: String, now: Long)

    @Query("DELETE FROM playlist WHERE id = :id AND type = '$MANUAL'")
    abstract suspend fun deletePlaylist(id: Long)

    @Query("SELECT trackId FROM playlist_entry WHERE playlistId = :playlistId")
    protected abstract suspend fun trackIds(playlistId: Long): List<Long>

    @Query("SELECT id FROM playlist_entry WHERE playlistId = :playlistId ORDER BY position, id")
    protected abstract suspend fun entryIds(playlistId: Long): List<Long>

    @Query("UPDATE playlist_entry SET position = :position WHERE id = :entryId")
    protected abstract suspend fun setPosition(entryId: Long, position: Int)

    @Query("UPDATE playlist SET updatedAt = :now WHERE id = :playlistId")
    protected abstract suspend fun touch(playlistId: Long, now: Long)

    @Query("DELETE FROM playlist_entry WHERE id = :entryId")
    abstract suspend fun removeEntry(entryId: Long)

    /** Acrescenta ao fim, sem repetir música que já está na lista. Devolve quantas entraram. */
    @Transaction
    open suspend fun addToPlaylist(playlistId: Long, entries: List<NewEntry>, now: Long): Int {
        val present = trackIds(playlistId).toHashSet()
        var position = nextPosition(playlistId)
        var added = 0
        for (e in entries) {
            if (!present.add(e.trackId)) continue
            insertEntry(PlaylistEntryEntity(playlistId = playlistId, trackId = e.trackId, position = position++, ref = e.ref))
            added++
        }
        if (added > 0) touch(playlistId, now)
        return added
    }

    /** Leva [entryId] para o lugar de [targetId]; as outras se ajustam. */
    @Transaction
    open suspend fun moveEntry(playlistId: Long, entryId: Long, targetId: Long, now: Long) {
        val ids = entryIds(playlistId).toMutableList()
        val from = ids.indexOf(entryId)
        val to = ids.indexOf(targetId)
        if (from < 0 || to < 0 || from == to) return
        ids.add(to, ids.removeAt(from))
        ids.forEachIndexed { i, id -> setPosition(id, i) }
        touch(playlistId, now)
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
        const val MANUAL = "manual"
        const val FAVORITES = "favorites"
    }
}
