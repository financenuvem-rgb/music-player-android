package com.musicplayer.core.mediastore

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MediaStoreMapperTest {
    private fun row(
        relativePath: String? = "Music/MPB/",
        dataPath: String? = null,
        volume: String? = "external_primary",
        title: String? = "Águas de Março",
        artist: String? = "<unknown>",
        track: Int? = null,
        disc: String? = null,
        duration: Long? = 210_000,
    ) = MediaStoreRow(
        id = 7, volume = volume, relativePath = relativePath, dataPath = dataPath, displayName = "aguas.flac",
        title = title, artist = artist, albumArtist = null, album = " Elis & Tom ", genre = null, composer = "",
        year = 1974, track = track, discNumber = disc, durationMs = duration, mimeType = "audio/flac", bitrate = 0,
        size = 10, dateAdded = 1, dateModified = 2,
    )

    @Test fun mapsBasicFields_andCleansUnknown() {
        val t = MediaStoreMapper.toTrack(row(), "content://media/external/audio/media")!!
        assertThat(t.uri).isEqualTo("content://media/external/audio/media/7")
        assertThat(t.relativePath).isEqualTo("Music/MPB/")
        assertThat(t.artist).isNull()
        assertThat(t.album).isEqualTo("Elis & Tom")
        assertThat(t.composer).isNull()
        assertThat(t.bitrate).isNull()
    }

    @Test fun missingDuration_isSkipped() {
        assertThat(MediaStoreMapper.toTrack(row(duration = null), "x")).isNull()
    }

    @Test fun missingTitle_usesFileName() {
        assertThat(MediaStoreMapper.toTrack(row(title = "  "), "x")!!.title).isEqualTo("aguas")
    }

    @Test fun legacyDataPath_primaryStorage() {
        val (v, p) = MediaStoreMapper.location(row(relativePath = null, volume = null, dataPath = "/storage/emulated/0/Music/Rock/a.mp3"))
        assertThat(v).isEqualTo("external_primary")
        assertThat(p).isEqualTo("Music/Rock/")
    }

    @Test fun legacyDataPath_sdCard() {
        val (v, p) = MediaStoreMapper.location(row(relativePath = null, volume = null, dataPath = "/storage/1A2B-3C4D/Musicas/a.mp3"))
        assertThat(v).isEqualTo("1a2b-3c4d")
        assertThat(p).isEqualTo("Musicas/")
    }

    @Test fun legacyDataPath_rootFile() {
        assertThat(MediaStoreMapper.location(row(relativePath = null, dataPath = "/storage/emulated/0/a.mp3")).second).isEmpty()
    }

    @Test fun trackNumber_encodedDisc() {
        assertThat(MediaStoreMapper.splitTrackNumber(2005, null)).isEqualTo(2 to 5)
        assertThat(MediaStoreMapper.splitTrackNumber(7, "1/2")).isEqualTo(1 to 7)
        assertThat(MediaStoreMapper.splitTrackNumber(null, null)).isEqualTo(null to null)
        assertThat(MediaStoreMapper.splitTrackNumber(1000, null)).isEqualTo(1 to null)
    }

    @Test fun exclusion_coversSubfolders() {
        val excluded = listOf("external_primary" to "WhatsApp/Media/")
        assertThat(MediaStoreMapper.isExcluded("external_primary", "WhatsApp/Media/WhatsApp Audio/", excluded)).isTrue()
        assertThat(MediaStoreMapper.isExcluded("external_primary", "Music/", excluded)).isFalse()
        assertThat(MediaStoreMapper.isExcluded("sdcard", "WhatsApp/Media/", excluded)).isFalse()
    }
}
