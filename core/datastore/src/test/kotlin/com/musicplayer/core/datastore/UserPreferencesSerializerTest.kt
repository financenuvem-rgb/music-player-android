package com.musicplayer.core.datastore

import androidx.datastore.core.CorruptionException
import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.model.EqEngineType
import com.musicplayer.core.model.ShakeAction
import com.musicplayer.core.model.ThemeMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertThrows
import org.junit.Test

class UserPreferencesSerializerTest {
    private val serializer = UserPreferencesSerializer()

    private suspend fun read(text: String) = serializer.readFrom(ByteArrayInputStream(text.encodeToByteArray()))

    @Test fun roundTrip() = runTest {
        val prefs = UserPreferences(themeMode = ThemeMode.DARK, eqEngine = EqEngineType.CUSTOM, lastIndexedVersion = "v")
        val out = ByteArrayOutputStream()
        serializer.writeTo(prefs, out)
        assertThat(read(out.toString(Charsets.UTF_8.name()))).isEqualTo(prefs)
    }

    @Test fun emptyFile_givesDefaults() = runTest {
        assertThat(read("")).isEqualTo(UserPreferences())
    }

    @Test fun missingFields_getDefaults_andUnknownKeysAreIgnored() = runTest {
        val prefs = read("""{"schemaVersion":1,"themeMode":"LIGHT","campoDeVersaoFutura":42}""")
        assertThat(prefs.themeMode).isEqualTo(ThemeMode.LIGHT)
        assertThat(prefs.minTrackDurationMs).isEqualTo(30_000)
        assertThat(prefs.eqEngine).isEqualTo(EqEngineType.OFF)
    }

    @Test fun v1File_keepsValues_andGainsF2Defaults() = runTest {
        val prefs = read("""{"schemaVersion":1,"themeMode":"DARK","eqEngine":"CUSTOM","lastIndexedGeneration":7}""")
        assertThat(prefs).isEqualTo(
            UserPreferences(themeMode = ThemeMode.DARK, eqEngine = EqEngineType.CUSTOM, lastIndexedGeneration = 7),
        )
        assertThat(prefs.schemaVersion).isEqualTo(4)
    }

    @Test fun v2File_keepsValues_andShakeStartsOff() = runTest {
        val prefs = read("""{"schemaVersion":2,"themeMode":"DARK","albumsAsGrid":false}""")
        assertThat(prefs).isEqualTo(UserPreferences(themeMode = ThemeMode.DARK, albumsAsGrid = false, shakeAction = ShakeAction.OFF))
    }

    @Test fun v3File_keepsValues_andOnlineLyricsStartOn() = runTest {
        assertThat(read("""{"schemaVersion":3,"shakeAction":"NEXT"}""")).isEqualTo(UserPreferences(shakeAction = ShakeAction.NEXT, onlineLyrics = true))
    }

    @Test fun unknownEnumValue_fallsBackToDefault() = runTest {
        assertThat(read("""{"themeMode":"NEON"}""").themeMode).isEqualTo(ThemeMode.SYSTEM)
    }

    @Test fun garbage_throwsCorruption() = runTest {
        assertThrows(CorruptionException::class.java) { kotlinx.coroutines.runBlocking { read("{não é json") } }
    }

    @Test fun missingMigrationStep_isCorruption_notCrash() = runTest {
        // Arquivo gravado por versão anterior sem passo registrado: tratado como corrupção (volta ao padrão).
        assertThrows(CorruptionException::class.java) {
            kotlinx.coroutines.runBlocking { UserPreferencesSerializer(PreferencesMigrations(emptyMap())).readFrom(ByteArrayInputStream("""{"schemaVersion":0}""".encodeToByteArray())) }
        }
    }

    @Test fun migrationsRunInOrder() {
        val migrations = PreferencesMigrations(
            mapOf(
                1 to { o -> buildJsonObject { o.forEach { (k, v) -> put(k, v) }; put("a", JsonPrimitive(1)) } },
                2 to { o -> buildJsonObject { o.forEach { (k, v) -> if (k != "a") put(k, v) }; put("b", (o["a"] as JsonPrimitive).content.toInt() + 1) } },
            ),
        )
        val result = migrations.migrate(buildJsonObject { put("schemaVersion", 1) }, from = 1, to = 3)
        assertThat(result.jsonObject.keys).containsExactly("schemaVersion", "b")
        assertThat((result["b"] as JsonPrimitive).content).isEqualTo("2")
    }
}
