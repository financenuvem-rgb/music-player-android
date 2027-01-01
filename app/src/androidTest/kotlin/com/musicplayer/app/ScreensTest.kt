package com.musicplayer.app

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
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
import com.musicplayer.app.trim.SoundExporter
import com.musicplayer.app.trim.TrimRange
import com.musicplayer.app.trim.WaveformReader
import com.musicplayer.app.ui.PhotoBackground
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.data.LyricsRepository
import com.musicplayer.core.data.UserDataRepository
import com.musicplayer.core.datastore.PreferencesRepository
import com.musicplayer.core.model.PlayerLayout
import com.musicplayer.core.model.ShakeAction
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
    @Inject lateinit var lyrics: LyricsRepository
    @Inject lateinit var playback: PlaybackConnection
    @Inject lateinit var preferences: PreferencesRepository
    @Inject lateinit var background: PhotoBackground
    @Inject lateinit var exporter: SoundExporter

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val inserted = mutableListOf<android.net.Uri>()
    private val titles = listOf("Água Viva F2", "Barco F2", "Canoa F2", "Duna F2")

    @Before fun setUp() {
        hilt.inject()
        // Os testes não consultam o serviço de letras.
        runBlocking { preferences.setOnlineLyrics(false); repository.index(force = true) }
    }

    @After fun tearDown() {
        instrumentation.runOnMainSync { playback.clearUpcoming(); if (playback.state.value.isPlaying) playback.togglePlayPause() }
        runBlocking { userData.playlists.first().filterNot { it.isFavorites }.forEach { userData.deletePlaylist(it.id) } }
        runBlocking { preferences.setThemeMode(ThemeMode.SYSTEM); preferences.setPlayerLayout(PlayerLayout.CLASSIC); preferences.setShakeAction(ShakeAction.OFF); preferences.setOnlineLyrics(true); background.clear() }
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

    @Test fun photoBackground_andShakeSetting() {
        val file = java.io.File(context.cacheDir, "fundo-teste.jpg").apply { writeBytes(picture(0xFFEFD9B4.toInt(), 0xFFB0413E.toInt())) }
        assertThat(runBlocking { background.set(android.net.Uri.fromFile(file)) }).isTrue()
        click("Biblioteca")
        waitText(titles[0])
        shot("fundo-biblioteca")
        click("Ajustes")
        compose.onNodeWithText("Trocar foto").performScrollTo()
        shot("fundo-ajustes")
        click("Escuro")
        click("Início")
        shot("fundo-inicio-escuro")
        click("Ajustes")
        compose.onNodeWithText("Próxima").performScrollTo().performClick()
        compose.waitUntil(5_000) { runBlocking { preferences.current().shakeAction } == ShakeAction.NEXT }
        // Arquivo que não é imagem: a foto atual continua.
        file.writeText("não é foto")
        assertThat(runBlocking { background.set(android.net.Uri.fromFile(file)) }).isFalse()
        assertThat(background.photo.value).isNotNull()
        compose.onNodeWithText("Remover foto").performScrollTo().performClick()
        compose.waitUntil(5_000) { background.photo.value == null }
    }

    @Test fun lyrics_paste_mark_andFollow() {
        click("Biblioteca")
        click(titles[1])
        compose.waitUntil(20_000) { playback.state.value.isPlaying && playback.state.value.title == titles[1] }
        compose.onAllNodesWithText(titles[1]).onLast().performClick()
        compose.onNodeWithContentDescription("Letra").performClick()
        waitText("Esta música ainda não tem letra.")
        shot("letra-vazia")
        click("Colar letra")
        compose.onNodeWithText("Um verso por linha").performTextInput("[Refrão]\nO barco vai\nlevando o mar\n\nno fim da tarde")
        shot("letra-editar")
        click("Salvar")
        click("Marcar o tempo")
        waitPart("Verso 1 de 3")
        shot("letra-marcar")
        repeat(3) { Thread.sleep(1_000); compose.onNodeWithText("Marcar").performClick() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Marcar").fetchSemanticsNodes().isEmpty() }

        val id = playback.state.value.trackId!!
        compose.waitUntil(10_000) { runBlocking { lyrics.lyrics(id).first().lyrics?.synced == true } }
        val saved = runBlocking { lyrics.lyrics(id).first() }
        assertThat(saved.saved).isTrue()
        assertThat(saved.lyrics!!.lines.map { it.text }).containsExactly("[Refrão]", "O barco vai", "levando o mar", "", "no fim da tarde").inOrder()
        // A repetição usada durante a marcação volta ao que era.
        compose.waitUntil(5_000) { playback.state.value.repeatMode == com.musicplayer.core.model.RepeatMode.OFF }
        // O último verso é o atual; tocar no primeiro leva a música até ele.
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("no fim da tarde") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        shot("letra")
        compose.onNodeWithText("O barco vai").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("O barco vai") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun notificationTap_opensPlayer() {
        click("Biblioteca")
        click(titles[0])
        compose.waitUntil(20_000) { playback.state.value.isPlaying }
        assertThat(compose.onAllNodes(hasContentDescription("Fechar player")).fetchSemanticsNodes()).isEmpty()
        val tap = runBlocking(kotlinx.coroutines.Dispatchers.Main) { playback.connect().sessionActivity }
        tap!!.send()
        compose.waitUntil(20_000) { compose.onAllNodes(hasContentDescription("Fechar player")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun trim_exportsTheChosenRange_andReadsTheWave() = runBlocking {
        val track = repository.tracks.first().first { it.title == titles[1] }
        val out = java.io.File(context.cacheDir, "corte-teste.m4a")
        exporter.saveTo(track, TrimRange(5_000, 12_000, track.durationMs), android.net.Uri.fromFile(out))
        assertThat(durationOf { it.setDataSource(out.path) }.toDouble()).isWithin(200.0).of(7_000.0)

        // O seno de teste tem pico de 0,3 do início ao fim.
        var bars = FloatArray(0)
        WaveformReader.read(context, android.net.Uri.fromFile(TestAudio.cacheFile(context, "onda.wav", 12)), 12_000) { bars = it }
        assertThat(bars).hasLength(WaveformReader.BARS)
        for (b in bars) assertThat(b).isWithin(0.05f).of(0.3f)
    }

    @Test fun trim_screen_savesRingtone() {
        click("Biblioteca")
        waitText(titles[1])
        compose.onNodeWithContentDescription("Mais opções de ${titles[1]}").performClick()
        click("Cortar ou criar toque")
        waitText("Trecho de 0:30,0")
        compose.onNodeWithContentDescription("Fim: voltar um décimo de segundo").performScrollTo().performClick()
        waitText("Trecho de 0:29,9")
        shot("cortar")
        compose.onNodeWithText("Ouvir trecho").performScrollTo().performClick()
        waitText("Parar")
        compose.onNodeWithText("Parar").performClick()
        waitText("Ouvir trecho")
        if (Build.VERSION.SDK_INT < 29) return // ali o Android abre a própria tela de salvar
        compose.onNodeWithText("Salvar trecho").performScrollTo().performClick()
        waitText("Usar como toque do celular")
        shot("cortar-salvar")
        click("Salvar")
        compose.waitUntil(60_000) { compose.onAllNodesWithText("Cortar música").fetchSemanticsNodes().isEmpty() }
        val saved = context.contentResolver.query(
            android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf("_id", "relative_path"), "_display_name = ?", arrayOf("${titles[1]} (corte).m4a"), null,
        )!!.use { c ->
            assertThat(c.moveToFirst()).isTrue()
            assertThat(c.getString(1)).isEqualTo("Ringtones/")
            android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0))
        }
        inserted += saved
        assertThat(durationOf { it.setDataSource(context, saved) }.toDouble()).isWithin(200.0).of(29_900.0)
    }

    private fun durationOf(open: (android.media.MediaMetadataRetriever) -> Unit): Long {
        val r = android.media.MediaMetadataRetriever()
        try { open(r); return r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() } finally { r.release() }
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
