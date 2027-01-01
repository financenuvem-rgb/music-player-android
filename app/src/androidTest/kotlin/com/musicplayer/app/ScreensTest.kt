package com.musicplayer.app

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.data.UserDataRepository
import com.musicplayer.core.datastore.PreferencesRepository
import com.musicplayer.core.model.PlayerLayout
import com.musicplayer.core.model.ThemeMode
import com.musicplayer.core.playback.PlaybackConnection
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.flow.first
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
            val cover = picture(0xFF123A5E.toInt(), 0xFFF2A65A.toInt())
            titles.forEachIndexed { i, t ->
                inserted += TestAudio.insertIntoMediaStore(context, "$t.mp3", mime = "audio/mpeg", bytes = TestAudio.mp3(t, ARTIST, ALBUM, i + 1, cover.takeIf { i < 3 }))
            }
            // Foto na mesma pasta e áudio do WhatsApp: nenhum dos dois pode aparecer no app.
            putFolderPhoto()
            inserted += TestAudio.insertIntoMediaStore(
                context, "Ensaio.mp3", dir = "Music/WhatsApp Documents/", mime = "audio/mpeg",
                bytes = TestAudio.mp3(WHATSAPP, "Experia", "WhatsApp Documents", 1, null),
            )
        }
        override fun after() { shell("rm -f $FOLDER_PHOTO"); inserted.forEach { TestAudio.delete(context, it) } }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(hilt).around(permissions).around(library).around(compose)

    @Inject lateinit var repository: LibraryRepository
    @Inject lateinit var userData: UserDataRepository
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
        runBlocking { userData.playlists.first().filterNot { it.isFavorites }.forEach { userData.deletePlaylist(it.id) } }
        runBlocking { preferences.setThemeMode(ThemeMode.SYSTEM); preferences.setPlayerLayout(PlayerLayout.CLASSIC) }
    }

    private fun waitText(text: String) = compose.waitUntil(20_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    private fun click(text: String) { waitText(text); compose.onAllNodesWithText(text).onFirst().performClick(); compose.waitForIdle() }

    private fun waitPart(text: String) = compose.waitUntil(20_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun shot(name: String) {
        compose.waitForIdle()
        shell("mkdir -p $SHOTS")
        shell("screencap -p $SHOTS/${Build.VERSION.SDK_INT}-$name.png")
    }

    private fun shell(cmd: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }
    }

    private fun picture(background: Int, shape: Int): ByteArray {
        val bitmap = android.graphics.Bitmap.createBitmap(600, 600, android.graphics.Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        android.graphics.Canvas(bitmap).apply {
            drawColor(background)
            paint.color = shape; drawCircle(400f, 220f, 130f, paint)
            paint.color = 0xFF0B2338.toInt(); drawRect(0f, 420f, 600f, 600f, paint)
        }
        return java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    private fun putFolderPhoto() {
        val file = java.io.File(context.getExternalFilesDir(null), "foto.jpg").apply { writeBytes(picture(0xFFB00020.toInt(), 0xFF00FF00.toInt())) }
        shell("mkdir -p ${FOLDER_PHOTO.substringBeforeLast('/')}")
        shell("cp ${file.absolutePath} $FOLDER_PHOTO")
    }

    @Test fun whatsAppAudio_staysOut() = runBlocking {
        val tracks = repository.tracks.first()
        assertThat(tracks.map { it.title }).containsAtLeastElementsIn(titles)
        assertThat(tracks.map { it.title }).doesNotContain(WHATSAPP)
        assertThat(repository.albums.first().map { it.name }).doesNotContain("WhatsApp Documents")
    }

    @Test fun playlist_create_pick_reopen_play() {
        click("Listas")
        waitText("Favoritos")
        click("Nova lista")
        compose.onNodeWithText("Nome da lista").performTextInput(PLAYLIST)
        click("Criar")
        waitText("Esta lista está vazia.")
        click("Adicionar músicas")
        click(titles[2]); click(titles[0])
        shot("lista-escolha")
        click("Adicionar 2 músicas")
        waitPart("2 músicas ·")
        shot("lista")
        compose.onNodeWithText("Tocar").performScrollTo().performClick()
        compose.waitUntil(20_000) { playback.state.value.isPlaying && playback.state.value.title == titles[2] }
        assertThat(playback.upcoming.value).hasSize(1)

        // Pelo menu de uma música, em outra aba.
        click("Biblioteca")
        click("Músicas")
        compose.onNodeWithContentDescription("Mais opções de ${titles[1]}").performClick()
        click("Adicionar à lista")
        waitText(PLAYLIST)
        shot("lista-adicionar")
        click(PLAYLIST)
        click("Listas")
        waitPart("3 músicas ·")
        shot("listas")
        compose.onNodeWithContentDescription("Tocar $PLAYLIST").performClick()
        compose.waitUntil(20_000) { playback.state.value.title == titles[2] && playback.upcoming.value.size == 2 }
        click("Início")
        waitText("Minhas listas")
        compose.onNode(hasText(PLAYLIST)).performScrollTo().assertIsDisplayed()
        shot("inicio-listas")
    }

    @Test fun browse_play_queue_andSearch() {
        click("Biblioteca")
        waitText(titles[0])
        shot("biblioteca")

        click(titles[0])
        compose.waitUntil(20_000) { playback.state.value.isPlaying }
        assertThat(playback.state.value.title).isEqualTo(titles[0])

        click("Início")
        waitText("Minhas listas")
        shot("inicio")
        // Os atalhos contam as músicas do aparelho e abrem a lista certa.
        click("Novas")
        waitText("Tocar")
        shot("novas")
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(titles[3]))
        // O botão Voltar rolou com o cabeçalho; vale o voltar do sistema.
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        click("Pastas")
        waitText("MPF1Test")
        click("Início")
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Adicionadas recentemente"))

        // Mini-player abre o player; favorito e fila.
        compose.onAllNodesWithText(titles[0]).onLast().performClick()
        compose.onNodeWithContentDescription("Favorito").performClick()
        compose.onNodeWithContentDescription("Timer").assertIsDisplayed()
        shot("player")
        compose.onNodeWithContentDescription("Fila").performClick()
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
        waitText(ALBUM)
        shot("albuns")
        click(ALBUM)
        waitText("Tocar")
        shot("album")
        compose.onNodeWithText("Tocar").performScrollTo().performClick()
        compose.waitUntil(20_000) { playback.state.value.isPlaying }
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
        compose.onNodeWithContentDescription("Timer").performClick()
        click("15 min")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("14:", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shot("player-timer")
    }

    private companion object {
        const val FOLDER_PHOTO = "/sdcard/Music/MPF1Test/obra.jpg"
        const val ARTIST = "Nina Alves"
        const val ALBUM = "Maré Alta"
        const val WHATSAPP = "Ensaio da banda"
        const val PLAYLIST = "Viagem F2"
        const val SHOTS = "/data/local/tmp/mp-telas"
    }
}
