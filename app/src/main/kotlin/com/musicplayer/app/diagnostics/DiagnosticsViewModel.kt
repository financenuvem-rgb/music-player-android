package com.musicplayer.app.diagnostics

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.musicplayer.app.BuildConfig
import com.musicplayer.core.audio.EqStatus
import com.musicplayer.core.audio.EqualizerController
import com.musicplayer.core.audio.dsp.EqProcessorCore
import com.musicplayer.core.audio.dsp.GraphicEqDesigner
import com.musicplayer.core.audio.fx.AudioFxEqualizerEngine
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.data.IndexResult
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.datastore.PreferencesRepository
import com.musicplayer.core.mediastore.AudioPermission
import com.musicplayer.core.model.EqDefaults
import com.musicplayer.core.model.EqEngineType
import com.musicplayer.core.model.EqPreset
import com.musicplayer.core.model.ThemeMode
import com.musicplayer.core.model.Track
import com.musicplayer.core.playback.NowPlaying
import com.musicplayer.core.playback.PlaybackConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DiagnosticsState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val buildInfo: Triple<String, String, Int> = Triple(BuildConfig.VERSION_NAME, BuildConfig.DISTRIBUTION, Build.VERSION.SDK_INT),
    val permissionGranted: Boolean = false,
    val trackCount: Int = 0,
    val indexing: Boolean = false,
    val lastIndex: IndexResult? = null,
    val query: String = "",
    val results: List<Track> = emptyList(),
    val searchMs: Double? = null,
    val searchBenchmark: Triple<Double, Double, Double>? = null,
    val nowPlaying: NowPlaying = NowPlaying(),
    val eq: EqStatus = EqStatus(),
    val eqCpuPercent: Double = 0.0,
    val eqMinLimiterGain: Double = 1.0,
    val eqBenchmark: Pair<Long, Double>? = null,
    val deviceEffects: List<String> = emptyList(),
)

interface DiagnosticsActions {
    fun onPermissionResult(granted: Boolean)
    fun setTheme(mode: ThemeMode)
    fun index()
    fun search(query: String)
    fun benchmarkSearch()
    fun play(track: Track)
    fun togglePlayPause()
    fun next()
    fun previous()
    fun selectEqEngine(engine: EqEngineType)
    fun selectPreset(preset: EqPreset)
    fun benchmarkEq()
}

