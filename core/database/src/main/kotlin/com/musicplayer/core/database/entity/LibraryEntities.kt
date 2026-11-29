package com.musicplayer.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

/** Índice da biblioteca (seção 27). Reconstruível a partir do MediaStore. */
@Entity(
    tableName = "track",
    indices = [
        Index(value = ["mediaStoreId"], unique = true),
        Index(value = ["volume", "relativePath", "fileName"]),
        Index(value = ["albumKey"]),
        Index(value = ["artistKey"]),
        Index(value = ["genreKey"]),
        Index(value = ["title"]),
    ],
)
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaStoreId: Long,
    val uri: String,
    val volume: String,
    val relativePath: String,
    val fileName: String,
    val title: String,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val albumKey: String,
    val artistKey: String,
    val genre: String?,
    val genreKey: String,
    val composer: String?,
    val year: Int?,
    val trackNo: Int?,
    val discNo: Int?,
    val durationMs: Long,
    val mimeType: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val size: Long,
    val dateAdded: Long,
    val dateModified: Long,
    @ColumnInfo(defaultValue = "0") val hasEmbeddedLyrics: Boolean = false,
    val replayGainTrack: Float? = null,
    val replayGainAlbum: Float? = null,
    @ColumnInfo(defaultValue = "0") val isHidden: Boolean = false,
)

/**
 * Tabela FTS4 com textos já normalizados (sem acentos/maiúsculas), rowid = track.id.
 * Mantida pelo [com.musicplayer.core.database.dao.LibraryDao] na mesma transação da faixa.
 */
@Fts4
@Entity(tableName = "track_fts")
data class TrackFtsEntity(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val composer: String,
)

@Entity(tableName = "album", indices = [Index(value = ["key"], unique = true)])
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val artist: String?,
    val key: String,
    val coverUri: String?,
    val trackCount: Int,
    val year: Int?,
)

@Entity(tableName = "artist", indices = [Index(value = ["key"], unique = true)])
data class ArtistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val key: String,
    val coverUri: String?,
    val trackCount: Int,
)

@Entity(tableName = "genre", indices = [Index(value = ["key"], unique = true)])
data class GenreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val key: String,
    val coverUri: String?,
    val trackCount: Int,
)

@Entity(tableName = "folder", indices = [Index(value = ["volume", "relativePath"], unique = true)])
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val volume: String,
    val relativePath: String,
    val trackCount: Int,
)

@Entity(tableName = "excluded_folder", indices = [Index(value = ["volume", "relativePath"], unique = true)])
data class ExcludedFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val volume: String,
    val relativePath: String,
    val addedAt: Long,
)

/** Edições feitas só no app, sem tocar no arquivo. */
@Entity(tableName = "metadata_override", primaryKeys = ["trackId", "field"])
data class MetadataOverrideEntity(
    val trackId: Long,
    val field: String,
    val value: String?,
)
