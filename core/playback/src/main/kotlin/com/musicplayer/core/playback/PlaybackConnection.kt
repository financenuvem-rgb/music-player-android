package com.musicplayer.core.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.musicplayer.core.model.Track
import com.musicplayer.core.playback.PlaybackService.Companion.toMediaItem
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await

data class NowPlaying(
    val connected: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
)

/**
 * Cliente da sessão para a interface do celular. Regra da seção 25: a interface controla a reprodução
 * somente pelo MediaController, como notificação, Bluetooth e Android Auto.
 */
@Singleton
class PlaybackConnection @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var controller: MediaController? = null
    private val _state = MutableStateFlow(NowPlaying())
    val state: StateFlow<NowPlaying> = _state.asStateFlow()

    suspend fun connect(): MediaController {
        controller?.let { return it }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val c = MediaController.Builder(context, token).buildAsync().await()
        c.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = publish(player)
        })
        controller = c
        publish(c)
        return c
    }

    fun play(tracks: List<Track>, startIndex: Int = 0) {
        val c = controller ?: return
        c.setMediaItems(tracks.map { MediaItem.Builder().setMediaId(it.toMediaItem().mediaId).build() }, startIndex, 0)
        c.prepare()
        c.play()
    }

    fun togglePlayPause() = controller?.run { if (isPlaying) pause() else play() }
    fun next() = controller?.seekToNextMediaItem()
    fun previous() = controller?.seekToPreviousMediaItem()
    fun refresh() = controller?.let(::publish)

    fun release() {
        controller?.release()
        controller = null
        _state.value = NowPlaying()
    }

    private fun publish(p: Player) {
        _state.value = NowPlaying(
            connected = true,
            isPlaying = p.isPlaying,
            title = p.mediaMetadata.title?.toString(),
            artist = p.mediaMetadata.artist?.toString(),
            positionMs = p.currentPosition,
            durationMs = p.duration.coerceAtLeast(0),
        )
    }
}
