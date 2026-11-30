package com.musicplayer.core.data

import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.testing.TestTracks
import org.junit.Test

class LibraryIndexerTest {
    @Test fun keepsExistingIds_newOnesGetZero() {
        val scanned = listOf(TestTracks.track(1, "A"), TestTracks.track(2, "B"))
        val r = LibraryIndexer.build(scanned, existingIds = mapOf(1L to 99L), excludedFolders = emptyList())
        assertThat(r.tracks.associate { it.mediaStoreId to it.id }).containsExactly(1L, 99L, 2L, 0L)
    }

    @Test fun excludedFolders_areRemovedFromEveryList() {
        val scanned = listOf(
            TestTracks.track(1, "Música", relativePath = "Music/"),
            TestTracks.track(2, "Áudio do WhatsApp", relativePath = "WhatsApp/Media/WhatsApp Audio/", album = "WA"),
        )
        val r = LibraryIndexer.build(scanned, emptyMap(), listOf("external_primary" to "WhatsApp/"))
        assertThat(r.tracks.map { it.mediaStoreId }).containsExactly(1L)
        assertThat(r.albums.map { it.name }).doesNotContain("WA")
        assertThat(r.folders.map { it.relativePath }).containsExactly("Music/")
        assertThat(r.excludedCount).isEqualTo(1)
    }

    @Test fun albumsGroupByAlbumArtist_compilations() {
        val scanned = listOf(
            TestTracks.track(1, "X", artist = "Artista 1", albumArtist = "Vários", album = "Coletânea"),
            TestTracks.track(2, "Y", artist = "Artista 2", albumArtist = "Vários", album = "Coletânea"),
            TestTracks.track(3, "Z", artist = "Artista 3", album = "Solo"),
        )
        val r = LibraryIndexer.build(scanned, emptyMap(), emptyList())
        assertThat(r.albums.map { it.name to it.trackCount }).containsExactly("Coletânea" to 2, "Solo" to 1)
        assertThat(r.artists.map { it.name }).containsExactly("Vários", "Artista 3")
    }

    @Test fun groupingIgnoresAccentsAndCase() {
        val scanned = listOf(
            TestTracks.track(1, "a", artist = "Tom Jobim", album = "Elis & Tom"),
            TestTracks.track(2, "b", artist = "TOM JOBIM", album = "elis & tom"),
        )
        assertThat(LibraryIndexer.build(scanned, emptyMap(), emptyList()).albums).hasSize(1)
    }

    @Test fun ftsRow_isNormalized() {
        val entity = LibraryIndexer.build(listOf(TestTracks.track(1, "Canção", artist = "João")), emptyMap(), emptyList()).tracks.single()
        val fts = LibraryIndexer.ftsRow(entity.copy(id = 5))
        assertThat(fts.rowId).isEqualTo(5)
        assertThat(fts.title).isEqualTo("cancao")
        assertThat(fts.artist).isEqualTo("joao")
    }

    @Test fun largeLibrary_20kTracks_buildsQuickly() {
        val scanned = (1L..20_000L).map { TestTracks.track(it, "Faixa $it", artist = "Artista ${it % 300}", album = "Álbum ${it % 1500}") }
        val t0 = System.nanoTime()
        val r = LibraryIndexer.build(scanned, emptyMap(), emptyList())
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("LibraryIndexer 20k: ${ms}ms (JVM do CI, não é medição de aparelho)")
        assertThat(r.tracks).hasSize(20_000)
        assertThat(r.albums).hasSize(1500)
    }
}
