package com.musicplayer.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.musicplayer.core.model.EqEngineType
import com.musicplayer.core.model.PlayerLayout
import com.musicplayer.core.model.ShakeAction
import com.musicplayer.core.model.SongSort
import com.musicplayer.core.model.ThemeMode
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

@Singleton
class PreferencesRepository @Inject constructor(
    private val store: DataStore<UserPreferences>,
) {
    val preferences: Flow<UserPreferences> = store.data

    suspend fun current(): UserPreferences = store.data.first()

    suspend fun setThemeMode(mode: ThemeMode) = store.updateData { it.copy(themeMode = mode) }

    suspend fun setPlayerLayout(layout: PlayerLayout) = store.updateData { it.copy(playerLayout = layout) }

    suspend fun setSongSort(sort: SongSort) = store.updateData { it.copy(songSort = sort) }

    suspend fun setAlbumsAsGrid(grid: Boolean) = store.updateData { it.copy(albumsAsGrid = grid) }

    suspend fun setShakeAction(action: ShakeAction) = store.updateData { it.copy(shakeAction = action) }

    suspend fun setOnlineLyrics(on: Boolean) = store.updateData { it.copy(onlineLyrics = on) }

    suspend fun setEqEngine(engine: EqEngineType) = store.updateData { it.copy(eqEngine = engine) }

    suspend fun setEqPreset(id: Long) = store.updateData { it.copy(eqPresetId = id) }

    suspend fun setLastIndexed(generation: Long, version: String?) =
        store.updateData { it.copy(lastIndexedGeneration = generation, lastIndexedVersion = version) }
}

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {
    const val FILE_NAME = "user_preferences.json"

    @Provides
    @Singleton
    fun userPreferencesStore(@ApplicationContext context: Context): DataStore<UserPreferences> =
        // Um único DataStore por arquivo no processo (o DataStore proíbe dois ativos no mesmo arquivo;
        // nos testes Hilt cada teste cria um novo componente).
        instance ?: synchronized(this) {
            instance ?: DataStoreFactory.create(
                serializer = UserPreferencesSerializer(),
                corruptionHandler = ReplaceFileCorruptionHandler { UserPreferences() },
                produceFile = { context.dataStoreFile(FILE_NAME) },
            ).also { instance = it }
        }

    @Volatile private var instance: DataStore<UserPreferences>? = null
}
