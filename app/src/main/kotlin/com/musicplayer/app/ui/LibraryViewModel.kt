package com.musicplayer.app.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.datastore.PreferencesRepository
import com.musicplayer.core.mediastore.AudioPermission
import com.musicplayer.core.model.AlbumSummary
import com.musicplayer.core.model.ArtistSummary
import com.musicplayer.core.model.ThemeMode
import com.musicplayer.core.model.Track
import com.musicplayer.core.playback.NowPlaying
import com.musicplayer.core.playback.PlaybackConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Detalhe aberto: álbum ou artista com suas faixas. */
data class Detail(val title: String, val subtitle: String?, val tracks: List<Track>)

/**
 * Estado da interface provisória de uso (antes das telas finais da F2). Controla a reprodução só pela
 * sessão (PlaybackConnection), conforme a seção 25.
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val playback: PlaybackConnection,
    preferences: PreferencesRepository,
) : ViewModel() {

    val tracks: StateFlow<List<Track>> = library.tracks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val albums: StateFlow<List<AlbumSummary>> = library.albums.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val artists: StateFlow<List<ArtistSummary>> = library.artists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val nowPlaying: StateFlow<NowPlaying> = playback.state
    val themeMode: StateFlow<ThemeMode> = preferences.preferences.map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    private val _permission = MutableStateFlow(AudioPermission.isGranted(context))
    val permissionGranted: StateFlow<Boolean> = _permission.asStateFlow()

    private val _indexing = MutableStateFlow(false)
    val indexing: StateFlow<Boolean> = _indexing.asStateFlow()

    private val _detail = MutableStateFlow<Detail?>(null)
    val detail: StateFlow<Detail?> = _detail.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val _results = MutableStateFlow<List<Track>>(emptyList())
    val results: StateFlow<List<Track>> = _results.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { playback.connect() }.onFailure { Log.w(PROBE_LOG_TAG, "controller_connect_failed", it) }
            while (isActive) { delay(500); playback.refresh() }
        }
        viewModelScope.launch { _query.debounce(150).collect { q -> _results.value = library.search(q) } }
        viewModelScope.launch { library.mediaChanges().debounce(2_000).collect { if (_permission.value) index(false) } }
        if (_permission.value) index(false)
    }

    fun onPermissionResult(granted: Boolean) {
        _permission.value = granted
        if (granted) index(true)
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

    fun openAlbum(a: AlbumSummary) = viewModelScope.launch {
        _detail.value = Detail(a.name, a.artist, library.albumTracks(a.key))
    }

    fun openArtist(a: ArtistSummary) = viewModelScope.launch {
        _detail.value = Detail(a.name, null, library.artistTracks(a.key))
    }

    fun closeDetail() { _detail.value = null }

    fun play(list: List<Track>, index: Int) = playback.play(list, index)
    fun shuffleAll(list: List<Track>) { if (list.isNotEmpty()) playback.play(list, 0, shuffle = true) }
    fun togglePlayPause() { playback.togglePlayPause() }
    fun next() { playback.next() }
    fun previous() { playback.previous() }
    fun seekTo(ms: Long) { playback.seekTo(ms) }
    fun toggleShuffle() { playback.toggleShuffle() }
    fun cycleRepeat() { playback.cycleRepeat() }
}
