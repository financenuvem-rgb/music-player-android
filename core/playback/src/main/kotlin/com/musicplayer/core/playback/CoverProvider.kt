package com.musicplayer.core.playback

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.io.FileNotFoundException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/** Entrega a capa embutida de uma música como JPEG, com cópia reduzida na pasta de cache. */
class CoverProvider : ContentProvider() {
    private val missing: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/jpeg"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException("sem contexto")
        val (volume, id) = uri.pathSegments.takeIf { mode == "r" && it.size == 2 }
            ?.let { (v, i) -> i.toLongOrNull()?.let { id -> v to id } } ?: throw FileNotFoundException("$uri")
        if (!VOLUME.matches(volume)) throw FileNotFoundException("$uri")
        val key = "$volume-$id"
        val file = File(File(context.cacheDir, "covers").apply { mkdirs() }, "$key.jpg")
        if (!file.exists()) {
            if (key in missing) throw FileNotFoundException("$uri")
            // O acesso à música é o do próprio app, não o de quem pediu a capa.
            val caller = Binder.clearCallingIdentity()
            try {
                write(context, ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), id), file)
            } catch (e: Exception) {
                throw FileNotFoundException("$uri: ${e.message}")
            } finally {
                Binder.restoreCallingIdentity(caller)
            }
            if (!file.exists()) {
                missing += key
                throw FileNotFoundException("$uri")
            }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun write(context: Context, track: Uri, target: File) {
        val retriever = MediaMetadataRetriever()
        val bytes = try {
            retriever.setDataSource(context, track)
            retriever.embeddedPicture
        } finally {
            retriever.release()
        } ?: return
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return
        val scale = SIZE.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale >= 1f) decoded else Bitmap.createScaledBitmap(
            decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true,
        )
        prune(target.parentFile!!)
        // Grava à parte e renomeia: dois pedidos ao mesmo tempo nunca leem um arquivo pela metade.
        val partial = File.createTempFile("capa", ".tmp", target.parentFile)
        try {
            partial.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            partial.renameTo(target)
        } finally {
            partial.delete()
        }
    }

    private fun prune(dir: File) {
        val files = dir.listFiles().orEmpty()
        if (files.size > MAX_FILES) files.sortedBy { it.lastModified() }.take(files.size / 2).forEach { it.delete() }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private const val SIZE = 640
        private const val MAX_FILES = 800
        private val VOLUME = Regex("[A-Za-z0-9_-]+")

        /** Endereço da capa a partir da URI da música no MediaStore (content://media/volume/audio/media/id). */
        fun uriFor(context: Context, trackUri: String?): Uri? {
            val segments = trackUri?.let(Uri::parse)?.takeIf { it.authority == MediaStore.AUTHORITY }?.pathSegments ?: return null
            if (segments.size < 2) return null
            return Uri.Builder().scheme("content").authority("${context.packageName}.covers")
                .appendPath(segments.first()).appendPath(segments.last()).build()
        }
    }
}
