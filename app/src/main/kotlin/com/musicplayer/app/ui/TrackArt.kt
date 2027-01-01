package com.musicplayer.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.CoverTones
import com.musicplayer.core.model.PlaylistSummary
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Capa com a cor extraída e uma miniatura que, esticada, serve de fundo desfocado em qualquer versão do Android. */
class Cover(val image: ImageBitmap, val tones: CoverTones, val blurred: ImageBitmap)

/** Capas embutidas nas faixas, em poucos tamanhos fixos para aproveitar a memória. */
private object CoverLoader {
    private val SIZES = intArrayOf(192, 512, 1080)
    private const val TINY = 24

    private val cache = object : LruCache<String, Cover>((Runtime.getRuntime().maxMemory() / 8).coerceAtMost(96L shl 20).toInt()) {
        override fun sizeOf(key: String, value: Cover) = value.image.width * value.image.height * 4
    }
    private val missing: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val permits = Semaphore(4)

    fun bucket(px: Int) = SIZES.firstOrNull { it >= px } ?: SIZES.last()
    fun cached(uri: String, size: Int): Cover? = cache.get("$uri@$size")

    suspend fun load(context: Context, uri: String, size: Int): Cover? {
        cached(uri, size)?.let { return it }
        if (uri in missing) return null
        return withContext(Dispatchers.IO) {
            permits.withPermit {
                val bitmap = runCatching { read(context, Uri.parse(uri), size) }.getOrNull()
                if (bitmap == null) {
                    missing += uri
                    null
                } else {
                    val tiny = Bitmap.createScaledBitmap(bitmap, TINY, TINY, true)
                    val pixels = IntArray(TINY * TINY).also { tiny.getPixels(it, 0, TINY, 0, 0, TINY, TINY) }
                    Cover(bitmap.asImageBitmap(), CoverTones.from(pixels), Bitmap.createScaledBitmap(tiny, 8, 8, true).asImageBitmap())
                        .also { cache.put("$uri@$size", it) }
                }
            }
        }
    }

    private fun read(context: Context, uri: Uri, size: Int): Bitmap? {
        // Só a capa gravada dentro do arquivo. O loadThumbnail do Android pega qualquer foto da mesma
        // pasta quando a música não tem capa, e assim imagens do WhatsApp apareciam como capa.
        val retriever = MediaMetadataRetriever()
        val bytes = try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture
        } finally {
            retriever.release()
        } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

/** Capa de [uri] para um espaço de [size]; nula enquanto carrega ou quando a faixa não tem capa. */
@Composable
fun rememberCover(uri: String?, size: Dp): State<Cover?> {
    val context = LocalContext.current.applicationContext
    val px = CoverLoader.bucket(with(LocalDensity.current) { size.roundToPx() })
    return produceState(initialValue = uri?.let { CoverLoader.cached(it, px) }, uri, px) {
        value = uri?.let { CoverLoader.load(context, it, px) }
    }
}

/** Capa quadrada de lista. Decorativa: o título ao lado já identifica a faixa. */
@Composable
fun TrackArt(uri: String?, size: Dp, modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.small) {
    CoverBox(uri, size, modifier.size(size), shape)
}

/** Capa de uma lista: coração nos Favoritos, quatro capas quando há álbuns suficientes, senão a primeira. */
@Composable
fun PlaylistCover(p: PlaylistSummary, size: Dp) {
    when {
        p.isFavorites -> Box(Modifier.size(size).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Icon(painterResource(ArcticIcons.FavoriteFilled), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(size * 0.42f))
        }
        p.artUris.size < 4 -> TrackArt(p.artUris.firstOrNull(), size)
        else -> Column(Modifier.size(size).clip(MaterialTheme.shapes.small)) {
            p.artUris.take(4).chunked(2).forEach { row -> Row { row.forEach { TrackArt(it, size / 2, shape = RectangleShape) } } }
        }
    }
}

/** Capa que ocupa o espaço dado por [modifier]; [loadSize] define a resolução carregada. */
@Composable
fun CoverBox(
    uri: String?, loadSize: Dp, modifier: Modifier, shape: Shape,
    container: Color = MaterialTheme.colorScheme.surfaceVariant, iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val cover by rememberCover(uri, loadSize)
    Box(modifier.clip(shape).background(container), contentAlignment = Alignment.Center) {
        val image = cover?.image
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                painterResource(ArcticIcons.MusicNote), contentDescription = null,
                tint = iconTint, modifier = Modifier.size((loadSize / 2).coerceAtMost(96.dp)),
            )
        }
    }
}
