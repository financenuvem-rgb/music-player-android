package com.musicplayer.app

import android.Manifest
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.browse.MediaBrowser as PlatformBrowser
import android.media.session.MediaController as PlatformController
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.data.UserDataRepository
import com.musicplayer.core.playback.PlaybackService
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** O que o Android Auto recebe: abas, listas, capas, fila, voz e botões. O desenho na central só se vê no carro. */
@OptIn(UnstableApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class CarTest {
    private val hilt = HiltAndroidRule(this)
    private val permissions: GrantPermissionRule = if (Build.VERSION.SDK_INT >= 33) {
        GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        GrantPermissionRule.grant(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(hilt).around(permissions)

    @Inject lateinit var library: LibraryRepository
    @Inject lateinit var userData: UserDataRepository

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val service = ComponentName(context, PlaybackService::class.java)
    private val inserted = mutableListOf<android.net.Uri>()
    private val titles = listOf("Partida F4", "Estrada F4", "Chegada F4")
    private lateinit var browser: MediaBrowser

    @Before fun setUp() = runBlocking {
        hilt.inject()
        val cover = ByteArrayOutputStream().also {
            Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.compress(Bitmap.CompressFormat.JPEG, 90, it)
        }.toByteArray()
        titles.forEachIndexed { i, t ->
            inserted += TestAudio.insertIntoMediaStore(context, "$t.mp3", mime = "audio/mpeg", bytes = TestAudio.mp3(t, ARTIST, ALBUM, i + 1, cover))
        }
        library.index(force = true)
        browser = main { MediaBrowser.Builder(context, SessionToken(context, service)).buildAsync() }.await()
    }

    @After fun tearDown() = runBlocking {
        main { browser.stop(); browser.clearMediaItems(); browser.release() }
        inserted.forEach { TestAudio.delete(context, it) }
    }

    private suspend fun <T> main(block: suspend () -> T): T = withContext(Dispatchers.Main) { block() }

    private suspend fun children(id: String): List<MediaItem> =
        main { browser.getChildren(id, 0, 500, null).await() }.value ?: error("sem conteúdo em $id")

    private suspend fun waitFor(what: String, condition: () -> Boolean) = try {
        withTimeout(15_000) { while (!main { condition() }) delay(100) }
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
        throw AssertionError("tempo esgotado: $what", e)
    }

    private suspend fun album() = children("tab:albums").single { it.mediaMetadata.title == ALBUM }

    @Test fun tabs_lists_andCovers() = runBlocking {
        val root = main { browser.getLibraryRoot(null).await() }.value!!
        assertThat(children(root.mediaId).map { it.mediaMetadata.title.toString() }).containsExactly("Início", "Listas", "Álbuns", "Artistas").inOrder()
        assertThat(children("tab:home").map { it.mediaId }).containsAtLeast("shuffle_all", "songs", "folders")
        assertThat(children("tab:artists").map { it.mediaMetadata.title }).contains(ARTIST)
        assertThat(children("folders")).isNotEmpty()

        val tracks = children(album().mediaId)
        assertThat(tracks.map { it.mediaMetadata.title }).containsExactlyElementsIn(titles).inOrder()
        val cover = context.contentResolver.openInputStream(tracks.first().mediaMetadata.artworkUri!!)!!.use(BitmapFactory::decodeStream)
        assertThat(cover.width).isEqualTo(640)
        assertThat(Color.red(cover.getPixel(300, 300))).isGreaterThan(200)
    }

    @Test fun song_playsItsWholeList_andVoiceFindsArtist() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val second = children(album().mediaId)[1]
            main { browser.setMediaItem(MediaItem.Builder().setMediaId(second.mediaId).build()); browser.prepare(); browser.play() }
            waitFor("fila do álbum") { browser.isPlaying && browser.mediaItemCount == 3 }
            assertThat(main { browser.currentMediaItemIndex }).isEqualTo(1)
            assertThat(main { browser.mediaMetadata.title.toString() }).isEqualTo(titles[1])

            val spoken = MediaItem.RequestMetadata.Builder().setSearchQuery(ARTIST.lowercase()).build()
            main { browser.setMediaItem(MediaItem.Builder().setRequestMetadata(spoken).build()); browser.prepare(); browser.play() }
            waitFor("fila do artista") { browser.isPlaying && browser.mediaItemCount == 3 && browser.mediaMetadata.artist == ARTIST }
        }
    }

    /**
     * O Android Auto não usa as classes do Media3. Aqui entra o navegador da própria plataforma, que só
     * identifica quem pede a partir do Android 9; antes disso o Media3 atende apenas a versão compat dele.
     */
    @Test fun platformBrowser_seesTabs_queue_andButtons() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 28)
        ActivityScenario.launch(MainActivity::class.java).use {
            val connected = CompletableDeferred<Boolean>()
            val platform = main {
                PlatformBrowser(context, service, object : PlatformBrowser.ConnectionCallback() {
                    override fun onConnected() { connected.complete(true) }
                    override fun onConnectionFailed() { connected.complete(false) }
                }, null).apply { connect() }
            }
            try {
                assertThat(withTimeout(15_000) { connected.await() }).isTrue()
                val tabs = platformChildren(platform, main { platform.root })
                assertThat(tabs).hasSize(4)
                assertThat(tabs.all { it.isBrowsable && it.description.iconUri != null }).isTrue()
                val albumId = platformChildren(platform, "tab:albums").single { it.description.title == ALBUM }.mediaId!!
                val song = platformChildren(platform, albumId).first()

                val controller = main { PlatformController(context, platform.sessionToken) }
                controller.transportControls.playFromMediaId(song.mediaId, null)
                waitFor("fila na sessão") { controller.queue?.size == 3 && browser.isPlaying }
                waitFor("três botões") { controller.playbackState?.customActions?.size == 3 }

                val id = library.search(titles[0]).single().id
                controller.transportControls.sendCustomAction("com.musicplayer.FAVORITE", null)
                withTimeout(15_000) { userData.isFavorite(id).first { it } }
                controller.transportControls.sendCustomAction("com.musicplayer.SHUFFLE", null)
                waitFor("aleatório ligado") { browser.shuffleModeEnabled }
                main { browser.shuffleModeEnabled = false }
                userData.toggleFavorite(id)
            } finally {
                main { platform.disconnect() }
            }
        }
    }

    private suspend fun platformChildren(browser: PlatformBrowser, id: String): List<PlatformBrowser.MediaItem> {
        val result = CompletableDeferred<List<PlatformBrowser.MediaItem>>()
        main {
            browser.subscribe(id, object : PlatformBrowser.SubscriptionCallback() {
                override fun onChildrenLoaded(parentId: String, children: MutableList<PlatformBrowser.MediaItem>) { result.complete(children) }
                override fun onError(parentId: String) { result.completeExceptionally(AssertionError("erro em $parentId")) }
            })
        }
        return withTimeout(15_000) { result.await() }
    }

    private companion object {
        const val ARTIST = "Trio do Carro F4"
        const val ALBUM = "Viagem F4"
    }
}
