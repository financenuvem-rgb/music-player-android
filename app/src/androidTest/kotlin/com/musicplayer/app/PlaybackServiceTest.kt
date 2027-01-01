package com.musicplayer.app

import android.app.NotificationManager
import android.content.ComponentName
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.audio.EqualizerController
import com.musicplayer.core.audio.fx.AudioFxState
import com.musicplayer.core.model.EqDefaults
import com.musicplayer.core.model.EqEngineType
import com.musicplayer.core.playback.PlaybackService
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Serviço mínimo no emulador: toca, publica notificação de mídia (a mesma sessão alimenta a tela
 * bloqueada), continua sem a Activity, e os dois motores de EQ se ligam ao pipeline.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PlaybackServiceTest {
    @get:Rule val hilt = HiltAndroidRule(this)

    @Inject lateinit var equalizer: EqualizerController

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var controller: MediaController

    @Before fun setUp() = runBlocking {
        hilt.inject()
        withContext(Dispatchers.Main) {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            controller = MediaController.Builder(context, token).buildAsync().await()
        }
    }

    @After fun tearDown() = runBlocking {
        withContext(Dispatchers.Main) {
            controller.stop()
            controller.release()
        }
    }

    private suspend fun <T> main(block: () -> T): T = withContext(Dispatchers.Main) { block() }

    private suspend fun playTestTone() {
        val file = TestAudio.cacheFile(context, "tom-f1.wav", seconds = 20)
        main {
            controller.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file)))
            controller.prepare()
            controller.play()
        }
        withTimeout(15_000) { while (!main { controller.isPlaying }) delay(100) }
    }

    @Test fun plays_inBackground_withMediaNotification() = runBlocking {
        // Abre e fecha a Activity: a reprodução continua só com o serviço.
        ActivityScenario.launch(MainActivity::class.java).use { playTestTone() }
        delay(1_500)
        assertThat(main { controller.isPlaying }).isTrue()
        assertThat(main { controller.playbackState }).isEqualTo(Player.STATE_READY)

        val nm = context.getSystemService(NotificationManager::class.java)
        val active = withTimeout(10_000) {
            var list = nm.activeNotifications.toList()
            while (list.isEmpty()) { delay(200); list = nm.activeNotifications.toList() }
            list
        }
        assertThat(active.any { it.notification.extras.containsKey("android.mediaSession") }).isTrue()
        // Tocar na notificação precisa abrir o app.
        assertThat(active.first { it.notification.extras.containsKey("android.mediaSession") }.notification.contentIntent).isNotNull()

        main { controller.pause() }
        delay(300)
        assertThat(main { controller.isPlaying }).isFalse()
    }

    @Test fun customEq_processesAudio_whileSelected() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            playTestTone()
            equalizer.select(EqEngineType.CUSTOM, EqDefaults.SYSTEM_PRESETS.first { it.name == "rock" })
            equalizer.customProcessor.resetStats()
            delay(2_000)
            val frames = equalizer.customProcessor.processedFrames
            println("MP-Probe emulador: EQ próprio processou $frames frames em 2 s, ${equalizer.customProcessor.processingNanos / 1000} µs de CPU")
            assertThat(frames).isGreaterThan(0L)
            equalizer.select(EqEngineType.OFF)
        }
    }

    @Test fun audioFx_attachesOrReportsUnavailable_withoutCrash() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            playTestTone()
            equalizer.select(EqEngineType.AUDIOFX, EqDefaults.SYSTEM_PRESETS.first { it.name == "bass" })
            when (val fx = equalizer.status.value.audioFx) {
                is AudioFxState.Ready -> {
                    println("MP-Probe emulador: audiofx ${fx.capabilities} aplicado=${fx.appliedDb} lido=${fx.readBackDb}")
                    assertThat(fx.readBackDb).hasSize(fx.capabilities.bandCentersHz.size)
                    // O efeito do aparelho pode arredondar o nível (no emulador API 26: passos de 1 dB). Diferença > 1 dB = falha.
                    fx.appliedDb.zip(fx.readBackDb).forEach { (a, r) -> assertThat(r.toDouble()).isWithin(1.0).of(a.toDouble()) }
                }
                is AudioFxState.Unavailable -> println("MP-Probe emulador: audiofx indisponível: ${fx.reason}")
                AudioFxState.Detached -> error("audiofx deveria ter sido avaliado com sessão de áudio ativa")
            }
            assertThat(main { controller.isPlaying }).isTrue()
            equalizer.select(EqEngineType.OFF)
        }
    }
}
