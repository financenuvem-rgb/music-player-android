package com.musicplayer.core.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CarIdsTest {
    @Test fun trackInsideList_keepsListAndTrack() {
        val id = CarIds.trackIn("album:mar|lia monte", 12)
        assertThat(CarIds.trackId(id)).isEqualTo(12)
        assertThat(CarIds.listOf(id)).isEqualTo("album:mar|lia monte")
    }

    @Test fun plainTrack_hasNoList() {
        assertThat(CarIds.trackId(CarIds.track(7))).isEqualTo(7)
        assertThat(CarIds.listOf(CarIds.track(7))).isNull()
    }

    @Test fun otherIds_areNotTracks() {
        assertThat(CarIds.trackId(CarIds.HOME)).isNull()
        assertThat(CarIds.listOf("search:a|track:x")).isNull()
    }

    @Test fun folder_keepsPathWithSeparators() {
        val id = CarIds.folder("external_primary", "Music/A:B|C/")
        assertThat(CarIds.folderParts(id)).isEqualTo("external_primary" to "Music/A:B|C/")
        assertThat(CarIds.listOf(CarIds.trackIn(id, 3))).isEqualTo(id)
    }
}
