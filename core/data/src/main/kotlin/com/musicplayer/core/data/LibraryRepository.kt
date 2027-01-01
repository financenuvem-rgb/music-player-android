package com.musicplayer.core.data

import android.util.Log
import com.musicplayer.core.common.FtsQuery
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.common.TextNormalizer
import com.musicplayer.core.database.dao.LibraryDao
import com.musicplayer.core.database.dao.LibrarySnapshot
import com.musicplayer.core.database.entity.ExcludedFolderEntity
import com.musicplayer.core.datastore.PreferencesRepository
import com.musicplayer.core.mediastore.AudioSource
import com.musicplayer.core.mediastore.MusicFilter
import com.musicplayer.core.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.musicplayer.core.model.AlbumSummary
import com.musicplayer.core.model.ArtistSummary
import com.musicplayer.core.model.GroupSummary
import com.musicplayer.core.database.dao.AlbumRow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class IndexResult(
    val total: Int,
    val added: Int,
    val removed: Int,
    val excluded: Int,
    val scanMs: Long,
    val writeMs: Long,
    val skipped: Boolean = false,
)

@Singleton
class LibraryRepository @Inject constructor(
    private val source: AudioSource,
    private val dao: LibraryDao,
    private val preferences: PreferencesRepository,
) {
    private val mutex = Mutex()

    val trackCount: Flow<Int> = dao.observeTrackCount()

    val tracks: Flow<List<Track>> = dao.observeAllTracks().map { list -> list.map { it.asModel() } }

    val albums: Flow<List<AlbumSummary>> = dao.observeAlbumRows().map { it.asSummaries().alphabetical(AlbumSummary::name) }

    fun recentlyAddedAlbums(limit: Int): Flow<List<AlbumSummary>> = dao.observeRecentlyAddedAlbums(limit).map { it.asSummaries() }

    fun recentlyPlayed(limit: Int): Flow<List<Track>> = dao.observeRecentlyPlayed(limit).map { list -> list.map { it.asModel() } }

    fun mostPlayed(limit: Int): Flow<List<Track>> = dao.observeMostPlayed(limit).map { list -> list.map { it.asModel() } }

    val genres: Flow<List<GroupSummary>> = dao.observeGenres().map { list -> list.map { GroupSummary(it.key, it.name, it.trackCount) }.alphabetical(GroupSummary::name) }

    val folders: Flow<List<GroupSummary>> = dao.observeFolders().map { list ->
        list.map { GroupSummary(it.relativePath, it.relativePath.trim('/').substringAfterLast('/').ifEmpty { "/" }, it.trackCount, it.volume) }
            .alphabetical(GroupSummary::name)
    }

    /** O NOCASE do SQLite só conhece ASCII: "Água" iria para o fim da lista. */
    private fun <T> List<T>.alphabetical(name: (T) -> String): List<T> = map { TextNormalizer.key(name(it)) to it }.sortedBy { it.first }.map { it.second }

    private fun List<AlbumRow>.asSummaries() =
        map { r -> AlbumSummary(r.album.key, r.album.name, r.album.artist, r.album.trackCount, r.album.year, r.artUri) }

    val artists: Flow<List<ArtistSummary>> = dao.observeArtistRows().map { rows ->
        rows.map { r -> ArtistSummary(r.artist.key, r.artist.name, r.artist.trackCount, r.artUri) }.alphabetical(ArtistSummary::name)
    }

    suspend fun albumTracks(key: String): List<Track> = dao.tracksByAlbum(key).map { it.asModel() }
        .sortedWith(compareBy<Track>({ it.discNo ?: 0 }, { it.trackNo ?: 0 }).thenBy { TextNormalizer.key(it.title) })

    suspend fun artistTracks(key: String): List<Track> = dao.tracksByArtist(key).map { it.asModel() }

    suspend fun genreTracks(key: String): List<Track> = dao.tracksByGenre(key).map { it.asModel() }.alphabetical(Track::title)

    suspend fun folderTracks(volume: String, relativePath: String): List<Track> = dao.tracksByFolder(volume, relativePath).map { it.asModel() }

    /** Sinal de mudança do MediaStore (ContentObserver) para reindexar com o app aberto. */
    fun mediaChanges(): Flow<Unit> = source.changes()

    /**
     * Indexa a biblioteca. Com [force] = false, pula quando a geração e a versão do MediaStore não
     * mudaram desde a última indexação (Android 11+); nas versões anteriores sempre varre.
     */
    suspend fun index(force: Boolean = false): IndexResult = mutex.withLock {
        val prefs = preferences.current()
        val generation = source.generation()
        // As regras de filtro entram na versão: ao mudarem, o índice é refeito mesmo sem arquivo novo.
        val version = "${source.version()}|regras${MusicFilter.RULES_VERSION}"
        if (!force && generation != null && generation == prefs.lastIndexedGeneration && version == prefs.lastIndexedVersion) {
            return IndexResult(dao.trackCount(), 0, 0, 0, 0, 0, skipped = true)
        }

        val t0 = System.nanoTime()
        val scanned = source.scan(prefs.minTrackDurationMs)
        val t1 = System.nanoTime()
        val existing = dao.idMappings().associate { it.mediaStoreId to it.id }
        val excluded = dao.excludedFolders().map { it.volume to it.relativePath }
        val built = LibraryIndexer.build(scanned, existing, excluded)
        dao.replaceLibrary(
            LibrarySnapshot(
                tracks = built.tracks,
                fts = LibraryIndexer::ftsRow,
                albums = built.albums,
                artists = built.artists,
                genres = built.genres,
                folders = built.folders,
            ),
        )
        val t2 = System.nanoTime()
        preferences.setLastIndexed(generation ?: -1, version)

        val keptIds = built.tracks.mapTo(HashSet()) { it.mediaStoreId }
        val result = IndexResult(
            total = built.tracks.size,
            added = built.tracks.count { it.id == 0L },
            removed = existing.keys.count { it !in keptIds },
            excluded = built.excludedCount,
            scanMs = (t1 - t0) / 1_000_000,
            writeMs = (t2 - t1) / 1_000_000,
        )
        Log.i(PROBE_LOG_TAG, "index total=${result.total} added=${result.added} removed=${result.removed} scanMs=${result.scanMs} writeMs=${result.writeMs}")
        result
    }

    /** Busca sem acentos e por prefixo. Mede do pedido até a lista pronta (seção 36). */
    suspend fun search(query: String, limit: Int = 200): List<Track> {
        val fts = FtsQuery.build(query) ?: return emptyList()
        val t0 = System.nanoTime()
        val result = dao.search(fts, limit).map { it.asModel() }
        Log.d(PROBE_LOG_TAG, "search q_len=${query.length} results=${result.size} us=${(System.nanoTime() - t0) / 1_000}")
        return result
    }

    suspend fun track(id: Long): Track? = dao.track(id)?.asModel()

    /** Busca em lotes (limite de variáveis do SQLite) preservando a ordem pedida. */
    suspend fun tracks(ids: List<Long>): List<Track> {
        val byId = ids.distinct().chunked(500).flatMap { dao.tracks(it) }.associateBy { it.id }
        return ids.mapNotNull { byId[it]?.asModel() }
    }

    suspend fun firstTracks(limit: Int): List<Track> = dao.tracksByTitle(limit).map { it.asModel() }

    suspend fun excludeFolder(volume: String, relativePath: String) {
        dao.addExcludedFolder(ExcludedFolderEntity(volume = volume, relativePath = relativePath, addedAt = System.currentTimeMillis()))
        index(force = true)
    }

    suspend fun includeFolder(volume: String, relativePath: String) {
        dao.removeExcludedFolder(volume, relativePath)
        index(force = true)
    }
}