@OptIn(FlowPreview::class)
@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: PreferencesRepository,
    private val library: LibraryRepository,
    private val playback: PlaybackConnection,
    private val equalizer: EqualizerController,
) : ViewModel(), DiagnosticsActions {

    private val _state = MutableStateFlow(DiagnosticsState(permissionGranted = AudioPermission.isGranted(context)))
    val state: StateFlow<DiagnosticsState> = _state.asStateFlow()
    private val queries = MutableStateFlow("")

    init {
        viewModelScope.launch { preferences.preferences.collect { p -> _state.update { it.copy(themeMode = p.themeMode) } } }
        viewModelScope.launch { library.trackCount.collect { n -> _state.update { it.copy(trackCount = n) } } }
        viewModelScope.launch { playback.state.collect { np -> _state.update { it.copy(nowPlaying = np) } } }
        viewModelScope.launch { equalizer.status.collect { s -> _state.update { it.copy(eq = s) } } }
        viewModelScope.launch { queries.debounce(120).collect(::runSearch) }
        viewModelScope.launch {
            _state.update { it.copy(deviceEffects = withContext(Dispatchers.Default) { AudioFxEqualizerEngine.describeDeviceEffects() }) }
        }
        viewModelScope.launch {
            runCatching { playback.connect() }.onFailure { Log.w(PROBE_LOG_TAG, "controller_connect_failed", it) }
            // Atualiza posição e custo do EQ próprio enquanto a tela está aberta.
            var lastNanos = 0L; var lastFrames = 0L
            while (isActive) {
                delay(1_000)
                playback.refresh()
                val p = equalizer.customProcessor
                val dn = p.processingNanos - lastNanos; val df = p.processedFrames - lastFrames
                lastNanos = p.processingNanos; lastFrames = p.processedFrames
                _state.update { it.copy(eqCpuPercent = if (df > 0) dn / 1e9 * 100 else 0.0, eqMinLimiterGain = p.minLimiterGain) }
            }
        }
        if (_state.value.permissionGranted) index(force = false)
        viewModelScope.launch {
            library.mediaChanges().debounce(2_000).collect { if (_state.value.permissionGranted) index(force = false) }
        }
    }

    override fun onPermissionResult(granted: Boolean) {
        _state.update { it.copy(permissionGranted = granted) }
        if (granted) index(force = true)
    }

    override fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    override fun index() = index(force = true)

    private fun index(force: Boolean) {
        if (_state.value.indexing) return
        viewModelScope.launch {
            _state.update { it.copy(indexing = true) }
            val result = runCatching { library.index(force) }
                .onFailure { Log.e(PROBE_LOG_TAG, "index_failed", it) }
                .getOrNull()
            _state.update { it.copy(indexing = false, lastIndex = result ?: it.lastIndex) }
        }
    }

    override fun search(query: String) {
        _state.update { it.copy(query = query) }
        queries.value = query
    }

    private suspend fun runSearch(query: String) {
        val t0 = System.nanoTime()
        val results = library.search(query)
        val ms = (System.nanoTime() - t0) / 1e6
        _state.update { it.copy(results = results, searchMs = if (query.isBlank()) null else ms) }
    }

    /** 100 consultas de prefixo sobre títulos reais do índice: p50/p90/máx (seção 36, busca). */
    override fun benchmarkSearch() {
        viewModelScope.launch {
            val sample = library.firstTracks(500).map { it.title }.filter { it.length >= 3 }
            if (sample.isEmpty()) return@launch
            val times = (0 until 100).map { i ->
                val title = sample[(i * 7919) % sample.size]
                val prefix = title.take(3 + i % (title.length - 2).coerceAtLeast(1))
                val t0 = System.nanoTime()
                library.search(prefix)
                (System.nanoTime() - t0) / 1e6
            }.sorted()
            val result = Triple(times[49], times[89], times.last())
            Log.i(PROBE_LOG_TAG, "search_benchmark n=100 tracks=${_state.value.trackCount} p50=${result.first} p90=${result.second} max=${result.third}")
            _state.update { it.copy(searchBenchmark = result) }
        }
    }

    override fun play(track: Track) {
        val list = _state.value.results.ifEmpty { listOf(track) }
        playback.play(list, list.indexOf(track).coerceAtLeast(0))
    }

    override fun togglePlayPause() { playback.togglePlayPause() }
    override fun next() { playback.next() }
    override fun previous() { playback.previous() }

    override fun selectEqEngine(engine: EqEngineType) {
        equalizer.select(engine)
        equalizer.customProcessor.resetStats()
        viewModelScope.launch { preferences.setEqEngine(engine) }
    }

    override fun selectPreset(preset: EqPreset) {
        equalizer.select(_state.value.eq.engine, preset)
        viewModelScope.launch { preferences.setEqPreset(preset.id) }
    }

    /** Custo do EQ próprio no próprio aparelho: 30 s de ruído estéreo 48 kHz com o preset "Rock". */
    override fun benchmarkEq() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                val rate = 48_000
                val core = EqProcessorCore(2, rate)
                core.setDesign(GraphicEqDesigner.design(EqDefaults.SYSTEM_PRESETS.first { it.name == "rock" }, rate))
                val rnd = java.util.Random(1)
                val block = FloatArray(rate * 2) { (rnd.nextFloat() * 2 - 1) * 0.3f }
                core.process(block.copyOf(), rate) // aquecimento
                val t0 = System.nanoTime()
                repeat(30) { core.process(block.copyOf(), rate) }
                val ms = (System.nanoTime() - t0) / 1_000_000
                ms to 30_000.0 / ms.coerceAtLeast(1)
            }
            Log.i(PROBE_LOG_TAG, "eq_benchmark device=${Build.MANUFACTURER} ${Build.MODEL} sdk=${Build.VERSION.SDK_INT} ms=${result.first} realtime=${result.second}")
            _state.update { it.copy(eqBenchmark = result) }
        }
    }

    override fun onCleared() {
        playback.release()
    }
}
