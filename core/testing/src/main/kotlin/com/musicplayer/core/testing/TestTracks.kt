package com.musicplayer.core.testing

import com.musicplayer.core.model.Track

/** Fábrica de faixas para testes. */
object TestTracks {
    fun track(
        mediaStoreId: Long,
        title: String,
        artist: String? = "Artista",
        albumArtist: String? = null,
        album: String? = "Álbum",
        relativePath: String = "Music/",
        durationMs: Long = 180_000,
    ) = Track(
        id = 0, mediaStoreId = mediaStoreId, uri = "content://media/external/audio/media/$mediaStoreId",
        volume = "external_primary", relativePath = relativePath, fileName = "$mediaStoreId.mp3", title = title,
        artist = artist, albumArtist = albumArtist, album = album, genre = null, composer = null, year = null,
        trackNo = null, discNo = null, durationMs = durationMs, mimeType = "audio/mpeg", bitrate = null,
        sampleRate = null, sizeBytes = 1, dateAddedSec = 0, dateModifiedSec = 0,
    )
}
