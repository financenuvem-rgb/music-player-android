package com.musicplayer.app.trim

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TrimRangeTest {
    @Test fun startsWith30s_orTheWholeShortTrack() {
        assertThat(TrimRange.of(200_000)).isEqualTo(TrimRange(0, 30_000, 200_000))
        assertThat(TrimRange.of(12_000)).isEqualTo(TrimRange(0, 12_000, 12_000))
    }

    @Test fun handlesNeverCross_norLeaveTheTrack() {
        val r = TrimRange(10_000, 20_000, 60_000)
        assertThat(r.withStart(50_000).startMs).isEqualTo(19_000)
        assertThat(r.withStart(-5).startMs).isEqualTo(0)
        assertThat(r.withEnd(0).endMs).isEqualTo(11_000)
        assertThat(r.withEnd(90_000).endMs).isEqualTo(60_000)
    }

    @Test fun trackShorterThanTheMinimum_doesNotCrash() {
        val r = TrimRange.of(400)
        assertThat(r.withStart(300).startMs).isEqualTo(0)
        assertThat(r.withEnd(100).endMs).isEqualTo(400)
    }

    @Test fun fileName() {
        assertThat(safeFileName("AC/DC: \"Ao vivo\"?")).isEqualTo("AC DC Ao vivo")
        assertThat(safeFileName(" ...Água ")).isEqualTo("Água")
        assertThat(safeFileName("///")).isNull()
    }

    @Test fun tenths() { assertThat(formatTenths(83_470)).isEqualTo("1:23,4") }
}
