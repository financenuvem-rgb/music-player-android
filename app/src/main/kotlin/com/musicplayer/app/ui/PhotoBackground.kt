package com.musicplayer.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import com.musicplayer.core.common.ApplicationScope
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.designsystem.theme.PhotoScrim
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Foto de fundo escolhida pelo usuário. Uma cópia reduzida fica na pasta privada do app, fora do backup;
 * a original não é alterada nem precisa continuar existindo.
 */
@Singleton
class PhotoBackground @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope scope: CoroutineScope,
) {
    class Photo(val image: ImageBitmap, val lightVeil: Float, val darkVeil: Float)

    private val file = File(context.filesDir, "fundo.jpg")
    private val lock = Mutex()
    private val _photo = MutableStateFlow<Photo?>(null)
    val photo: StateFlow<Photo?> = _photo.asStateFlow()

    init {
        scope.launch { lock.withLock { withContext(Dispatchers.IO) { if (file.exists()) _photo.value = BitmapFactory.decodeFile(file.path)?.let(::photoOf) } } }
    }

    /** Devolve false se a imagem não puder ser lida; a foto anterior continua valendo. */
    suspend fun set(uri: Uri): Boolean = lock.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = decode(uri)
                val temp = File(context.filesDir, "fundo.tmp")
                temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                check(temp.renameTo(file))
                _photo.value = photoOf(bitmap)
            }.onFailure { Log.w(PROBE_LOG_TAG, "photo_failed", it) }.isSuccess
        }
    }

    suspend fun clear() = lock.withLock {
        withContext(Dispatchers.IO) { file.delete() }
        _photo.value = null
    }

    private fun photoOf(bitmap: Bitmap): Photo {
        val tiny = Bitmap.createScaledBitmap(bitmap, TINY, TINY, true)
        val pixels = IntArray(TINY * TINY).also { tiny.getPixels(it, 0, TINY, 0, 0, TINY, TINY) }
        return Photo(bitmap.asImageBitmap(), PhotoScrim.light(pixels), PhotoScrim.dark(pixels))
    }

    private fun decode(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize(sampleFor(info.size.width, info.size.height))
            }
        }
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds.outWidth, bounds.outHeight) }
        val bitmap = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) } ?: error("imagem ilegível")
        val degrees = resolver.openInputStream(uri)!!.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }
        return if (degrees == 0f) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    }

    private fun sampleFor(width: Int, height: Int): Int {
        var sample = 1
        while (max(width, height) / sample > MAX_SIDE) sample *= 2
        return sample
    }

    private companion object {
        const val MAX_SIDE = 2_400
        const val TINY = 32
    }
}

/** Verdadeiro nas telas desenhadas sobre a foto do usuário. */
val LocalPhotoBackground = staticCompositionLocalOf { false }

/** Cor da faixa em destaque: sobre a foto, o azul do tema não garante leitura, então vale a cor do texto. */
@Composable
internal fun highlightColor(): Color = if (LocalPhotoBackground.current) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primary

/** Desenha a foto com o véu do tema atrás de [content] e reforça o texto secundário. Sem foto, só o conteúdo. */
@Composable
internal fun PhotoBackdrop(photo: PhotoBackground.Photo?, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    if (photo != null) {
        val veil = if (scheme.background.luminance() < 0.5f) photo.darkVeil else photo.lightVeil
        Image(photo.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(scheme.background.copy(alpha = veil)))
    }
    // A mesma estrutura com e sem foto: trocar a foto não recria as telas nem perde a rolagem.
    CompositionLocalProvider(LocalPhotoBackground provides (photo != null)) {
        MaterialTheme(
            colorScheme = if (photo != null) scheme.copy(onSurfaceVariant = scheme.onSurface) else scheme,
            typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content,
        )
    }
}
