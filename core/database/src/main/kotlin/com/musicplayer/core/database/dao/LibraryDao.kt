package com.musicplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.musicplayer.core.database.entity.AlbumEntity
import com.musicplayer.core.database.entity.ArtistEntity
import com.musicplayer.core.database.entity.ExcludedFolderEntity
import com.musicplayer.core.database.entity.FolderEntity
import com.musicplayer.core.database.entity.GenreEntity
import com.musicplayer.core.database.entity.TrackEntity
import com.musicplayer.core.database.entity.TrackFtsEntity
import kotlinx.coroutines.flow.Flow

data class MediaStoreIdMapping(val id: Long, val mediaStoreId: Long)

data class AlbumRow(
    @androidx.room.Embedded val album: AlbumEntity,
    val artUri: String?,
)

data class ArtistRow(
    @androidx.room.Embedded val artist: ArtistEntity,
    val artUri: String?,
)

/** Snapshot derivado de uma varredura, aplicado de forma atômica. */
data class LibrarySnapshot(
    val tracks: List<TrackEntity>,
    val fts: (TrackEntity) -> TrackFtsEntity,
    val albums: List<AlbumEntity>,
    val artists: List<ArtistEntity>,
    val genres: List<GenreEntity>,
    val folders: List<FolderEntity>,
)

@Dao
abstract class LibraryDao {

    @Query("SELECT id, mediaStoreId FROM track")
    abstract suspend fun idMappings(): List<MediaStoreIdMapping>

    @Query("SELECT COUNT(*) FROM track WHERE isHidden = 0")
    abstract fun observeTrackCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM track WHERE isHidden = 0")
    abstract suspend fun trackCount(): Int

    @Query("SELECT * FROM track WHERE id = :id")
    abstract suspend fun track(id: Long): TrackEntity?

    @Query("SELECT * FROM track WHERE id IN (:ids)")
    abstract suspend fun tracks(ids: List<Long>): List<TrackEntity>

    @Query("SELECT * FROM track WHERE isHidden = 0 ORDER BY title COLLATE NOCASE LIMIT :limit OFFSET :offset")
    abstract suspend fun tracksByTitle(limit: Int, offset: Int = 0): List<TrackEntity>

    /**
     * Busca por prefixo nos campos normalizados. [ftsQuery] vem de
     * [com.musicplayer.core.common.FtsQuery.build].
     */
    @Query(
        """
        SELECT track.* FROM track
        JOIN track_fts ON track.id = track_fts.rowid
        WHERE track_fts MATCH :ftsQuery AND track.isHidden = 0
        ORDER BY track.title COLLATE NOCASE
        LIMIT :limit
        """,
    )
    abstract suspend fun search(ftsQuery: String, limit: Int): List<TrackEntity>

    @Query("SELECT * FROM album ORDER BY name COLLATE NOCASE")
    abstract fun observeAlbums(): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM artist ORDER BY name COLLATE NOCASE")
    abstract fun observeArtists(): Flow<List<ArtistEntity>>

