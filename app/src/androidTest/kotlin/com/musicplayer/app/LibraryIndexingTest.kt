package com.musicplayer.app

import android.Manifest
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.data.LibraryRepository
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * Indexação real pelo MediaStore do emulador (API 26 e 35 no CI): inserção, busca sem acentos,
 * pasta ignorada e aviso de mudança. Medições de desempenho reais são feitas no R1 (roteiro).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LibraryIndexingTest {
    private val hilt = HiltAndroidRule(this)
    private val permissions: GrantPermissionRule = if (Build.VERSION.SDK_INT >= 33) {
        GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        GrantPermissionRule.grant(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(hilt).around(permissions)

    @Inject lateinit var library: LibraryRepository

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val inserted = mutableListOf<android.net.Uri>()

    @Before fun setUp() = hilt.inject()

    @After fun tearDown() {
        inserted.forEach { TestAudio.delete(context, it) }
    }

    @Test fun insertedTrack_isIndexed_andFoundWithoutAccents() = runBlocking {
        inserted += TestAudio.insertIntoMediaStore(context, "Canção Teste F1.wav")
        val result = library.index(force = true)
        println("MP-Probe emulador: index total=${result.total} scanMs=${result.scanMs} writeMs=${result.writeMs}")
        val found = library.search("cancao teste")
        assertThat(found.map { it.title }).contains("Canção Teste F1")
        assertThat(library.search("CANÇÃO").map { it.title }).contains("Canção Teste F1")
    }

    @Test fun shortAudio_isIgnoredByMinimumDuration() = runBlocking {
        inserted += TestAudio.insertIntoMediaStore(context, "Audio Curto F1.wav", seconds = 5)
        library.index(force = true)
        assertThat(library.search("audio curto f1")).isEmpty()
    }

    @Test fun excludedFolder_disappears_andComesBack() = runBlocking {
        inserted += TestAudio.insertIntoMediaStore(context, "Pasta Ignorada F1.wav")
        library.index(force = true)
        val track = library.search("pasta ignorada f1").single()
        library.excludeFolder(track.volume, track.relativePath)
        assertThat(library.search("pasta ignorada f1")).isEmpty()
        library.includeFolder(track.volume, track.relativePath)
        assertThat(library.search("pasta ignorada f1")).hasSize(1)
    }

    @Test fun newFile_triggersChangeSignal() = runBlocking {
        val change = async { withTimeout(30_000) { library.mediaChanges().first() } }
        kotlinx.coroutines.delay(500)
        inserted += TestAudio.insertIntoMediaStore(context, "Nova Faixa F1.wav")
        change.await()
        library.index(force = false)
        assertThat(library.search("nova faixa f1")).hasSize(1)
    }
}
