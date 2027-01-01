package com.musicplayer.app.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.musicplayer.app.R
import com.musicplayer.core.data.LyricsLookup
import com.musicplayer.core.data.LyricsRepository
import com.musicplayer.core.model.Lyrics
import com.musicplayer.core.model.LyricsSync
import com.musicplayer.core.model.RepeatMode
import com.musicplayer.core.playback.PlaybackConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Letra da faixa atual. [trackId] nulo enquanto carrega. */
data class LyricsUi(val trackId: Long? = null, val lyrics: Lyrics? = null, val saved: Boolean = false, val lookup: LyricsLookup = LyricsLookup.IDLE)

/** Edição aberta. Fica presa à faixa em que começou, mesmo que a música mude. */
data class LyricsDraft(val trackId: Long, val title: String, val original: Lyrics?, val text: String) {
    val changed get() = text != original?.text.orEmpty()
}

/** Marcação em andamento. Enquanto dura, a música se repete, para não passar à próxima antes do último verso. */
data class LyricsSyncUi(val trackId: Long, val sync: LyricsSync, val repeatBefore: RepeatMode)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LyricsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: LyricsRepository,
    private val playback: PlaybackConnection,
) : ViewModel() {
    private val trackId = playback.state.map { it.trackId }.distinctUntilChanged()

    val ui: StateFlow<LyricsUi> = trackId.flatMapLatest { id ->
        if (id == null) flowOf(LyricsUi())
        else repository.lyrics(id).map { LyricsUi(id, it.lyrics, it.saved, it.lookup) }.onStart { emit(LyricsUi()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUi())

    /** Verso atual, conferido dez vezes por segundo só com a tela da letra aberta. */
    val line: StateFlow<Int> = combine(ui, flow { while (true) { emit(playback.positionMs()); delay(100) } }) { u, at -> u.lyrics?.indexAt(at) ?: -1 }
        .distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(), -1)

    /** Busca pedida no botão; nulo quando não há. */
    var retrying by mutableStateOf<Long?>(null)
        private set

    fun searchOnline(trackId: Long) {
        if (retrying != null) return
        retrying = trackId
        viewModelScope.launch {
            val result = try { repository.retry(trackId) } finally { retrying = null }
            if (result == LyricsLookup.NOT_FOUND) toast(R.string.lyrics_online_missing)
            if (result == LyricsLookup.FAILED) toast(R.string.lyrics_online_failed)
        }
    }

    var draft by mutableStateOf<LyricsDraft?>(null)
        private set
    var sync by mutableStateOf<LyricsSyncUi?>(null)
        private set

    init {
        viewModelScope.launch {
            trackId.collect { id ->
                if (sync != null && sync?.trackId != id) { endSync(); toast(R.string.lyrics_sync_interrupted) }
            }
        }
    }

    fun edit(title: String) {
        val u = ui.value
        draft = LyricsDraft(u.trackId ?: return, title, u.lyrics, u.lyrics?.text.orEmpty())
    }

    fun type(text: String) { draft = draft?.copy(text = text.take(MAX_TEXT)) }

    fun paste() {
        val copied = context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        if (copied.isNullOrBlank()) toast(R.string.lyrics_paste_empty) else type(copied)
    }

    fun saveDraft() {
        val d = draft ?: return
        draft = null
        viewModelScope.launch { repository.save(d.trackId, d.original?.withText(d.text) ?: Lyrics.parse(d.text)) }
    }

    fun openFile(trackId: Long, uri: Uri) {
        viewModelScope.launch {
            val lyrics = repository.read(uri)
            if (lyrics == null) toast(R.string.lyrics_file_failed) else repository.save(trackId, lyrics, fromFile = true)
        }
    }

    fun shift(deltaMs: Long) {
        val u = ui.value
        val lyrics = u.lyrics ?: return
        viewModelScope.launch { repository.save(u.trackId ?: return@launch, lyrics.shifted(deltaMs)) }
    }

    fun delete() { ui.value.trackId?.let { viewModelScope.launch { repository.delete(it) } } }

    /** Recomeça a música e espera um toque por verso. */
    fun startSync() {
        val u = ui.value
        val lines = LyricsSync(u.lyrics?.lines?.map { it.text } ?: return)
        if (lines.total == 0) return
        sync = LyricsSyncUi(u.trackId ?: return, lines, playback.state.value.repeatMode)
        playback.setRepeat(RepeatMode.ONE)
        playback.seekTo(0)
        if (!playback.state.value.isPlaying) playback.togglePlayPause()
    }

    fun mark() {
        val s = sync ?: return
        val marked = s.sync.mark(playback.positionMs())
        if (!marked.done) { sync = s.copy(sync = marked); return }
        endSync()
        viewModelScope.launch { repository.save(s.trackId, marked.result()); toast(R.string.lyrics_sync_saved) }
    }

    /** Volta um verso e um pouco da música, para tentar de novo. */
    fun undo() {
        val s = sync ?: return
        val back = s.sync.undo()
        sync = s.copy(sync = back)
        playback.seekTo(((back.marks.lastOrNull() ?: 0) - REWIND_MS).coerceAtLeast(0))
    }

    /** Fecha a edição ou a marcação sem guardar. */
    fun discard() {
        draft = null
        endSync()
    }

    private fun endSync() {
        val s = sync ?: return
        sync = null
        playback.setRepeat(s.repeatBefore)
    }

    override fun onCleared() = endSync()

    private fun toast(text: Int) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    private companion object {
        const val MAX_TEXT = 50_000
        const val REWIND_MS = 2_000L
    }
}
