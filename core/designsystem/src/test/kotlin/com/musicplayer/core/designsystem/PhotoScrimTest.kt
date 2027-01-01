package com.musicplayer.core.designsystem.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PhotoScrimTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val photos = listOf(intArrayOf(black), intArrayOf(white), intArrayOf(black, white), intArrayOf(0xFFB00020.toInt(), 0xFF00FF00.toInt(), 0xFF2040FF.toInt()))

    @Test fun textKeepsContrast_onAnyPhoto() {
        for (photo in photos) for (p in photo) {
            val light = PhotoScrim.mix(p.toLong(), ArcticTokens.Light.background, PhotoScrim.light(photo).toDouble())
            val dark = PhotoScrim.mix(p.toLong(), ArcticTokens.Dark.background, PhotoScrim.dark(photo).toDouble())
            assertThat(Contrast.ratio(ArcticTokens.Light.deep, light)).isAtLeast(Contrast.MIN_TEXT - 0.05)
            assertThat(Contrast.ratio(ArcticTokens.Dark.deep, dark)).isAtLeast(Contrast.MIN_TEXT - 0.05)
        }
    }

    @Test fun photoStaysVisible() {
        for (photo in photos) {
            assertThat(PhotoScrim.light(photo)).isAtMost(0.75f)
            assertThat(PhotoScrim.dark(photo)).isAtMost(0.75f)
        }
    }

    @Test fun friendlyPhoto_getsTheWeakestVeil() {
        assertThat(PhotoScrim.light(intArrayOf(white))).isEqualTo(0.45f)
        assertThat(PhotoScrim.dark(intArrayOf(black))).isEqualTo(0.45f)
    }
}
