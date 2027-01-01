package com.musicplayer.app

import android.Manifest
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.musicplayer.core.data.DeviceLyrics
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.model.Lyrics
import com.musicplayer.core.model.Track
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Letra gravada no MP3 e arquivo .lrc ao lado da música, só com a permissão de áudio. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DeviceLyricsTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val permissions: GrantPermissionRule = if (Build.VERSION.SDK_INT >= 33) {
        GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        GrantPermissionRule.grant(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    @Inject lateinit var library: LibraryRepository
    @Inject lateinit var device: DeviceLyrics

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val inserted = mutableListOf<android.net.Uri>()

    @Before fun setUp() = hilt.inject()
    @After fun tearDown() { shell("rm -f $LRC"); inserted.forEach { TestAudio.delete(context, it) } }

    private fun shell(cmd: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(cmd)).use { it.readBytes().decodeToString() }

    private suspend fun insert(name: String, lyrics: String?): Track {
        inserted += TestAudio.insertIntoMediaStore(context, "$name.mp3", mime = "audio/mpeg", bytes = TestAudio.mp3(name, "X", "Letras", 1, null, lyrics = lyrics))
        library.index(force = true)
        return library.tracks.first().first { it.title == name }
    }

    @Test fun embedded_isRead() = runBlocking {
        assertThat(device.find(insert("letra-gravada", "Olá\nmar"))).isEqualTo(Lyrics.parse("Olá\nmar"))
        assertThat(device.find(insert("sem-letra", null))).isNull()
    }

    @Test fun lrcNextToTheSong_winsOverEmbedded() = runBlocking {
        val track = insert("letra-arquivo", "gravada")
        val source = File(context.getExternalFilesDir(null), "teste.lrc").apply { writeText("[00:01.00]Olá\n[00:02.00]mar") }
        // Quem põe o arquivo ali é o shell, como faria um gerenciador de arquivos: o app não é o dono.
        shell("cp ${source.absolutePath} $LRC")
        var found: Lyrics? = null
        for (attempt in 1..20) { found = device.find(track); if (found?.synced == true) break; delay(500) }
        val state = "track=${track.volume} ${track.relativePath} ${track.fileName}\n" + shell("ls -la ${source.absolutePath} ${LRC.substringBeforeLast('/')}") +
            shell("content query --uri content://media/external/file --projection _id:_display_name:relative_path:mime_type:media_type:is_pending:owner_package_name:volume_name") + shell("logcat -d -s MP-Probe MediaProvider")
        assertWithMessage(state.takeLast(6_000)).that(found).isEqualTo(Lyrics.parse("[00:01.00]Olá\n[00:02.00]mar"))
    }

    private companion object {
        const val LRC = "/sdcard/Music/MPF1Test/letra-arquivo.lrc"
    }
}
