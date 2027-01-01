package com.musicplayer.app.ui

import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.model.SongSort
import com.musicplayer.core.model.Track
import org.junit.Test

class SongListTest {
    private fun track(title: String, artist: String? = null, added: Long = 0, duration: Long = 1) = Track(
        id = title.hashCode().toLong(), mediaStoreId = 0, uri = "", volume = "", relativePath = "", fileName = "", title = title,
        artist = artist, albumArtist = null, album = null, genre = null, composer = null, year = null, trackNo = null, discNo = null,
        durationMs = duration, mimeType = null, bitrate = null, sampleRate = null, sizeBytes = 0, dateAddedSec = added, dateModifiedSec = 0,
    )

    @Test fun title_ignoresAccents_andIndexesLetters() {
        val list = SongList.of(listOf("Zebra", "água", "Barco", "99 Luas", "Azul", "..."). map { track(it) }, SongSort.TITLE)
        assertThat(list.tracks.map { it.title }).containsExactly("...", "99 Luas", "água", "Azul", "Barco", "Zebra").inOrder()
        assertThat(list.sections.map { it.letter to it.index }).containsExactly('#' to 0, 'A' to 2, 'B' to 4, 'Z' to 5).inOrder()
    }

    @Test fun artist_putsUnknownLast() {
        val list = SongList.of(listOf(track("a", null), track("b", "Élis"), track("c", "Caio")), SongSort.ARTIST)
        assertThat(list.tracks.map { it.title }).containsExactly("c", "b", "a").inOrder()
        assertThat(list.sections).isEmpty()
    }

    @Test fun recentlyAdded_andDuration() {
        val tracks = listOf(track("a", added = 1, duration = 30), track("b", added = 3, duration = 10), track("c", added = 2, duration = 20))
        assertThat(SongList.of(tracks, SongSort.RECENTLY_ADDED).tracks.map { it.title }).containsExactly("b", "c", "a").inOrder()
        assertThat(SongList.of(tracks, SongSort.DURATION).tracks.map { it.title }).containsExactly("b", "c", "a").inOrder()
    }
}
