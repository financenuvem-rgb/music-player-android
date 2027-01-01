package com.musicplayer.core.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ListenCounterTest {
    private val counter = ListenCounter()
    private fun listen(seconds: Int, durationMs: Long) = (1..seconds).count { counter.listened(1_000, durationMs) }

    @Test fun longTrack_countsOnceAfter30s() {
        assertThat(listen(29, 240_000)).isEqualTo(0)
        assertThat(listen(60, 240_000)).isEqualTo(1)
    }

    @Test fun shortTrack_countsAtHalf() {
        assertThat(listen(19, 40_000)).isEqualTo(0)
        assertThat(listen(1, 40_000)).isEqualTo(1)
    }

    @Test fun unknownDuration_uses30s() {
        assertThat(listen(29, 0)).isEqualTo(0)
        assertThat(listen(1, 0)).isEqualTo(1)
    }

    @Test fun reset_allowsCountingAgain() {
        assertThat(listen(30, 240_000)).isEqualTo(1)
        counter.reset()
        assertThat(listen(29, 240_000)).isEqualTo(0)
        assertThat(listen(1, 240_000)).isEqualTo(1)
    }
}
