package com.musicplayer.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.common.FtsQuery
import com.musicplayer.core.common.TextNormalizer
import com.musicplayer.core.database.dao.LibrarySnapshot
import com.musicplayer.core.database.entity.TrackEntity
import com.musicplayer.core.database.entity.TrackFtsEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryDaoTest {
    private lateinit var db: MusicDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, MusicDatabase::class.java).build()
    }

    @After fun tearDown() = db.close()

    private fun track(msId: Long, title: String, artist: String, album: String = "Álbum") = TrackEntity(
        mediaStoreId = msId, uri = "content://media/external/audio/media/$msId", volume = "external_primary",
        relativePath = "Music/", fileName = "$msId.mp3", title = title, artist = artist, albumArtist = null,
        album = album, albumKey = TextNormalizer.key(artist, album), artistKey = TextNormalizer.key(artist),
        genre = null, genreKey = "", composer = null, year = null, trackNo = null, discNo = null,
        durationMs = 200_000, mimeType = "audio/mpeg", bitrate = null, sampleRate = null, size = 1,
        dateAdded = 0, dateModified = 0,
    )

    private fun snapshot(tracks: List<TrackEntity>) = LibrarySnapshot(
        tracks = tracks,
        fts = { t ->
            TrackFtsEntity(t.id, TextNormalizer.normalize(t.title), TextNormalizer.normalize(t.artist),
                TextNormalizer.normalize(t.album), TextNormalizer.normalize(t.composer))
        },
        albums = emptyList(), artists = emptyList(), genres = emptyList(), folders = emptyList(),
    )

    @Test fun search_ignoresAccentsAndCase_andMatchesPrefix() = runTest {
        val dao = db.libraryDao()
        dao.replaceLibrary(snapshot(listOf(track(1, "Águas de Março", "Elis Regina"), track(2, "Construção", "Chico Buarque"))))
        assertThat(dao.search(FtsQuery.build("aguas")!!, 50).map { it.mediaStoreId }).containsExactly(1L)
        assertThat(dao.search(FtsQuery.build("CONSTRU")!!, 50).map { it.mediaStoreId }).containsExactly(2L)
        assertThat(dao.search(FtsQuery.build("elis mar")!!, 50).map { it.mediaStoreId }).containsExactly(1L)
        assertThat(dao.search(FtsQuery.build("xyz")!!, 50)).isEmpty()
    }

    @Test fun replaceLibrary_keepsIds_removesMissing_rebuildsFts() = runTest {
        val dao = db.libraryDao()
        dao.replaceLibrary(snapshot(listOf(track(1, "Um", "A"), track(2, "Dois", "B"))))
        val ids = dao.idMappings().associate { it.mediaStoreId to it.id }

        // Segunda varredura: faixa 2 sumiu, faixa 1 mudou de título, faixa 3 é nova.
        dao.replaceLibrary(snapshot(listOf(track(1, "Um (Remaster)", "A").copy(id = ids.getValue(1)), track(3, "Três", "C"))))
        val after = dao.idMappings().associate { it.mediaStoreId to it.id }
        assertThat(after.keys).containsExactly(1L, 3L)
        assertThat(after[1]).isEqualTo(ids[1])
        assertThat(dao.search("dois*", 10)).isEmpty()
        assertThat(dao.search("remaster*", 10).single().mediaStoreId).isEqualTo(1L)
        assertThat(dao.trackCount()).isEqualTo(2)
    }

    @Test fun replaceLibrary_handlesLargeLibrary() = runTest {
        val dao = db.libraryDao()
        val many = (1L..5_000L).map { track(it, "Faixa $it", "Artista ${it % 50}") }
        dao.replaceLibrary(snapshot(many))
        val ids = dao.idMappings().associate { it.mediaStoreId to it.id }
        dao.replaceLibrary(snapshot(many.take(10).map { it.copy(id = ids.getValue(it.mediaStoreId)) }))
        assertThat(dao.trackCount()).isEqualTo(10)
    }

    @Test fun emptyScan_clearsLibrary() = runTest {
        val dao = db.libraryDao()
        dao.replaceLibrary(snapshot(listOf(track(1, "Um", "A"))))
        dao.replaceLibrary(snapshot(emptyList()))
        assertThat(dao.trackCount()).isEqualTo(0)
        assertThat(dao.search("um*", 10)).isEmpty()
    }
}
