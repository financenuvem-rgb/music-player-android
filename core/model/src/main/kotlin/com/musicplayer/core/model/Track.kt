package com.musicplayer.core.model

/**
 * Faixa da biblioteca local. Cópia das informações do MediaStore/tags; o índice é reconstruível.
 * Identidade estável: [mediaStoreId] + caminho ([volume], [relativePath], [fileName]).
 */
data class Track(
    val id: Long,
    val mediaStoreId: Long,
    val uri: String,
    val volume: String,
    val relativePath: String,
    val fileName: String,
    val title: String,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val genre: String?,
    val composer: String?,
    val year: Int?,
    val trackNo: Int?,
    val discNo: Int?,
    val durationMs: Long,
    val mimeType: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
)

/** Dados mínimos para recasar uma faixa após reindexação, reinstalação ou troca de aparelho (seção 28). */
data class TrackIdentity(
    val relativePath: String,
    val fileName: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
)

fun Track.identity() = TrackIdentity(relativePath, fileName, title, artist, durationMs)
