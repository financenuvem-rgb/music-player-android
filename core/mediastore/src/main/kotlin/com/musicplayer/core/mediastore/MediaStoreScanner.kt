package com.musicplayer.core.mediastore

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.musicplayer.core.common.IoDispatcher
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/** Fonte de faixas do aparelho; interface para permitir fakes nos testes. */
interface AudioSource {
    /** Lê as faixas de música com duração mínima. Requer [AudioPermission]. */
    suspend fun scan(minDurationMs: Long): List<Track>

    /** Geração do MediaStore (Android 11+) ou null quando indisponível. */
    fun generation(): Long?

    /** Versão do MediaStore: muda quando o índice do sistema é recriado. */
    fun version(): String?

    /** Emite quando o conteúdo de áudio muda (ContentObserver; só com o app em uso). */
    fun changes(): Flow<Unit>
}

@Singleton
class MediaStoreScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : AudioSource {

    private val resolver: ContentResolver get() = context.contentResolver
    private val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

    override suspend fun scan(minDurationMs: Long): List<Track> = withContext(io) {
        val started = System.nanoTime()
        val projection = buildList {
            addAll(BASE_COLUMNS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH); add(MediaStore.Audio.Media.VOLUME_NAME)
            } else {
                @Suppress("DEPRECATION") add(MediaStore.Audio.Media.DATA)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.ALBUM_ARTIST); add(MediaStore.Audio.Media.GENRE)
                add(MediaStore.Audio.Media.BITRATE); add(MediaStore.Audio.Media.DISC_NUMBER)
            }
        }.toTypedArray()
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val args = arrayOf(minDurationMs.toString())
        val base = collection.toString()
        val tracks = ArrayList<Track>()
        resolver.query(collection, projection, selection, args, null)?.use { c ->
            val idx = Columns(c)
            while (c.moveToNext()) {
                MediaStoreMapper.toTrack(idx.row(c), base)?.let(tracks::add)
            }
        }
        Log.i(PROBE_LOG_TAG, "mediastore_scan count=${tracks.size} ms=${(System.nanoTime() - started) / 1_000_000}")
        tracks
    }

    override fun generation(): Long? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) MediaStore.getGeneration(context, MediaStore.VOLUME_EXTERNAL) else null

    override fun version(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) MediaStore.getVersion(context, MediaStore.VOLUME_EXTERNAL)
        else MediaStore.getVersion(context)

    override fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(collection, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    private class Columns(c: Cursor) {
        private val id = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        private val title = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
        private val artist = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
        private val album = c.getColumnIndex(MediaStore.Audio.Media.ALBUM)
        private val composer = c.getColumnIndex(MediaStore.Audio.Media.COMPOSER)
        private val year = c.getColumnIndex(MediaStore.Audio.Media.YEAR)
        private val track = c.getColumnIndex(MediaStore.Audio.Media.TRACK)
        private val duration = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
        private val mime = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
        private val size = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
        private val added = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
        private val modified = c.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
        private val displayName = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
        private val relativePath = c.getColumnIndex("relative_path")
        private val volume = c.getColumnIndex("volume_name")
        private val data = c.getColumnIndex("_data")
        private val albumArtist = c.getColumnIndex("album_artist")
        private val genre = c.getColumnIndex("genre")
        private val bitrate = c.getColumnIndex("bitrate")
        private val disc = c.getColumnIndex("disc_number")

        private fun Cursor.str(i: Int) = if (i < 0 || isNull(i)) null else getString(i)
        private fun Cursor.int(i: Int) = if (i < 0 || isNull(i)) null else getInt(i)
        private fun Cursor.long(i: Int) = if (i < 0 || isNull(i)) null else getLong(i)

        fun row(c: Cursor) = MediaStoreRow(
            id = c.getLong(id),
            volume = c.str(volume),
            relativePath = c.str(relativePath),
            dataPath = c.str(data),
            displayName = c.str(displayName),
            title = c.str(title),
            artist = c.str(artist),
            albumArtist = c.str(albumArtist),
            album = c.str(album),
            genre = c.str(genre),
            composer = c.str(composer),
            year = c.int(year),
            track = c.int(track),
            discNumber = c.str(disc),
            durationMs = c.long(duration),
            mimeType = c.str(mime),
            bitrate = c.int(bitrate),
            size = c.long(size),
            dateAdded = c.long(added),
            dateModified = c.long(modified),
        )
    }

    private companion object {
        val BASE_COLUMNS = listOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.COMPOSER, MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
    }
}
