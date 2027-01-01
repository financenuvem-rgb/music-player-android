package com.musicplayer.core.mediastore

import com.musicplayer.core.model.Track

/** Linha crua do MediaStore, independente de Cursor para permitir testes na JVM. */
data class MediaStoreRow(
    val id: Long,
    val volume: String?,
    val relativePath: String?,
    /** Caminho absoluto (coluna DATA), usado só no Android 8–9 para derivar o caminho relativo. */
    val dataPath: String?,
    val displayName: String?,
    val title: String?,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val genre: String?,
    val composer: String?,
    val year: Int?,
    val track: Int?,
    val discNumber: String?,
    val durationMs: Long?,
    val mimeType: String?,
    val bitrate: Int?,
    val size: Long?,
    val dateAdded: Long?,
    val dateModified: Long?,
)

object MediaStoreMapper {
    const val EXTERNAL_PRIMARY = "external_primary"
    private const val UNKNOWN = "<unknown>"
    private val STORAGE_ROOT = Regex("^/storage/(emulated/\\d+|[^/]+)/")

    /** Converte a linha em [Track]; devolve null quando a faixa não deve entrar no índice. */
    fun toTrack(row: MediaStoreRow, contentUri: String): Track? {
        val duration = row.durationMs ?: return null
        val (volume, relative) = location(row)
        val fileName = row.displayName ?: row.dataPath?.substringAfterLast('/') ?: return null
        if (!MusicFilter.isMusic(relative, fileName)) return null
        val (disc, trackNo) = splitTrackNumber(row.track, row.discNumber)
        return Track(
            id = 0,
            mediaStoreId = row.id,
            uri = "$contentUri/${row.id}",
            volume = volume,
            relativePath = relative,
            fileName = fileName,
            title = row.title.clean() ?: fileName.substringBeforeLast('.'),
            artist = row.artist.clean(),
            albumArtist = row.albumArtist.clean(),
            album = row.album.clean(),
            genre = row.genre.clean(),
            composer = row.composer.clean(),
            year = row.year?.takeIf { it in 1..9999 },
            trackNo = trackNo,
            discNo = disc,
            durationMs = duration,
            mimeType = row.mimeType,
            bitrate = row.bitrate?.takeIf { it > 0 },
            sampleRate = null,
            sizeBytes = row.size ?: 0,
            dateAddedSec = row.dateAdded ?: 0,
            dateModifiedSec = row.dateModified ?: 0,
        )
    }

    /** Volume e caminho relativo terminado em "/" (ex.: "Music/Rock/"). */
    fun location(row: MediaStoreRow): Pair<String, String> {
        if (row.relativePath != null) return (row.volume ?: EXTERNAL_PRIMARY) to normalizeDir(row.relativePath)
        val path = row.dataPath ?: return (row.volume ?: EXTERNAL_PRIMARY) to ""
        val match = STORAGE_ROOT.find(path)
        val volume = when {
            match == null -> EXTERNAL_PRIMARY
            match.groupValues[1].startsWith("emulated/") -> EXTERNAL_PRIMARY
            else -> match.groupValues[1].lowercase()
        }
        val afterRoot = if (match != null) path.substring(match.range.last + 1) else path.trimStart('/')
        val dir = afterRoot.substringBeforeLast('/', missingDelimiterValue = "")
        return volume to normalizeDir(dir)
    }

    private fun normalizeDir(dir: String): String {
        val trimmed = dir.trim('/')
        return if (trimmed.isEmpty()) "" else "$trimmed/"
    }

    /**
     * A coluna TRACK pode vir como disco*1000+faixa (comportamento do MediaStore); DISC_NUMBER (API 30+)
     * pode vir como "1/2".
     */
    fun splitTrackNumber(track: Int?, discNumber: String?): Pair<Int?, Int?> {
        val discFromColumn = discNumber?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }
        if (track == null || track <= 0) return discFromColumn to null
        return if (track >= 1000) (discFromColumn ?: (track / 1000)) to (track % 1000).takeIf { it > 0 }
        else discFromColumn to track
    }

    /** Uma faixa está excluída se estiver na pasta excluída ou em subpasta dela. */
    fun isExcluded(volume: String, relativePath: String, excluded: Collection<Pair<String, String>>): Boolean =
        excluded.any { (v, p) -> v == volume && relativePath.startsWith(normalizeDir(p), ignoreCase = true) && p.isNotBlank() }

    private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() && it != UNKNOWN }
}
