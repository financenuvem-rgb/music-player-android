package com.musicplayer.core.datastore

import com.musicplayer.core.model.EqEngineType
import com.musicplayer.core.model.PlayerLayout
import com.musicplayer.core.model.ShakeAction
import com.musicplayer.core.model.SongSort
import com.musicplayer.core.model.ThemeMode
import kotlinx.serialization.Serializable

/**
 * Preferências tipadas (DataStore). Cada alteração de formato incrementa [CURRENT_SCHEMA]
 * e acrescenta um passo em [PreferencesMigrations]. Campos novos precisam de valor padrão.
 */
@Serializable
data class UserPreferences(
    val schemaVersion: Int = CURRENT_SCHEMA,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Duração mínima para entrar na biblioteca (evita áudios de mensagens e toques). Seção 11. */
    val minTrackDurationMs: Long = 30_000,
    /** EQ desligado por padrão (seção 14). */
    val eqEngine: EqEngineType = EqEngineType.OFF,
    val eqPresetId: Long = -1,
    /** Última geração do MediaStore indexada (Android 11+), para verificação incremental. */
    val lastIndexedGeneration: Long = -1,
    val lastIndexedVersion: String? = null,
    val playerLayout: PlayerLayout = PlayerLayout.CLASSIC,
    val songSort: SongSort = SongSort.TITLE,
    val albumsAsGrid: Boolean = true,
    /** Desligado por padrão: no carro ou correndo, um tranco poderia trocar a música sem querer. */
    val shakeAction: ShakeAction = ShakeAction.OFF,
    /** Única função que usa a internet: envia título, artista e duração da música com a letra aberta. */
    val onlineLyrics: Boolean = true,
) {
    companion object {
        const val CURRENT_SCHEMA = 4
    }
}
