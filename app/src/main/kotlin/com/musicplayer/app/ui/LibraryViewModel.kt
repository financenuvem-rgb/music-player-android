package com.musicplayer.app.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.musicplayer.app.R
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.common.TextNormalizer
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.data.UserDataRepository
import com.musicplayer.core.datastore.PreferencesRepository
import com.musicplayer.core.datastore.UserPreferences
import com.musicplayer.core.mediastore.AudioPermission
import com.musicplayer.core.model.AlbumSummary
import com.musicplayer.core.model.ArtistSummary
import com.musicplayer.core.model.GroupSummary
import com.musicplayer.core.model.PlayerLayout
import com.musicplayer.core.model.PlaylistSummary
import com.musicplayer.core.model.PlaylistTrack
import com.musicplayer.core.model.ShakeAction
import com.musicplayer.core.model.SongSort
import com.musicplayer.core.model.ThemeMode
import com.musicplayer.core.model.Track
import com.musicplayer.core.playback.NowPlaying
import com.musicplayer.core.playback.PlaybackConnection
import com.musicplayer.core.playback.QueueEntry
import com.musicplayer.core.playback.SleepTimer
import com.musicplayer.core.playback.SleepTimerState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class DetailKind { ALBUM, ARTIST, GENRE, FOLDER, PLAYLIST, MIX }

/** Detalhe aberto: álbum, artista, gênero ou pasta com suas faixas. Em listas as faixas vêm ao vivo por [playlistId]. */
data class Detail(val kind: DetailKind, val title: String, val subtitle: String?, val year: Int?, val artUri: String?, val tracks: List<Track>, val playlistId: Long? = null)

