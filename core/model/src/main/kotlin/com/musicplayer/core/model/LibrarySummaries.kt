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

enum class RepeatMode { OFF, ALL, ONE }
