package com.musicplayer.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Cópia da identidade da faixa guardada junto dos dados do usuário, para recasar após reindexação,
 * reinstalação ou restauração (seção 28). Sem chave estrangeira para `track`: o índice é descartável,
 * os dados do usuário não.
 */
data class TrackRef(
    val refRelativePath: String,
    val refFileName: String,
    val refTitle: String,
    val refArtist: String?,
    val refDurationMs: Long,
)

@Entity(tableName = "playlist")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** manual, system, smart. Favoritos é playlist do sistema. */
    val type: String,
    val rulesJson: String?,
    val coverUri: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "playlist_entry",
    foreignKeys = [
        ForeignKey(entity = PlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["playlistId", "position"]), Index(value = ["trackId"])],
)
data class PlaylistEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val trackId: Long,
    val position: Int,
    @Embedded val ref: TrackRef,
)

@Entity(tableName = "play_event", indices = [Index(value = ["trackId"]), Index(value = ["startedAt"])])
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val startedAt: Long,
    val playedMs: Long,
    val completed: Boolean,
    val skipped: Boolean,
    val outputType: String?,
    val carProfileId: Long?,
    @Embedded val ref: TrackRef,
)

@Entity(tableName = "track_stats")
data class TrackStatsEntity(
    @PrimaryKey val trackId: Long,
    val playCount: Int,
    val skipCount: Int,
    val totalPlayedMs: Long,
    val lastPlayedAt: Long?,
    @Embedded val ref: TrackRef,
)

@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val trackId: Long,
    /** file, edited, online, deleted (marca sem conteúdo: a busca automática não a traz de volta) */
    val source: String,
    /** text, lrc, lrc_word */
    val format: String,
    val content: String,
    @ColumnInfo(defaultValue = "0") val offsetMs: Long,
    val updatedAt: Long,
)

/** Preset de EQ em formato independente do motor (bandas como JSON [{"f":Hz,"g":dB}]). */
@Entity(tableName = "eq_preset")
data class EqPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isSystem: Boolean,
    val bandsJson: String,
    val preampDb: Float,
    val bassDb: Float,
    val trebleDb: Float,
    val balance: Float,
)

@Entity(tableName = "output_profile")
data class OutputProfileEntity(
    /** tipo + nome/endereço da saída */
    @PrimaryKey val outputKey: String,
    val presetId: Long?,
    val initialVolume: Float?,
)

@Entity(tableName = "car_profile", indices = [Index(value = ["bluetoothKey"])])
data class CarProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val bluetoothKey: String?,
    val connectionType: String,
    val capabilitiesJson: String?,
    val simplifiedMetadata: Boolean,
    val ignoreAutoplay: Boolean,
    val resume: Boolean,
    val notes: String?,
)

@Entity(tableName = "queue_item")
data class QueueItemEntity(
    @PrimaryKey val position: Int,
    val trackId: Long,
    @Embedded val ref: TrackRef,
)

/** Linha única (id = 0) com o estado para retomada. */
@Entity(tableName = "playback_state")
data class PlaybackStateEntity(
    @PrimaryKey val id: Int = 0,
    val currentIndex: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
    val updatedAt: Long,
)
