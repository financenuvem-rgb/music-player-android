package com.musicplayer.core.playback

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SleepTimerState {
    data object Off : SleepTimerState

    /** Instante de parada em [SystemClock.elapsedRealtime]. */
    data class At(val deadlineMs: Long) : SleepTimerState {
        fun remainingMs(): Long = (deadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    }

    data object EndOfTrack : SleepTimerState
}

/** Timer de desligamento (seção 12). A interface só escolhe; quem reduz o volume e pausa é o serviço. */
@Singleton
class SleepTimer @Inject constructor() {
    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    fun startMinutes(minutes: Int) {
        _state.value = SleepTimerState.At(SystemClock.elapsedRealtime() + minutes * 60_000L)
    }

    fun startEndOfTrack() { _state.value = SleepTimerState.EndOfTrack }

    fun cancel() { _state.value = SleepTimerState.Off }
}
