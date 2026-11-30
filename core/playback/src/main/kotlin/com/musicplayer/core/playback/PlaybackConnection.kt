package com.musicplayer.core.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.musicplayer.core.model.RepeatMode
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
    val trackId: Long? = null,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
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

    /** Toca [tracks] a partir de [startIndex]. Listas muito grandes viram uma janela de até [MAX_QUEUE] faixas. */
    fun play(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) {
        val c = controller ?: return
        val from = (startIndex - MAX_QUEUE / 2).coerceIn(0, (tracks.size - MAX_QUEUE).coerceAtLeast(0))
        val window = tracks.subList(from, minOf(tracks.size, from + MAX_QUEUE))
        val index = if (shuffle) (window.indices).random() else startIndex - from
        c.setMediaItems(window.map { MediaItem.Builder().setMediaId(it.toMediaItem().mediaId).build() }, index, 0)
        c.shuffleModeEnabled = shuffle || c.shuffleModeEnabled
        c.prepare()
        c.play()
    }

    fun seekTo(positionMs: Long) = controller?.seekTo(positionMs)

    fun toggleShuffle() = controller?.run { shuffleModeEnabled = !shuffleModeEnabled }

    fun cycleRepeat() = controller?.run {
        repeatMode = when (repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun togglePlayPause() = controller?.run { if (isPlaying) pause() else play() }
    fun next() = controller?.seekToNextMediaItem()
    fun previous() = controller?.seekToPrevious()
    fun refresh() = controller?.let(::publish)

    private companion object {
        const val MAX_QUEUE = 1_000
    }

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
            trackId = p.currentMediaItem?.mediaId?.removePrefix(PlaybackService.TRACK_PREFIX)?.toLongOrNull(),
            shuffle = p.shuffleModeEnabled,
            repeatMode = when (p.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            },
            hasNext = p.hasNextMediaItem(),
            hasPrevious = p.hasPreviousMediaItem() || p.currentPosition > 3_000,
        )
    }
}
