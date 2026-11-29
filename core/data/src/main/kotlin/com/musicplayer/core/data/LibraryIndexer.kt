package com.musicplayer.core.data

import com.musicplayer.core.common.TextNormalizer
import com.musicplayer.core.database.entity.AlbumEntity
import com.musicplayer.core.database.entity.ArtistEntity
import com.musicplayer.core.database.entity.FolderEntity
import com.musicplayer.core.database.entity.GenreEntity
import com.musicplayer.core.database.entity.TrackEntity
import com.musicplayer.core.database.entity.TrackFtsEntity
import com.musicplayer.core.mediastore.MediaStoreMapper
import com.musicplayer.core.model.Track

/**
 * Lógica pura da indexação: aplica exclusões, preserva ids existentes e deriva álbuns, artistas,
 * gêneros e pastas. Sem I/O, testável na JVM.
 */
object LibraryIndexer {

    data class Result(
        val tracks: List<TrackEntity>,
        val albums: List<AlbumEntity>,
        val artists: List<ArtistEntity>,
        val genres: List<GenreEntity>,
        val folders: List<FolderEntity>,
        val excludedCount: Int,
    )

    fun build(
        scanned: List<Track>,
        existingIds: Map<Long, Long>,
        excludedFolders: Collection<Pair<String, String>>,
    ): Result {
        val visible = scanned.filterNot { MediaStoreMapper.isExcluded(it.volume, it.relativePath, excludedFolders) }
        val tracks = visible.map { it.toEntity(existingIds[it.mediaStoreId] ?: 0L) }

        val albums = tracks.filter { !it.album.isNullOrBlank() }
            .groupBy { it.albumKey }
            .map { (key, group) ->
                val first = group.first()
                AlbumEntity(
                    name = first.album!!, artist = first.albumArtist ?: first.artist, key = key,
                    coverUri = null, trackCount = group.size, year = group.mapNotNull { it.year }.maxOrNull(),
                )
            }
        val artists = tracks.filter { !(it.albumArtist ?: it.artist).isNullOrBlank() }
            .groupBy { it.artistKey }
            .map { (key, group) -> ArtistEntity(name = group.first().let { it.albumArtist ?: it.artist }!!, key = key, coverUri = null, trackCount = group.size) }
        val genres = tracks.filter { !it.genre.isNullOrBlank() }
            .groupBy { it.genreKey }
            .map { (key, group) -> GenreEntity(name = group.first().genre!!, key = key, coverUri = null, trackCount = group.size) }
        val folders = tracks.groupBy { it.volume to it.relativePath }
            .map { (k, group) -> FolderEntity(volume = k.first, relativePath = k.second, trackCount = group.size) }

        return Result(tracks, albums, artists, genres, folders, excludedCount = scanned.size - visible.size)
    }

    fun ftsRow(t: TrackEntity) = TrackFtsEntity(
        rowId = t.id,
        title = TextNormalizer.normalize(t.title),
        artist = TextNormalizer.normalize(listOfNotNull(t.artist, t.albumArtist).distinct().joinToString(" ")),
        album = TextNormalizer.normalize(t.album),
        composer = TextNormalizer.normalize(t.composer),
    )

    private fun Track.toEntity(existingId: Long): TrackEntity {
        // Artista do álbum agrupa coletâneas; o MediaStore agrupa mal (seção 11).
        val groupArtist = albumArtist ?: artist
        return TrackEntity(
            id = existingId,
            mediaStoreId = mediaStoreId, uri = uri, volume = volume, relativePath = relativePath, fileName = fileName,
            title = title, artist = artist, albumArtist = albumArtist, album = album,
            albumKey = TextNormalizer.key(groupArtist, album), artistKey = TextNormalizer.key(groupArtist),
            genre = genre, genreKey = TextNormalizer.key(genre), composer = composer, year = year,
            trackNo = trackNo, discNo = discNo, durationMs = durationMs, mimeType = mimeType, bitrate = bitrate,
            sampleRate = sampleRate, size = sizeBytes, dateAdded = dateAddedSec, dateModified = dateModifiedSec,
        )
    }
}

fun TrackEntity.asModel() = Track(
    id = id, mediaStoreId = mediaStoreId, uri = uri, volume = volume, relativePath = relativePath, fileName = fileName,
    title = title, artist = artist, albumArtist = albumArtist, album = album, genre = genre, composer = composer,
    year = year, trackNo = trackNo, discNo = discNo, durationMs = durationMs, mimeType = mimeType, bitrate = bitrate,
    sampleRate = sampleRate, sizeBytes = size, dateAddedSec = dateAdded, dateModifiedSec = dateModified,
)
