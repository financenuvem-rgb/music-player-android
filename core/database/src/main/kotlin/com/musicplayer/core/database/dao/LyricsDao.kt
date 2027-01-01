package com.musicplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.musicplayer.core.database.entity.LyricsEntity
import kotlinx.coroutines.flow.Flow

/** Letras coladas, editadas ou abertas de arquivo. A gravada na música é lida dela e não ocupa o banco. */
@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics WHERE trackId = :trackId")
    fun observe(trackId: Long): Flow<LyricsEntity?>

    @Upsert suspend fun save(lyrics: LyricsEntity)

    @Query("DELETE FROM lyrics WHERE trackId = :trackId")
    suspend fun delete(trackId: Long)
}
