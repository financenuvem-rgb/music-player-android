package com.musicplayer.core.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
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
import com.musicplayer.core.mediastore.AudioPermission
import com.musicplayer.core.model.ShakeAction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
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
 * Serviço de mídia: reprodução em segundo plano, notificação de mídia e controles na
 * tela bloqueada (ambos gerados pelo Media3 a partir da sessão), foco de áudio e pausa ao desconectar
 * fone/Bluetooth, timer de desligamento e contagem de reproduções. Para o carro (F4), entrega as abas
 * de [CarLibrary], a busca por voz e os botões extras.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    @Inject lateinit var library: LibraryRepository
    @Inject lateinit var equalizer: EqualizerController
    @Inject lateinit var savedState: PlaybackStateRepository
    @Inject lateinit var userData: UserDataRepository
    @Inject lateinit var sleepTimer: SleepTimer
    @Inject lateinit var car: CarLibrary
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
        session = MediaLibrarySession.Builder(this, player, LibraryCallback()).apply { openPlayer()?.let(::setSessionActivity) }.build().also {
            showButtons(it, player)
            announceChanges(it)
        }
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

    /** Toque na notificação, na tela bloqueada ou nos controles do sistema abre o app no player. */
    private fun openPlayer(): PendingIntent? {
        val activity = packageManager.getLaunchIntentForPackage(packageName)?.component ?: return null
        val intent = Intent(ACTION_OPEN_PLAYER).setComponent(activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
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
                player.setMediaItems(saved.tracks.map { it.toMediaItem(this@PlaybackService) }, saved.index, saved.positionMs)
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

    /** Música nova aparece no carro sem abrir o app, e as abas abertas na central se atualizam sozinhas. */
    private fun refreshForCar() {
        if (!AudioPermission.isGranted(this)) return
        scope.launch { runCatching { library.index(force = false) }.onFailure { Log.w(PROBE_LOG_TAG, "car_index_failed", it) } }
    }

    private fun announceChanges(session: MediaLibrarySession) {
        fun changed(vararg ids: String) = ids.forEach { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
        scope.launch { library.trackCount.distinctUntilChanged().drop(1).collect { changed(*CarIds.TABS.toTypedArray()) } }
        scope.launch { userData.playlists.distinctUntilChanged().drop(1).collect { changed(CarIds.HOME, CarIds.PLAYLISTS) } }
        scope.launch { library.recentlyPlayed(1).map { it.firstOrNull()?.id }.distinctUntilChanged().drop(1).collect { changed(CarIds.HOME) } }
    }

    /** Aleatório, repetir e favorito no carro e na notificação. Cada botão mostra o estado atual. */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private fun showButtons(session: MediaLibrarySession, player: ExoPlayer) {
        val modes = MutableStateFlow(player.shuffleModeEnabled to player.repeatMode)
        val current = MutableStateFlow(player.currentMediaItem?.mediaId)
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                modes.value = player.shuffleModeEnabled to player.repeatMode
                current.value = player.currentMediaItem?.mediaId
            }
        })
        val favorite = current.flatMapLatest { id -> id?.let(CarIds::trackId)?.let(userData::isFavorite) ?: flowOf(null) }
        scope.launch {
            combine(modes, favorite) { (shuffle, repeat), fav -> buttons(shuffle, repeat, fav) }
                .collect { session.setMediaButtonPreferences(it) }
        }
    }

    private fun buttons(shuffle: Boolean, repeat: Int, favorite: Boolean?): List<CommandButton> {
        fun button(icon: Int, name: Int, action: SessionCommand) = CommandButton.Builder(icon).setDisplayName(getString(name))
            .setSessionCommand(action).setSlots(CommandButton.SLOT_OVERFLOW).build()
        return listOfNotNull(
            favorite?.let {
                if (it) button(CommandButton.ICON_HEART_FILLED, R.string.car_action_unfavorite, FAVORITE)
                else button(CommandButton.ICON_HEART_UNFILLED, R.string.car_action_favorite, FAVORITE)
            },
            if (shuffle) button(CommandButton.ICON_SHUFFLE_ON, R.string.car_action_shuffle_off, SHUFFLE)
            else button(CommandButton.ICON_SHUFFLE_OFF, R.string.car_action_shuffle_on, SHUFFLE),
            button(
                when (repeat) {
                    Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
                    Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
                    else -> CommandButton.ICON_REPEAT_OFF
                },
                R.string.car_action_repeat, REPEAT,
            ),
        )
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        /** O carro, a notificação e o próprio app usam os botões extras; os demais ficam com o acesso padrão do Media3. */
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val known = controller.isTrusted || session.isMediaNotificationController(controller) ||
                session.isAutoCompanionController(controller) || session.isAutomotiveController(controller)
            if (!known) return super.onConnect(session, controller)
            return MediaSession.ConnectionResult.AcceptedResultBuilder()
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(FAVORITE).add(SHUFFLE).add(REPEAT).build(),
                )
                .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val player = session.player
            when (customCommand.customAction) {
                FAVORITE.customAction -> player.currentMediaItem?.mediaId?.let(CarIds::trackId)?.let { id -> appScope.launch { userData.toggleFavorite(id) } }
                SHUFFLE.customAction -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                REPEAT.customAction -> player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            refreshForCar()
            val styles = Bundle().apply {
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            }
            return Futures.immediateFuture(LibraryResult.ofItem(car.root(), LibraryParams.Builder().setExtras(styles).build()))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            car.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            car.children(parentId)?.let { LibraryResult.ofItemList(it.page(page, pageSize), params) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = scope.future {
            session.notifySearchResultChanged(browser, query, car.searchItems(query).size, params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            LibraryResult.ofItemList(car.searchItems(query).page(page, pageSize), params)
        }

        private fun List<MediaItem>.page(page: Int, size: Int): ImmutableList<MediaItem> {
            val from = (page.toLong() * size).coerceIn(0L, this.size.toLong()).toInt()
            val to = (from.toLong() + size).coerceAtMost(this.size.toLong()).toInt()
            return ImmutableList.copyOf(subList(from, to))
        }

        /**
         * No carro chega um item só: a música tocada em uma lista, o "tocar tudo" ou um pedido por voz.
         * Cada um vira a fila correspondente. As filas do celular seguem para [onAddMediaItems].
         */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val single = mediaItems.singleOrNull()
            val query = single?.requestMetadata?.searchQuery
            val list = single?.mediaId?.let(CarIds::listOf)
            val id = single?.mediaId?.let(CarIds::trackId)
            return when {
                single?.mediaId == CarIds.SHUFFLE_ALL || (query != null && query.isBlank()) -> scope.future { shuffleAll(mediaSession.player) }
                query != null -> scope.future {
                    val found = car.voice(query)
                    if (found.isEmpty()) {
                        mediaSession.sendError(controller, SessionError(SessionError.ERROR_BAD_VALUE, getString(R.string.car_not_found, query)))
                        error("busca por voz sem resultado")
                    }
                    queue(found, 0)
                }
                list != null -> scope.future {
                    val tracks = car.tracks(list).orEmpty()
                    val index = tracks.indexOfFirst { it.id == id }
                    if (index >= 0) queue(tracks, index) else queue(listOfNotNull(id?.let { library.track(it) }).ifEmpty { error("faixa fora da biblioteca") }, 0)
                }
                else -> super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
        }

        private suspend fun shuffleAll(player: Player): MediaSession.MediaItemsWithStartPosition {
            val tracks = car.everything().shuffled().take(CarLibrary.MAX_ITEMS).ifEmpty { error("biblioteca vazia") }
            player.shuffleModeEnabled = true
            return queue(tracks, 0)
        }

        /** Janela de até [CarLibrary.MAX_ITEMS] faixas em volta da escolhida, como no celular. */
        private fun queue(tracks: List<Track>, index: Int): MediaSession.MediaItemsWithStartPosition {
            val max = CarLibrary.MAX_ITEMS
            val from = (index - max / 2).coerceIn(0, (tracks.size - max).coerceAtLeast(0))
            val window = tracks.subList(from, minOf(tracks.size, from + max))
            return MediaSession.MediaItemsWithStartPosition(window.map { it.toMediaItem(this@PlaybackService) }, index - from, C.TIME_UNSET)
        }

        /** "Tocar" antes de a fila salva voltar, como ao ligar o carro. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val saved = savedState.restore() ?: error("sem fila salva")
            if (isForPlayback) {
                mediaSession.player.shuffleModeEnabled = saved.shuffle
                mediaSession.player.repeatMode = saved.repeatMode
            }
            MediaSession.MediaItemsWithStartPosition(saved.tracks.map { it.toMediaItem(this@PlaybackService) }, saved.index, saved.positionMs)
        }

        /** Controladores enviam só o mediaId; a URI é resolvida aqui a partir do índice. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            // Resolução em lote: listas grandes (fila da biblioteca inteira) sem uma consulta por faixa.
            val byId = library.tracks(mediaItems.mapNotNull { CarIds.trackId(it.mediaId) }).associateBy { it.id }
            mediaItems.map { item ->
                if (item.localConfiguration != null) return@map item
                CarIds.trackId(item.mediaId)?.let { byId[it] }?.toMediaItem(this@PlaybackService) ?: item
            }.toMutableList()
        }
    }

    companion object {
        private const val TICK_MS = 1_000L
        private const val FADE_MS = 10_000L
        private const val FADE_STEP_MS = 200L
        private val FAVORITE = SessionCommand("com.musicplayer.FAVORITE", Bundle.EMPTY)
        private val SHUFFLE = SessionCommand("com.musicplayer.SHUFFLE", Bundle.EMPTY)
        private val REPEAT = SessionCommand("com.musicplayer.REPEAT", Bundle.EMPTY)
        const val ACTION_OPEN_PLAYER = "com.musicplayer.action.OPEN_PLAYER"
        const val TRACK_PREFIX = "track:"

        fun Track.toMediaItem(context: Context): MediaItem = MediaItem.Builder()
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
                    .setArtworkUri(CoverProvider.uriFor(context, uri))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build(),
            )
            .build()
    }
}
