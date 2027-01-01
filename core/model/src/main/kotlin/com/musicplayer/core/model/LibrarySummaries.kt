package com.musicplayer.core.model

/** Álbum para listas: [artUri] é a URI de uma faixa do álbum, usada para extrair a capa embutida. */
data class AlbumSummary(
    val key: String,
    val name: String,
    val artist: String?,
    val trackCount: Int,
    val year: Int?,
    val artUri: String?,
)

data class ArtistSummary(
    val key: String,
    val name: String,
    val trackCount: Int,
    val artUri: String?,
)

/** Gênero ou pasta: um nome e uma contagem. Em pastas, [key] é o caminho relativo e [volume] o armazenamento. */
data class GroupSummary(
    val key: String,
    val name: String,
    val trackCount: Int,
    val volume: String? = null,
)

/** Lista de reprodução. Favoritos é a lista do sistema ligada ao coração: não se renomeia nem se apaga. */
data class PlaylistSummary(val id: Long, val name: String, val isFavorites: Boolean, val trackCount: Int, val durationMs: Long, val artUris: List<String>)

/** Faixa dentro de uma lista; [entryId] identifica a posição, não a música. */
data class PlaylistTrack(val entryId: Long, val track: Track)

enum class RepeatMode { OFF, ALL, ONE }
