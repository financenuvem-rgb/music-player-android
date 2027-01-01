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
import com.musicplayer.core.data.OnlineLyrics
import com.musicplayer.core.data.OnlineResult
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
    @Inject lateinit var online: OnlineLyrics

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val inserted = mutableListOf<android.net.Uri>()

    @Before fun setUp() = hilt.inject()
    @After fun tearDown() { shell("rm -f $LRC"); inserted.forEach { TestAudio.delete(context, it) } }

    private fun shell(cmd: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(cmd)).use { it.readBytes().decodeToString() }

    private fun putAsShell(text: String) {
        if (Build.VERSION.SDK_INT >= 31) {
            val (out, input) = instrumentation.uiAutomation.executeShellCommandRw("dd of=$LRC")
            ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write(text.toByteArray()) }
            ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }
        } else {
            val source = File(context.getExternalFilesDir(null), "teste.lrc").apply { writeText(text) }
            shell("cp ${source.absolutePath} $LRC")
        }
    }

    private suspend fun insert(name: String, lyrics: String?): Track {
        inserted += TestAudio.insertIntoMediaStore(context, "$name.mp3", mime = "audio/mpeg", bytes = TestAudio.mp3(name, "X", "Letras", 1, null, lyrics = lyrics))
        library.index(force = true)
        return library.tracks.first().first { it.title == name }
    }

    @Test fun embedded_isRead() = runBlocking {
        assertThat(device.find(insert("letra-gravada", "Olá\nmar"))).isEqualTo(Lyrics.parse("Olá\nmar"))
        assertThat(device.find(insert("sem-letra", null))).isNull()
    }

    /** Editor de tags: a música já está na biblioteca e ganha letra, sem e com tempos. */
    @Test fun editedTag_showsTheNewLyrics() = runBlocking {
        val track = insert("letra-editada", null)
        assertThat(device.find(track)).isNull()
        for (text in listOf("Olá\nmar", "[00:01.00]Olá\n[00:02.00]mar")) {
            context.contentResolver.openOutputStream(inserted.last(), "wt")!!.use { it.write(TestAudio.mp3("letra-editada", "X", "Letras", 1, null, lyrics = text)) }
            library.index(force = true)
            val now = library.tracks.first().first { it.title == "letra-editada" }
            assertThat(now.id).isEqualTo(track.id)
            val found = device.find(now)
            assertThat(found).isEqualTo(Lyrics.parse(text))
            assertThat(found!!.synced).isEqualTo(text.startsWith("["))
        }
    }

    @Test fun lrcNextToTheSong_winsOverEmbedded() = runBlocking {
        val track = insert("letra-arquivo", "gravada")
        // Quem põe o arquivo ali é o shell, como faria um gerenciador de arquivos: o app não é o dono.
        putAsShell("[00:01.00]Olá\n[00:02.00]mar")
        var found: Lyrics? = null
        for (attempt in 1..20) { found = device.find(track); if (found?.synced == true) break; delay(500) }
        val state = "${track.volume} ${track.relativePath} ${track.fileName}\n" + shell("ls -la ${LRC.substringBeforeLast('/')}/") +
            shell("content query --uri content://media/external/file --projection _display_name:relative_path:mime_type:media_type:is_pending:owner_package_name:volume_name")
                .lines().filter { "letra" in it }.joinToString("\n")
        assertWithMessage(state).that(found).isEqualTo(Lyrics.parse("[00:01.00]Olá\n[00:02.00]mar"))
    }

    /** Temporário: um pedido real ao serviço, para conferir a conexão. */
    @Test fun temp_realService() = runBlocking {
        val r = online.find("Queen - Bohemian Rhapsody (Official Video)", null, 354_000)
        assertThat(r).isInstanceOf(OnlineResult.Found::class.java)
        assertThat((r as OnlineResult.Found).lyrics.synced).isTrue()
    }

    private companion object {
        const val LRC = "/sdcard/Music/MPF1Test/letra-arquivo.lrc"
    }
}