    @Query("SELECT * FROM track WHERE isHidden = 0 ORDER BY title COLLATE NOCASE")
    abstract fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT album.*, (SELECT t.uri FROM track t WHERE t.albumKey = album.`key` AND t.isHidden = 0 LIMIT 1) AS artUri
        FROM album ORDER BY album.name COLLATE NOCASE
        """,
    )
    abstract fun observeAlbumRows(): Flow<List<AlbumRow>>

    @Query(
        """
        SELECT artist.*, (SELECT t.uri FROM track t WHERE t.artistKey = artist.`key` AND t.isHidden = 0 LIMIT 1) AS artUri
        FROM artist ORDER BY artist.name COLLATE NOCASE
        """,
    )
    abstract fun observeArtistRows(): Flow<List<ArtistRow>>

    @Query("SELECT * FROM track WHERE albumKey = :key AND isHidden = 0 ORDER BY discNo, trackNo, title COLLATE NOCASE")
    abstract suspend fun tracksByAlbum(key: String): List<TrackEntity>

    @Query("SELECT * FROM track WHERE artistKey = :key AND isHidden = 0 ORDER BY album COLLATE NOCASE, discNo, trackNo, title COLLATE NOCASE")
    abstract suspend fun tracksByArtist(key: String): List<TrackEntity>

    @Query("SELECT * FROM track WHERE genreKey = :key AND isHidden = 0 ORDER BY title COLLATE NOCASE")
    abstract suspend fun tracksByGenre(key: String): List<TrackEntity>

    @Query("SELECT * FROM track WHERE volume = :volume AND relativePath = :relativePath AND isHidden = 0 ORDER BY fileName COLLATE NOCASE")
    abstract suspend fun tracksByFolder(volume: String, relativePath: String): List<TrackEntity>

    /** Álbuns com as faixas mais novas no aparelho. */
    @Query(
        """
        SELECT album.*, (SELECT t.uri FROM track t WHERE t.albumKey = album.`key` AND t.isHidden = 0 LIMIT 1) AS artUri
        FROM album JOIN (SELECT albumKey AS k, MAX(dateAdded) AS d FROM track WHERE isHidden = 0 GROUP BY albumKey) r ON r.k = album.`key`
        ORDER BY r.d DESC, album.name COLLATE NOCASE LIMIT :limit
        """,
    )
    abstract fun observeRecentlyAddedAlbums(limit: Int): Flow<List<AlbumRow>>

    /** Faixas pela última reprodução contada. */
    @Query(
        """
        SELECT t.* FROM track t JOIN track_stats s ON s.trackId = t.id
        WHERE t.isHidden = 0 AND s.lastPlayedAt IS NOT NULL ORDER BY s.lastPlayedAt DESC LIMIT :limit
        """,
    )
    abstract fun observeRecentlyPlayed(limit: Int): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT t.* FROM track t JOIN track_stats s ON s.trackId = t.id
        WHERE t.isHidden = 0 AND s.playCount > 0 ORDER BY s.playCount DESC, s.lastPlayedAt DESC LIMIT :limit
        """,
    )
    abstract fun observeMostPlayed(limit: Int): Flow<List<TrackEntity>>

    @Query("SELECT * FROM genre ORDER BY name COLLATE NOCASE")
    abstract fun observeGenres(): Flow<List<GenreEntity>>

    @Query("SELECT * FROM folder ORDER BY relativePath COLLATE NOCASE")
    abstract fun observeFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM excluded_folder")
    abstract suspend fun excludedFolders(): List<ExcludedFolderEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addExcludedFolder(folder: ExcludedFolderEntity)

    @Query("DELETE FROM excluded_folder WHERE volume = :volume AND relativePath = :relativePath")
    abstract suspend fun removeExcludedFolder(volume: String, relativePath: String)

    @Upsert protected abstract suspend fun upsertTracks(tracks: List<TrackEntity>): List<Long>
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun insertFts(rows: List<TrackFtsEntity>)
    @Insert protected abstract suspend fun insertAlbums(rows: List<AlbumEntity>)
    @Insert protected abstract suspend fun insertArtists(rows: List<ArtistEntity>)
    @Insert protected abstract suspend fun insertGenres(rows: List<GenreEntity>)
    @Insert protected abstract suspend fun insertFolders(rows: List<FolderEntity>)

    @Query("DELETE FROM track") protected abstract suspend fun deleteAllTracks()
    @Query("DELETE FROM track_fts") protected abstract suspend fun clearFts()
    @Query("DELETE FROM album") protected abstract suspend fun clearAlbums()
    @Query("DELETE FROM artist") protected abstract suspend fun clearArtists()
    @Query("DELETE FROM genre") protected abstract suspend fun clearGenres()
    @Query("DELETE FROM folder") protected abstract suspend fun clearFolders()

    /**
     * Substitui o índice inteiro numa transação: faixas existentes mantêm o id (casadas por mediaStoreId
     * antes da chamada), faixas ausentes são removidas e as tabelas derivadas e o FTS são reconstruídos.
     */
    @Transaction
    open suspend fun replaceLibrary(snapshot: LibrarySnapshot) {
        val ids = if (snapshot.tracks.isEmpty()) emptyList() else upsertTracks(snapshot.tracks)
        val stored = snapshot.tracks.mapIndexed { i, t -> if (t.id != 0L) t else t.copy(id = ids[i]) }
        if (stored.isEmpty()) {
            deleteAllTracks()
        } else {
            // SQLite limita variáveis por instrução: apaga em lotes o que não está no conjunto mantido.
            deleteMissing(stored.map { it.id })
        }
        clearFts()
        stored.chunked(FTS_BATCH).forEach { batch -> insertFts(batch.map(snapshot.fts)) }
        clearAlbums(); insertAlbums(snapshot.albums)
        clearArtists(); insertArtists(snapshot.artists)
        clearGenres(); insertGenres(snapshot.genres)
        clearFolders(); insertFolders(snapshot.folders)
    }

    @Query("SELECT id FROM track")
    protected abstract suspend fun allTrackIds(): List<Long>

    @Query("DELETE FROM track WHERE id IN (:ids)")
    protected abstract suspend fun deleteTracks(ids: List<Long>)

    private suspend fun deleteMissing(keep: List<Long>) {
        val keepSet = keep.toHashSet()
        allTrackIds().filterNot { it in keepSet }.chunked(DELETE_BATCH).forEach { deleteTracks(it) }
    }

    private companion object {
        const val FTS_BATCH = 500
        const val DELETE_BATCH = 500
    }
}
