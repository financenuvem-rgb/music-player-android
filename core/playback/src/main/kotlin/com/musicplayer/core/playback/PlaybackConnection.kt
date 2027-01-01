package com.musicplayer.core.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.musicplayer.core.model.RepeatMode
import com.musicplayer.core.model.Track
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
    val album: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val trackId: Long? = null,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    /** Posição da faixa na fila, a partir de 0, e total de faixas. */
    val queueIndex: Int = 0,
    val queueSize: Int = 0,
)

/** Próxima faixa na ordem em que vai tocar. [index] é a posição na lista do player. */
data class QueueEntry(val key: String, val index: Int, val trackId: Long?, val title: String?, val artist: String?)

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

    private val _upcoming = MutableStateFlow<List<QueueEntry>>(emptyList())
    /** Próximas faixas, respeitando a ordem aleatória. */
    val upcoming: StateFlow<List<QueueEntry>> = _upcoming.asStateFlow()

    suspend fun connect(): MediaController {
        controller?.let { return it }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val c = MediaController.Builder(context, token).buildAsync().await()
        c.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                publish(player)
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_POSITION_DISCONTINUITY)) publishUpcoming(player)
            }
        })
        controller = c
        publish(c)
        publishUpcoming(c)
        return c
    }

    /** Toca [tracks] a partir de [startIndex]. Listas muito grandes viram uma janela de até [MAX_QUEUE] faixas. */
    fun play(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) {
        val c = controller ?: return
        val from = (startIndex - MAX_QUEUE / 2).coerceIn(0, (tracks.size - MAX_QUEUE).coerceAtLeast(0))
        val window = tracks.subList(from, minOf(tracks.size, from + MAX_QUEUE))
        val index = if (shuffle) (window.indices).random() else startIndex - from
        c.setMediaItems(window.map(::item), index, 0)
        c.shuffleModeEnabled = shuffle || c.shuffleModeEnabled
        c.prepare()
        c.play()
    }

    /** Só o id viaja até o serviço, que resolve a URI pelo índice. */
    private fun item(t: Track) = MediaItem.Builder().setMediaId("${PlaybackService.TRACK_PREFIX}${t.id}").build()

    /** Entra logo depois da faixa atual. Com ordem aleatória o Media3 sorteia a posição; use [addToQueue]. */
    fun playNext(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) play(listOf(track)) else c.addMediaItem(c.currentMediaItemIndex + 1, item(track))
    }

    fun addToQueue(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) play(listOf(track)) else c.addMediaItem(item(track))
    }

    /** Pedido por voz feito no celular: o serviço resolve o texto, como no carro. */
    fun playFromSearch(query: String) {
        val c = controller ?: return
        c.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(query).build()).build())
        c.prepare()
        c.play()
    }

    fun playQueueIndex(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        c.seekToDefaultPosition(index)
        c.play()
    }

    fun moveInQueue(from: Int, to: Int) {
        val c = controller ?: return
        if (from != to && from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }

    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    /** Mantém a faixa atual. Na ordem aleatória as próximas podem estar antes dela na lista, então saem todas as outras. */
    fun clearUpcoming() {
        val c = controller ?: return
        val current = c.currentMediaItemIndex
        if (current + 1 < c.mediaItemCount) c.removeMediaItems(current + 1, c.mediaItemCount)
        if (c.shuffleModeEnabled && current > 0) c.removeMediaItems(0, current)
    }

    fun seekBy(deltaMs: Long) {
        val c = controller ?: return
        val end = if (c.duration > 0) c.duration else Long.MAX_VALUE
        c.seekTo((c.currentPosition + deltaMs).coerceIn(0, end))
    }

    fun seekTo(positionMs: Long) = controller?.seekTo(positionMs)

    /** Posição agora, mais precisa que a do [state], que é publicada a cada meio segundo. */
    fun positionMs(): Long = controller?.currentPosition ?: 0

    fun setRepeat(mode: RepeatMode) {
        controller?.repeatMode = when (mode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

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
        _upcoming.value = emptyList()
    }

    private fun publishUpcoming(p: Player) {
        val timeline = p.currentTimeline
        if (timeline.isEmpty) { _upcoming.value = emptyList(); return }
        val seen = HashMap<String, Int>()
        val out = ArrayList<QueueEntry>()
        var i = p.currentMediaItemIndex
        while (out.size < timeline.windowCount) {
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
            if (i == C.INDEX_UNSET) break
            val item = p.getMediaItemAt(i)
            val n = (seen[item.mediaId] ?: 0) + 1
            seen[item.mediaId] = n
            out += QueueEntry(
                key = "${item.mediaId}#$n", index = i,
                trackId = item.mediaId.removePrefix(PlaybackService.TRACK_PREFIX).toLongOrNull(),
                title = item.mediaMetadata.title?.toString(), artist = item.mediaMetadata.artist?.toString(),
            )
        }
        _upcoming.value = out
    }

    private fun publish(p: Player) {
        _state.value = NowPlaying(
            connected = true,
            isPlaying = p.isPlaying,
            title = p.mediaMetadata.title?.toString(),
            artist = p.mediaMetadata.artist?.toString(),
            album = p.mediaMetadata.albumTitle?.toString(),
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
            queueIndex = p.currentMediaItemIndex,
            queueSize = p.mediaItemCount,
        )
    }
}
