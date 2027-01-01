package com.musicplayer.core.database.di

import android.content.Context
import androidx.room.Room
import com.musicplayer.core.database.DatabaseMigrations
import com.musicplayer.core.database.MusicDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): MusicDatabase =
        Room.databaseBuilder(context, MusicDatabase::class.java, MusicDatabase.NAME)
            .addMigrations(*DatabaseMigrations.ALL)
            // Sem fallbackToDestructiveMigration: perder playlists/estatísticas é inaceitável.
            .build()

    @Provides fun libraryDao(db: MusicDatabase) = db.libraryDao()
    @Provides fun playbackDao(db: MusicDatabase) = db.playbackDao()
    @Provides fun eqPresetDao(db: MusicDatabase) = db.eqPresetDao()
    @Provides fun userDataDao(db: MusicDatabase) = db.userDataDao()
    @Provides fun lyricsDao(db: MusicDatabase) = db.lyricsDao()
}
