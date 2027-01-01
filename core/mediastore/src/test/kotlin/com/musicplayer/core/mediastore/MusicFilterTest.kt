package com.musicplayer.core.mediastore

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class MusicFilterTest {
    private fun check(expected: Boolean, path: String, file: String = "faixa.mp3") =
        assertWithMessage("$path$file").that(MusicFilter.isMusic(path, file)).isEqualTo(expected)

    @Test fun whatsApp_isNeverMusic() {
        check(false, "WhatsApp/Media/WhatsApp Audio/")
        check(false, "WhatsApp/Media/WhatsApp Voice Notes/202701/", "PTT-20270101-WA0003.opus")
        check(false, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/")
        check(false, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Audio/Sent/")
        check(false, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/", "Experia - Ensaio.mp3")
        check(false, "Music/WhatsApp Audio/")
        check(false, "Download/", "AUD-20270101-WA0001.mp3")
        check(false, "", "PTT-20270101-WA0001.opus")
    }

    @Test fun recordingsAndRingtones_areNotMusic() {
        check(false, "MIUI/sound_recorder/")
        check(false, "MIUI/sound_recorder/call_rec/")
        check(false, "Recordings/Voice Recorder/")
        check(false, "Ringtones/")
        check(false, "Telegram/Telegram Audio/")
    }

    @Test fun music_stays() {
        check(true, "Music/")
        check(true, "Music/Rock/", "Audioslave.mp3")
        check(true, "Download/")
        check(true, "")
        check(true, "Telegram/Telegram Music/")
        check(true, "Music/Recordings/")
        check(true, "Music/Músicas do WhatsApp/")
    }
}
