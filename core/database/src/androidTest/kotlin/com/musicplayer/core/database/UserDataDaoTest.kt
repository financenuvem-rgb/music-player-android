package com.musicplayer.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.database.dao.LibrarySnapshot
import com.musicplayer.core.database.entity.AlbumEntity
import com.musicplayer.core.database.entity.TrackEntity
import com.musicplayer.core.database.entity.TrackFtsEntity
import com.musicplayer.core.database.entity.TrackRef
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UserDataDaoTest {
    private lateinit var db: MusicDatabase
    private val ref = TrackRef("Music/", "a.mp3", "A", null, 200_000)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, MusicDatabase::class.java).build()
    }

    @After fun tearDown() = db.close()

    private fun track(id: Long, album: String, added: Long) = TrackEntity(
        id = id, mediaStoreId = id, uri = "content://t/$id", volume = "external_primary", relativePath = "Music/$album/",
        fileName = "$id.mp3", title = "Faixa $id", artist = "X", albumArtist = null, album = album, albumKey = album,
        artistKey = "x", genre = "Rock", genreKey = "rock", composer = null, year = null, trackNo = null, discNo = null,
        durationMs = 200_000, mimeType = "audio/mpeg", bitrate = null, sampleRate = null, size = 1, dateAdded = added, dateModified = 0,
    )

    private suspend fun seed() = db.libraryDao().replaceLibrary(
        LibrarySnapshot(
            tracks = listOf(track(1, "a", 10), track(2, "b", 30), track(3, "c", 20), track(4, "a", 5)),
            fts = { TrackFtsEntity(it.id, it.title, "", "", "") },
            albums = listOf("a", "b", "c").map { AlbumEntity(name = it, artist = "X", key = it, coverUri = null, trackCount = 1, year = null) },
            artists = emptyList(), genres = emptyList(), folders = emptyList(),
        ),
    )

    @Test fun favorite_toggles_andSurvivesReindex() = runTest {
        seed()
        val dao = db.userDataDao()
        assertThat(dao.observeIsFavorite(1).first()).isFalse()
        assertThat(dao.toggleFavorite(1, ref, 1)).isTrue()
        assertThat(dao.toggleFavorite(2, ref, 2)).isTrue()
        seed()
        assertThat(dao.observeIsFavorite(1).first()).isTrue()
        assertThat(dao.toggleFavorite(1, ref, 3)).isFalse()
        assertThat(dao.observeIsFavorite(1).first()).isFalse()
        assertThat(dao.observeIsFavorite(2).first()).isTrue()
    }

    @Test fun recentAlbums_followPlaysAndDateAdded() = runTest {
        seed()
        val user = db.userDataDao()
        val lib = db.libraryDao()
        assertThat(lib.observeRecentlyAddedAlbums(10).first().map { it.album.key }).containsExactly("b", "c", "a").inOrder()
        assertThat(lib.observeRecentlyPlayedAlbums(10).first()).isEmpty()
        user.countPlay(3, ref, 100)
        user.countPlay(4, ref, 200)
        user.countPlay(4, ref, 300)
        assertThat(lib.observeRecentlyPlayedAlbums(10).first().map { it.album.key }).containsExactly("a", "c").inOrder()
        assertThat(user.stats(4)!!.playCount).isEqualTo(2)
        assertThat(user.stats(4)!!.lastPlayedAt).isEqualTo(300)
    }

    @Test fun genreAndFolderTracks() = runTest {
        seed()
        val lib = db.libraryDao()
        assertThat(lib.tracksByGenre("rock")).hasSize(4)
        assertThat(lib.tracksByFolder("external_primary", "Music/a/").map { it.id }).containsExactly(1L, 4L)
    }
}