data class SearchResults(
    val songs: List<Track> = emptyList(),
    val albums: List<AlbumSummary> = emptyList(),
    val artists: List<ArtistSummary> = emptyList(),
) {
    val isEmpty get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

/** Estado das telas da F2. Controla a reprodução só pela sessão (PlaybackConnection), conforme a seção 25. */
@OptIn(FlowPreview::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val playback: PlaybackConnection,
    private val preferences: PreferencesRepository,
    private val userData: UserDataRepository,
    private val sleepTimer: SleepTimer,
    private val background: PhotoBackground,
) : ViewModel() {

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val prefs: StateFlow<UserPreferences> = preferences.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())
    val themeMode: StateFlow<ThemeMode> = prefs.map { it.themeMode }.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    /** Índice por id, para achar a capa da faixa atual e das faixas da fila. */
    val tracksById: StateFlow<Map<Long, Track>> = library.tracks.map { list -> list.associateBy { it.id } }.flowOn(Dispatchers.Default).state(emptyMap())
    val songs: StateFlow<SongList> = combine(library.tracks, prefs.map { it.songSort }.distinctUntilChanged()) { list, sort -> SongList.of(list, sort) }
        .flowOn(Dispatchers.Default).state(SongList.Empty)
    val albums: StateFlow<List<AlbumSummary>> = library.albums.state(emptyList())
    val artists: StateFlow<List<ArtistSummary>> = library.artists.state(emptyList())
    val genres: StateFlow<List<GroupSummary>> = library.genres.state(emptyList())
    val folders: StateFlow<List<GroupSummary>> = library.folders.state(emptyList())
    val recentlyAdded: StateFlow<List<AlbumSummary>> = library.recentlyAddedAlbums(SHELF_SIZE).state(emptyList())

    /** Atalhos do Início: últimas tocadas, adicionadas nos últimos 30 dias e mais tocadas. */
    val recentTracks: StateFlow<List<Track>> = library.recentlyPlayed(MIX_SIZE).state(emptyList())
    val topTracks: StateFlow<List<Track>> = library.mostPlayed(MIX_SIZE).state(emptyList())
    val newTracks: StateFlow<List<Track>> = library.tracks.map { list ->
        val since = System.currentTimeMillis() / 1_000 - NEW_DAYS * 86_400
        list.filter { it.dateAddedSec >= since }.sortedByDescending { it.dateAddedSec }
    }.flowOn(Dispatchers.Default).state(emptyList())

    val playlists: StateFlow<List<PlaylistSummary>> = userData.playlists.state(emptyList())
    /** Músicas aguardando a escolha da lista; nulo com a janela fechada. */
    private val _playlistTarget = MutableStateFlow<List<Track>?>(null)
    val playlistTarget: StateFlow<List<Track>?> = _playlistTarget.asStateFlow()

    val nowPlaying: StateFlow<NowPlaying> = playback.state
    val upcoming: StateFlow<List<QueueEntry>> = playback.upcoming
    val timer: StateFlow<SleepTimerState> = sleepTimer.state
    val isFavorite: StateFlow<Boolean> = playback.state.map { it.trackId }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(false) else userData.isFavorite(id) }.state(false)

    /** Foto de fundo escolhida pelo usuário; nula sem foto. */
    val photo: StateFlow<PhotoBackground.Photo?> = background.photo

    /** Pedido para abrir o player, vindo da notificação. */
    private val _playerRequest = MutableStateFlow(false)
    val playerRequest: StateFlow<Boolean> = _playerRequest.asStateFlow()
    fun requestPlayer() { _playerRequest.value = true }
    fun playerRequestDone() { _playerRequest.value = false }

    /** Música aberta na tela de cortar. */
    private val _trim = MutableStateFlow<Track?>(null)
    val trim: StateFlow<Track?> = _trim.asStateFlow()
    fun openTrim(t: Track) { _trim.value = t }
    fun closeTrim() { _trim.value = null }

    private val _permission = MutableStateFlow(AudioPermission.isGranted(context))
    val permissionGranted: StateFlow<Boolean> = _permission.asStateFlow()

    private val _indexing = MutableStateFlow(false)
    val indexing: StateFlow<Boolean> = _indexing.asStateFlow()

    private val _details = MutableStateFlow<List<Detail>>(emptyList())
    val detail: StateFlow<Detail?> = _details.map { it.lastOrNull() }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    /** Nulo enquanto não há busca concluída para o texto atual. */
    private val _results = MutableStateFlow<SearchResults?>(null)
    val results: StateFlow<SearchResults?> = _results.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { playback.connect() }.onFailure { Log.w(PROBE_LOG_TAG, "controller_connect_failed", it) }
            while (isActive) { delay(500); playback.refresh() }
        }
        viewModelScope.launch {
            combine(_query.debounce(150), library.albums, library.artists) { q, albums, artists -> Triple(q, albums, artists) }
                .map { (q, albums, artists) ->
                    val n = TextNormalizer.normalize(q)
                    if (n.isEmpty()) return@map null
                    SearchResults(
                        songs = library.search(q),
                        albums = albums.filter { TextNormalizer.matchesPrefixes(n, it.name) }.take(GROUP_LIMIT),
                        artists = artists.filter { TextNormalizer.matchesPrefixes(n, it.name) }.take(GROUP_LIMIT),
                    )
                }
                .flowOn(Dispatchers.Default)
                .collect { _results.value = it }
        }
        viewModelScope.launch { library.mediaChanges().debounce(2_000).collect { if (_permission.value) index(false) } }
        if (_permission.value) index(false)
        viewModelScope.launch { userData.ensureFavorites() }
    }

    fun onPermissionResult(granted: Boolean) {
        _permission.value = granted
        if (granted) index(true)
    }

    /** A permissão pode ter mudado nas configurações do sistema. */
    fun onResume() {
        val granted = AudioPermission.isGranted(context)
        if (granted != _permission.value) onPermissionResult(granted)
    }

    fun refreshLibrary() = index(true)

    private fun index(force: Boolean) {
        if (_indexing.value) return
        viewModelScope.launch {
            _indexing.value = true
            runCatching { library.index(force) }.onFailure { Log.e(PROBE_LOG_TAG, "index_failed", it) }
            _indexing.value = false
        }
    }

    fun search(q: String) { _query.value = q }

    fun openAlbum(a: AlbumSummary) = push { Detail(DetailKind.ALBUM, a.name, a.artist, a.year, a.artUri, library.albumTracks(a.key)) }

    fun openArtist(a: ArtistSummary) = push { Detail(DetailKind.ARTIST, a.name, null, null, a.artUri, library.artistTracks(a.key)) }

    fun openGenre(g: GroupSummary) = push {
        val tracks = library.genreTracks(g.key)
        Detail(DetailKind.GENRE, g.name, null, null, tracks.firstOrNull()?.uri, tracks)
    }

    fun openFolder(f: GroupSummary) = push {
        val tracks = library.folderTracks(f.volume.orEmpty(), f.key)
        Detail(DetailKind.FOLDER, f.name, f.key, null, tracks.firstOrNull()?.uri, tracks)
    }

    /** Álbum ou artista de uma faixa (menu da faixa). Usa a mesma chave de agrupamento do índice. */
    fun openAlbumOf(t: Track) {
        val key = TextNormalizer.key(t.albumArtist ?: t.artist, t.album)
        push { Detail(DetailKind.ALBUM, t.album.orEmpty(), t.albumArtist ?: t.artist, t.year, t.uri, library.albumTracks(key)) }
    }

    fun openArtistOf(t: Track) {
        val name = t.albumArtist ?: t.artist ?: return
        push { Detail(DetailKind.ARTIST, name, null, null, t.uri, library.artistTracks(TextNormalizer.key(name))) }
    }

    fun openMix(title: Int, tracks: List<Track>) = push { Detail(DetailKind.MIX, context.getString(title), null, null, tracks.firstOrNull()?.uri, tracks) }

    fun playPlaylist(id: Long) {
        viewModelScope.launch {
            val tracks = userData.playlistTracks(id).first().map { it.track }
            if (tracks.isNotEmpty()) play(tracks, 0)
        }
    }

    fun openPlaylist(id: Long) = push { Detail(DetailKind.PLAYLIST, "", null, null, null, emptyList(), id) }
    fun playlistTracks(id: Long): Flow<List<PlaylistTrack>> = userData.playlistTracks(id)
    fun askPlaylist(tracks: List<Track>) { if (tracks.isNotEmpty()) _playlistTarget.value = tracks }
    fun dismissPlaylistTarget() { _playlistTarget.value = null }
    fun createPlaylist(name: String) = editPlaylist { openPlaylist(userData.createPlaylist(name)) }

    fun createPlaylistWith(name: String, tracks: List<Track>) = editPlaylist {
        userData.addToPlaylist(userData.createPlaylist(name), tracks)
        toast(R.string.playlist_added, name)
    }

    fun addToPlaylist(list: PlaylistSummary, label: String, tracks: List<Track>) = editPlaylist {
        toast(if (userData.addToPlaylist(list.id, tracks) > 0) R.string.playlist_added else R.string.playlist_already, label)
    }

    fun addToPlaylist(id: Long, tracks: List<Track>) = editPlaylist { userData.addToPlaylist(id, tracks) }
    fun renamePlaylist(id: Long, name: String) = editPlaylist { userData.renamePlaylist(id, name) }
    fun deletePlaylist(id: Long) { closeDetail(); editPlaylist { userData.deletePlaylist(id) } }
    fun removeFromPlaylist(entryId: Long) = editPlaylist { userData.removeEntry(entryId) }
    fun moveInPlaylist(id: Long, entryId: Long, targetId: Long) = editPlaylist { userData.moveEntry(id, entryId, targetId) }

    private fun editPlaylist(block: suspend () -> Unit) { viewModelScope.launch { block() } }
    private fun toast(text: Int, arg: String) = Toast.makeText(context, context.getString(text, arg), Toast.LENGTH_SHORT).show()

    private fun push(load: suspend () -> Detail) {
        viewModelScope.launch {
            val d = load()
            _details.update { if (it.lastOrNull() == d) it else (it + d).takeLast(MAX_DEPTH) }
        }
    }

    fun closeDetail() { _details.update { it.dropLast(1) } }
    fun closeAllDetails() { _details.value = emptyList() }

    fun setTheme(mode: ThemeMode) { viewModelScope.launch { preferences.setThemeMode(mode) } }
    fun setPlayerLayout(layout: PlayerLayout) { viewModelScope.launch { preferences.setPlayerLayout(layout) } }
    fun setShakeAction(action: ShakeAction) { viewModelScope.launch { preferences.setShakeAction(action) } }
    fun setOnlineLyrics(on: Boolean) { viewModelScope.launch { preferences.setOnlineLyrics(on) } }
    fun setPhoto(uri: Uri) {
        viewModelScope.launch { if (!background.set(uri)) Toast.makeText(context, R.string.photo_failed, Toast.LENGTH_SHORT).show() }
    }
    fun removePhoto() { viewModelScope.launch { background.clear() } }
    fun setSongSort(sort: SongSort) { viewModelScope.launch { preferences.setSongSort(sort) } }
    fun setAlbumsAsGrid(grid: Boolean) { viewModelScope.launch { preferences.setAlbumsAsGrid(grid) } }

    fun play(list: List<Track>, index: Int) = playback.play(list, index)
    fun shuffleAll(list: List<Track>) { if (list.isNotEmpty()) playback.play(list, 0, shuffle = true) }
    fun playNext(t: Track) = playback.playNext(t)
    fun addToQueue(t: Track) = playback.addToQueue(t)
    fun togglePlayPause() { playback.togglePlayPause() }
    fun next() { playback.next() }
    fun previous() { playback.previous() }
    fun seekTo(ms: Long) { playback.seekTo(ms) }
    fun seekBy(ms: Long) = playback.seekBy(ms)
    fun toggleShuffle() { playback.toggleShuffle() }
    fun cycleRepeat() { playback.cycleRepeat() }
    fun toggleFavorite() {
        val id = nowPlaying.value.trackId ?: return
        viewModelScope.launch { userData.toggleFavorite(id) }
    }

    fun playQueueIndex(index: Int) = playback.playQueueIndex(index)
    fun moveInQueue(from: Int, to: Int) = playback.moveInQueue(from, to)
    fun removeFromQueue(index: Int) = playback.removeFromQueue(index)
    fun clearUpcoming() = playback.clearUpcoming()

    fun startTimer(minutes: Int) = sleepTimer.startMinutes(minutes)
    fun startTimerEndOfTrack() = sleepTimer.startEndOfTrack()
    fun cancelTimer() = sleepTimer.cancel()

    private companion object {
        const val SHELF_SIZE = 12
        const val MIX_SIZE = 100
        const val NEW_DAYS = 30L
        const val GROUP_LIMIT = 10
        const val MAX_DEPTH = 3
    }
}
