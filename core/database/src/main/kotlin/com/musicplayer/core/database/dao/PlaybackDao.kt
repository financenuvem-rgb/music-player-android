package com.musicplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.musicplayer.core.database.entity.PlaybackStateEntity
import com.musicplayer.core.database.entity.QueueItemEntity

/** Fila e estado para retomada. Uso completo na F2; a F1 só estabelece o esquema. */
@Dao
abstract class PlaybackDao {
    @Query("SELECT * FROM queue_item ORDER BY position")
    abstract suspend fun queue(): List<QueueItemEntity>

    @Query("SELECT * FROM playback_state WHERE id = 0")
    abstract suspend fun state(): PlaybackStateEntity?

    @Query("DELETE FROM queue_item") protected abstract suspend fun clearQueue()
    @Insert protected abstract suspend fun insertQueue(items: List<QueueItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun saveState(state: PlaybackStateEntity)

    @Transaction
    open suspend fun replaceQueue(items: List<QueueItemEntity>, state: PlaybackStateEntity) {
        clearQueue()
        insertQueue(items)
        saveState(state)
    }
}
