package com.musicplayer.core.data

import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.model.Lyrics
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test

class OnlineLyricsTest {
    private val asked = mutableListOf<String>()
    private var clock = 0L

    private fun service(answer: (String) -> HttpResult) = OnlineLyrics({ url -> asked += url; answer(url) }, Dispatchers.Unconfined) { clock }
    private fun item(title: String, artist: String, seconds: Double, synced: String?, plain: String? = "texto", instrumental: Boolean = false): String {
        fun q(s: String?) = s?.let { "\"" + it.replace("\n", "\\n") + "\"" } ?: "null"
        return """{"id":1,"trackName":${q(title)},"artistName":${q(artist)},"albumName":null,"duration":$seconds,"instrumental":$instrumental,"plainLyrics":${q(plain)},"syncedLyrics":${q(synced)}}"""
    }

    @Test fun query_cleansDownloadedNames() {
        assertThat(LyricsQuery.of("Nina Alves - Água Viva (Clipe Oficial) [HD]", null, 200_400)).isEqualTo(LyricsQuery("Água Viva", "Nina Alves", 200))
        assertThat(LyricsQuery.of("Nina Alves - Barco", "Nina AlvesVEVO", 1_000)).isEqualTo(LyricsQuery("Barco", "Nina Alves", 1))
        assertThat(LyricsQuery.of("Barco feat. Zeca", "Nina Alves - Topic", 1_000)).isEqualTo(LyricsQuery("Barco", "Nina Alves", 1))
        assertThat(LyricsQuery.of("Barco (Ao Vivo)", "Nina", 1_000)!!.title).isEqualTo("Barco (Ao Vivo)")
        assertThat(LyricsQuery.of("Faixa 01", null, 1_000)).isNull()
    }

    @Test fun exactMatch_sendsOnlyTitleArtistAndDuration() = runBlocking<Unit> {
        val s = service { HttpResult(200, item("Água", "Nina", 200.0, "[00:01.00]a")) }
        assertThat(s.find("Água", "Nina", 200_000)).isEqualTo(OnlineResult.Found(Lyrics.parse("[00:01]a")))
        assertThat(asked).containsExactly("https://lrclib.net/api/get?track_name=%C3%81gua&artist_name=Nina&duration=200")
    }

    @Test fun search_picksTheSameSongOnly() = runBlocking<Unit> {
        val list = listOf(
            item("Barco", "Outro", 200.0, "[00:01]outro artista"), item("Barco", "Nina Alves", 240.0, "[00:01]ao vivo"),
            item("Barco Novo", "Nina Alves", 200.0, "[00:01]outra"), item("Barco (Official Video)", "Nina Alves", 202.0, "[00:01]certa"),
        ).joinToString(",", "[", "]")
        val s = service { if ("/get?" in it) HttpResult(404, "") else HttpResult(200, list) }
        assertThat(s.find("Barco", "nina alves", 200_000)).isEqualTo(OnlineResult.Found(Lyrics.parse("[00:01]certa")))
        assertThat(s.find("Barco", "nina alves", 400_000)).isEqualTo(OnlineResult.NotFound)
    }

    @Test fun plainText_isTheLastResort_andInstrumentalHasNone() = runBlocking<Unit> {
        assertThat(service { HttpResult(200, if ("/get?" in it) item("A", "B", 9.0, null, "só texto") else "[]") }.find("A", "B", 9_000)).isEqualTo(OnlineResult.Found(Lyrics.parse("só texto")))
        assertThat(service { HttpResult(200, item("A", "B", 9.0, null, null, instrumental = true)) }.find("A", "B", 9_000)).isEqualTo(OnlineResult.NotFound)
    }

    @Test fun failures_andRetryAfter() = runBlocking<Unit> {
        assertThat(service { throw IOException() }.find("A", "B", 9_000)).isEqualTo(OnlineResult.Failed)
        assertThat(service { HttpResult(200, "<html>") }.find("A", "B", 9_000)).isEqualTo(OnlineResult.Failed)
        asked.clear()
        var code = 429
        val s = service { HttpResult(code, item("A", "B", 9.0, "[00:01]a"), retryAfterSec = 10) }
        assertThat(s.find("A", "B", 9_000)).isEqualTo(OnlineResult.Failed)
        code = 200
        assertThat(s.find("A", "B", 9_000)).isEqualTo(OnlineResult.Failed)
        assertThat(asked).hasSize(1)
        clock = 13_001
        assertThat(s.find("A", "B", 9_000)).isInstanceOf(OnlineResult.Found::class.java)
    }
}
