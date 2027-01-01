package com.musicplayer.core.playback

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import android.media.AudioManager
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.musicplayer.core.audio.EqualizerController
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.data.PlaybackStateRepository
import com.musicplayer.core.data.UserDataRepository
import com.musicplayer.core.common.ApplicationScope
import com.musicplayer.core.datastore.PreferencesRepository
import com.musicplayer.core.model.ShakeAction
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.musicplayer.core.model.Track
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future

/**
 * Serviço de mídia mínimo da F1: reprodução em segundo plano, notificação de mídia e controles na
 * tela bloqueada (ambos gerados pelo Media3 a partir da sessão), foco de áudio e pausa ao desconectar
 * fone/Bluetooth. A F2 acrescenta o timer de desligamento e a contagem de reproduções; a árvore completa
 * do carro fica para a F4.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    @Inject lateinit var library: LibraryRepository
    @Inject lateinit var equalizer: EqualizerController
    @Inject lateinit var savedState: PlaybackStateRepository
    @Inject lateinit var userData: UserDataRepository
    @Inject lateinit var sleepTimer: SleepTimer
    @Inject lateinit var preferences: PreferencesRepository
    @Inject @field:ApplicationScope lateinit var appScope: CoroutineScope

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        val player = buildPlayer(this)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) = equalizer.onAudioSession(audioSessionId)
            override fun onPlaybackStateChanged(playbackState: Int) {
                Log.i(PROBE_LOG_TAG, "player_state=$playbackState")
            }
        })
        // Critério do player (seção 36): nenhum underrun registrado. Cada ocorrência vai para o log de medição.
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long,
            ) {
                Log.w(PROBE_LOG_TAG, "audio_underrun bufferMs=$bufferSizeMs sinceLastFeedMs=$elapsedSinceLastFeedMs")
            }
        })
        equalizer.onAudioSession(player.audioSessionId)
        session = MediaLibrarySession.Builder(this, player, LibraryCallback()).build()
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED)) saveQueue(player)
                else if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)) savePosition(player)
            }
        })
        countPlays(player)
        scope.launch { sleepTimer.state.collectLatest { runSleepTimer(player, it) } }
        listenToShakes(player)
        restoreQueue(player)
        // Posição salva a cada 10 s durante a reprodução (retomada com tolerância de segundos).
        scope.launch {
            while (isActive) {
                delay(10_000)
                session?.player?.let { if (it.isPlaying) savePosition(it) }
            }
        }
    }

    /** Agitar para trocar: o sensor só fica ligado com a função ativa e música tocando. */
    private fun listenToShakes(player: ExoPlayer) {
        val playing = MutableStateFlow(player.isPlaying)
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing.value = isPlaying }
        })
        val sensor = ShakeSensor(this)
        scope.launch {
            combine(preferences.preferences.map { it.shakeAction }, playing) { action, on -> if (on) action else ShakeAction.OFF }
                .distinctUntilChanged()
                .collectLatest { action ->
                    if (action != ShakeAction.OFF) sensor.listen {
                        if (action == ShakeAction.NEXT) player.seekToNextMediaItem() else player.seekToPreviousMediaItem()
                    }
                }
        }
    }

    private fun countPlays(player: ExoPlayer) {
        val counter = ListenCounter()
        var ticker: Job? = null
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Editar a fila também gera este evento; só uma nova reprodução zera a contagem.
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED || player.currentPosition < TICK_MS) counter.reset()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                ticker?.cancel()
                if (!isPlaying) return
                ticker = scope.launch {
                    while (isActive) {
                        delay(TICK_MS)
                        if (!counter.listened(TICK_MS, player.duration)) continue
                        val id = player.currentMediaItem?.mediaId?.removePrefix(TRACK_PREFIX)?.toLongOrNull() ?: continue
                        appScope.launch { runCatching { userData.countPlay(id) } }
                    }
                }
            }
        })
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) sleepTimer.cancel()
            }
        })
    }

    /** Roda até o timer mudar; cancelar no meio da redução devolve o volume normal. */
    private suspend fun runSleepTimer(player: ExoPlayer, state: SleepTimerState) {
        when (state) {
            SleepTimerState.Off -> Unit
            SleepTimerState.EndOfTrack -> try {
                player.pauseAtEndOfMediaItems = true
                awaitCancellation()
            } finally {
                player.pauseAtEndOfMediaItems = false
            }
            is SleepTimerState.At -> {
                delay((state.remainingMs() - FADE_MS).coerceAtLeast(0))
                try {
                    while (state.remainingMs() > 0) {
                        player.volume = (state.remainingMs().toFloat() / FADE_MS).coerceIn(0f, 1f)
                        delay(FADE_STEP_MS)
                    }
                    player.pause()
                } finally {
                    player.volume = 1f
                }
                sleepTimer.cancel()
            }
        }
    }

    private var restoring = false

    /** Retomada: a última fila volta pausada na mesma faixa e posição. */
    private fun restoreQueue(player: ExoPlayer) {
        restoring = true
        scope.launch {
            val saved = runCatching { savedState.restore() }.getOrNull()
            if (saved != null && player.mediaItemCount == 0) {
                player.setMediaItems(saved.tracks.map { it.toMediaItem() }, saved.index, saved.positionMs)
                player.shuffleModeEnabled = saved.shuffle
                player.repeatMode = saved.repeatMode
                player.prepare()
            }
            restoring = false
        }
    }

    private fun queueTrackIds(player: Player): List<Long> =
        (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.removePrefix(TRACK_PREFIX).toLongOrNull() }

    private fun saveQueue(player: Player) {
        if (restoring) return
        val ids = queueTrackIds(player)
        val index = player.currentMediaItemIndex; val pos = player.currentPosition
        val shuffle = player.shuffleModeEnabled; val repeat = player.repeatMode
        appScope.launch {
            runCatching { savedState.save(library.tracks(ids), index, pos, shuffle, repeat) }
        }
    }

    private fun savePosition(player: Player) {
        if (restoring || player.mediaItemCount == 0) return
        val index = player.currentMediaItemIndex; val pos = player.currentPosition
        val shuffle = player.shuffleModeEnabled; val repeat = player.repeatMode
        appScope.launch { runCatching { savedState.savePosition(index, pos, shuffle, repeat) } }
    }

    private fun buildPlayer(context: Context): ExoPlayer {
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf<AudioProcessor>(equalizer.customProcessor))
                .build()
        }
        return ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pausa ao desconectar fone/Bluetooth
            .setWakeMode(C.WAKE_MODE_LOCAL) // evita cortes com a tela apagada
            .build()
            .also { player ->
                // Sessão de áudio própria desde o início para o audiofx (opção A) poder se prender a ela.
                player.audioSessionId = context.getSystemService(AudioManager::class.java).generateAudioSessionId()
            }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        // Fechar o app pela lista de recentes não interrompe a música em reprodução; parado, encerra.
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.player?.let(::savePosition)
        scope.cancel() // antes do release: o timer devolve o volume ao player ainda válido
        sleepTimer.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        equalizer.onPlayerReleased()
        super.onDestroy()
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            LibraryResult.ofItem(
                MediaItem.Builder().setMediaId(ROOT_ID).setMediaMetadata(
                    MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build(),
                ).build(),
                params,
            ),
        )

        /** Árvore mínima: raiz → faixas (título). A árvore completa para o carro é da F4. */
        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            if (parentId != ROOT_ID) return@future LibraryResult.ofItemList(ImmutableList.of(), params)
            val items = library.firstTracks(limit = (page + 1) * pageSize).drop(page * pageSize).map { it.toMediaItem() }
            LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
        }

        /** Controladores enviam só o mediaId; a URI é resolvida aqui a partir do índice. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            // Resolução em lote: listas grandes (fila da biblioteca inteira) sem uma consulta por faixa.
            val ids = mediaItems.mapNotNull { it.mediaId.removePrefix(TRACK_PREFIX).toLongOrNull() }
            val byId = library.tracks(ids).associateBy { it.id }
            mediaItems.map { item ->
                if (item.localConfiguration != null) return@map item
                val id = item.mediaId.removePrefix(TRACK_PREFIX).toLongOrNull()
                id?.let { byId[it] }?.toMediaItem() ?: item
            }.toMutableList()
        }
    }

    companion object {
        private const val TICK_MS = 1_000L
        private const val FADE_MS = 10_000L
        private const val FADE_STEP_MS = 200L
        const val ROOT_ID = "root"
        const val TRACK_PREFIX = "track:"

        fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
            .setMediaId("$TRACK_PREFIX$id")
            .setUri(uri)
            .setMimeType(mimeType)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setAlbumArtist(albumArtist)
                    .setGenre(genre)
                    .setTrackNumber(trackNo)
                    .setDiscNumber(discNo)
                    .setRecordingYear(year)
                    .setDurationMs(durationMs)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build(),
            )
            .build()
    }
}
