package com.musicplayer.core.playback

import com.google.common.truth.Truth.assertThat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Test

class ShakeDetectorTest {
    private val detector = ShakeDetector()

    /** Leituras a cada 20 ms com [peaksPerSecond] picos de [g]. */
    private fun move(g: Float, peaksPerSecond: Double, fromMs: Long, durationMs: Long): Int =
        (fromMs until fromMs + durationMs step 20).count { t ->
            val wave = abs(sin(PI * peaksPerSecond * (t - fromMs) / 1000.0)).toFloat()
            detector.onSample(1f + (g - 1f) * wave, t)
        }

    @Test fun handShake_triggersOnce() { assertThat(move(3.5f, 8.0, 0, 1_200)).isEqualTo(1) }

    @Test fun running_neverTriggers() { assertThat(move(3f, 3.0, 0, 60_000)).isEqualTo(0) }

    @Test fun weakMovement_neverTriggers() { assertThat(move(1.9f, 8.0, 0, 10_000)).isEqualTo(0) }

    @Test fun singleBump_neverTriggers() { assertThat(move(6f, 2.0, 0, 500)).isEqualTo(0) }

    @Test fun secondShake_afterRest_triggersAgain() {
        assertThat(move(3.5f, 8.0, 0, 1_000)).isEqualTo(1)
        assertThat(move(3.5f, 8.0, 3_000, 1_000)).isEqualTo(1)
    }
}
