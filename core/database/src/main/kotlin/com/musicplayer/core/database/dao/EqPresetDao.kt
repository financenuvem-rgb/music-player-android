package com.musicplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.musicplayer.core.database.entity.EqPresetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EqPresetDao {
    @Query("SELECT * FROM eq_preset ORDER BY isSystem DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<EqPresetEntity>>

    @Upsert
    suspend fun upsert(preset: EqPresetEntity): Long

    @Query("DELETE FROM eq_preset WHERE id = :id AND isSystem = 0")
    suspend fun deleteCustom(id: Long)
}
