package com.musicplayer.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import com.musicplayer.core.database.dao.EqPresetDao
import com.musicplayer.core.database.dao.LibraryDao
import com.musicplayer.core.database.dao.LyricsDao
import com.musicplayer.core.database.dao.PlaybackDao
import com.musicplayer.core.database.dao.UserDataDao
import com.musicplayer.core.database.entity.AlbumEntity
import com.musicplayer.core.database.entity.ArtistEntity
import com.musicplayer.core.database.entity.CarProfileEntity
import com.musicplayer.core.database.entity.EqPresetEntity
import com.musicplayer.core.database.entity.ExcludedFolderEntity
import com.musicplayer.core.database.entity.FolderEntity
import com.musicplayer.core.database.entity.GenreEntity
import com.musicplayer.core.database.entity.LyricsEntity
import com.musicplayer.core.database.entity.MetadataOverrideEntity
import com.musicplayer.core.database.entity.OutputProfileEntity
import com.musicplayer.core.database.entity.PlayEventEntity
import com.musicplayer.core.database.entity.PlaybackStateEntity
import com.musicplayer.core.database.entity.PlaylistEntity
import com.musicplayer.core.database.entity.PlaylistEntryEntity
import com.musicplayer.core.database.entity.QueueItemEntity
import com.musicplayer.core.database.entity.TrackEntity
import com.musicplayer.core.database.entity.TrackFtsEntity
import com.musicplayer.core.database.entity.TrackStatsEntity

/**
 * Banco v1 (seção 27). Regras de evolução em docs/decisoes/ADR-003-banco-e-migracoes.md:
 * todo incremento de versão exige esquema exportado, migração em [DatabaseMigrations.ALL]
 * e teste de migração; migração destrutiva é proibida.
 */
@Database(
    version = MusicDatabase.VERSION,
    exportSchema = true,
    entities = [
        TrackEntity::class, TrackFtsEntity::class, AlbumEntity::class, ArtistEntity::class, GenreEntity::class,
        FolderEntity::class, ExcludedFolderEntity::class, MetadataOverrideEntity::class,
        PlaylistEntity::class, PlaylistEntryEntity::class, PlayEventEntity::class, TrackStatsEntity::class,
        LyricsEntity::class, EqPresetEntity::class, OutputProfileEntity::class, CarProfileEntity::class,
        QueueItemEntity::class, PlaybackStateEntity::class,
    ],
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun playbackDao(): PlaybackDao
    abstract fun eqPresetDao(): EqPresetDao
    abstract fun userDataDao(): UserDataDao
    abstract fun lyricsDao(): LyricsDao

    companion object {
        const val VERSION = 1
        const val NAME = "music.db"
    }
}

object DatabaseMigrations {
    /** Migrações em ordem (1→2, 2→3, ...). Vazio na v1. */
    val ALL: Array<Migration> = emptyArray()
}
