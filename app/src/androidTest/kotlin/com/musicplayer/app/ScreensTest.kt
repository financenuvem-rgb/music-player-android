package com.musicplayer.app

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.datastore.PreferencesRepository
import com.musicplayer.core.model.PlayerLayout
import com.musicplayer.core.model.ThemeMode
import com.musicplayer.core.playback.PlaybackConnection
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Percurso das telas da F2 com músicas reais no MediaStore do emulador. Salva capturas em [SHOTS]. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ScreensTest {
    private val hilt = HiltAndroidRule(this)
    private val permissions: GrantPermissionRule = if (Build.VERSION.SDK_INT >= 33) {
        GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        GrantPermissionRule.grant(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
    private val compose: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity> = createAndroidComposeRule()

    /** Músicas entram antes de a Activity abrir. */
    private val library = object : org.junit.rules.ExternalResource() {
        override fun before() = runBlocking {
            putFolderCover()
            titles.forEach { inserted += TestAudio.insertIntoMediaStore(context, "$it.wav") }
        }
        override fun after() { shell("rm -f $FOLDER_COVER"); inserted.forEach { TestAudio.delete(context, it) } }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(hilt).around(permissions).around(library).around(compose)

    @Inject lateinit var repository: LibraryRepository
    @Inject lateinit var playback: PlaybackConnection
    @Inject lateinit var preferences: PreferencesRepository

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val inserted = mutableListOf<android.net.Uri>()
    private val titles = listOf("Água Viva F2", "Barco F2", "Canoa F2", "Duna F2")

    @Before fun setUp() {
        hilt.inject()
        runBlocking { repository.index(force = true) }
    }

    @After fun tearDown() {
        instrumentation.runOnMainSync { playback.clearUpcoming(); if (playback.state.value.isPlaying) playback.togglePlayPause() }
        runBlocking { preferences.setThemeMode(ThemeMode.SYSTEM); preferences.setPlayerLayout(PlayerLayout.CLASSIC) }
    }

    private fun waitText(text: String) = compose.waitUntil(20_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    private fun click(text: String) { waitText(text); compose.onAllNodesWithText(text).onFirst().performClick(); compose.waitForIdle() }

    private fun shot(name: String) {
        compose.waitForIdle()
        shell("mkdir -p $SHOTS")
        shell("screencap -p $SHOTS/${Build.VERSION.SDK_INT}-$name.png")
    }

    private fun shell(cmd: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }
    }

    /** O sistema usa a imagem da pasta como capa quando a música não traz uma (Android 10+). */
    private fun putFolderCover() {
        val bitmap = android.graphics.Bitmap.createBitmap(600, 600, android.graphics.Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        android.graphics.Canvas(bitmap).apply {
            drawColor(0xFF123A5E.toInt())
            paint.color = 0xFFF2A65A.toInt(); drawCircle(400f, 220f, 130f, paint)
            paint.color = 0xFF0B2338.toInt(); drawRect(0f, 420f, 600f, 600f, paint)
        }
        val file = java.io.File(context.getExternalFilesDir(null), "capa.jpg")
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        shell("mkdir -p ${FOLDER_COVER.substringBeforeLast('/')}")
        shell("cp ${file.absolutePath} $FOLDER_COVER")
    }

    @Test fun browse_play_queue_andSearch() {
        click("Biblioteca")
        waitText(titles[0])
        shot("biblioteca")

        click(titles[0])
        compose.waitUntil(20_000) { playback.state.value.isPlaying }
        assertThat(playback.state.value.title).isEqualTo(titles[0])

        click("Início")
        waitText("Adicionadas recentemente")
        shot("inicio")

        // Mini-player abre o player; favorito e fila.
        compose.onAllNodesWithText(titles[0]).onLast().performClick()
        compose.onNodeWithContentDescription("Favorito").performClick()
        compose.onNodeWithText("Timer").assertIsDisplayed()
        shot("player")
        click("Fila")
        waitText("A seguir")
        assertThat(playback.upcoming.value.size).isAtLeast(3)
        shot("fila")
        val before = playback.upcoming.value.map { it.key }
        instrumentation.runOnMainSync { playback.moveInQueue(playback.upcoming.value[0].index, playback.upcoming.value[1].index) }
        compose.waitUntil(10_000) { playback.upcoming.value.take(2).map { it.key } == listOf(before[1], before[0]) }
        click("Limpar próximas")
        compose.waitUntil(10_000) { playback.upcoming.value.isEmpty() }
        waitText("Nada na sequência.")
        compose.onNodeWithContentDescription("Voltar ao player").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Fechar player").performClick()
        compose.waitForIdle()

        click("Busca")
        compose.onNodeWithContentDescription("Título, artista, álbum ou compositor").performTextInput("agua viva")
        // O título já aparece no mini-player; o segundo é o resultado da busca.
        compose.waitUntil(10_000) { compose.onAllNodesWithText(titles[0]).fetchSemanticsNodes().size >= 2 }
        shot("busca")
    }

    @Test fun album_settings_darkTheme_andImmersivePlayer() {
        click("Biblioteca")
        click("Álbuns")
        waitText("MPF1Test")
        shot("albuns")
        click("MPF1Test")
        waitText("Tocar")
        shot("album")
        compose.onNodeWithText("Tocar").performScrollTo().performClick()
        compose.waitUntil(20_000) { playback.state.value.isPlaying }
        // Sem número de faixa, a ordem é alfabética e ignora acento.
        compose.waitUntil(5_000) { playback.state.value.title == titles[0] }

        click("Ajustes")
        click("Escuro")
        click("Imersivo")
        shot("ajustes-escuro")
        click("Início")
        shot("inicio-escuro")
        compose.onNodeWithContentDescription("Próxima").assertIsDisplayed()
        click(playback.state.value.title!!)
        compose.onNodeWithContentDescription("Progresso da faixa").assertIsDisplayed()
        shot("player-imersivo")
        click("Timer")
        click("15 min")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("14:", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shot("player-timer")
    }

    private companion object {
        const val FOLDER_COVER = "/sdcard/Music/MPF1Test/albumart.jpg"
        const val SHOTS = "/data/local/tmp/mp-telas"
    }
}
