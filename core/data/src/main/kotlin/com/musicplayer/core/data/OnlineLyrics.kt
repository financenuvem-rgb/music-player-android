package com.musicplayer.core.data

import com.musicplayer.core.common.IoDispatcher
import com.musicplayer.core.common.TextNormalizer
import com.musicplayer.core.model.Lyrics
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/** O que sai do aparelho: só título, artista e duração. */
internal data class LyricsQuery(val title: String, val artist: String, val seconds: Int) {
    companion object {
        private val NOISE = Regex(
            """\s*[(\[][^)\]]*\b(official|oficial|video|vídeo|videoclipe|clipe|audio|áudio|lyrics?|letra|legendado|hd|hq|4k|visualizer|remaster(ed)?|feat|ft|part)\b[^)\]]*[)\]]""",
            RegexOption.IGNORE_CASE,
        )
        private val GUEST = Regex("""\s+(feat|ft|part)\.?\s.*$""", RegexOption.IGNORE_CASE)
        private val CHANNEL = Regex("""(\s+-\s+topic|\s*vevo)$""", RegexOption.IGNORE_CASE)

        fun cleanTitle(title: String) = title.replace('_', ' ').replace(NOISE, "").replace(GUEST, "").trim()

        /** Músicas baixadas costumam vir como "Artista - Título (Clipe Oficial)". Sem artista não há busca: viria letra de outra música. */
        fun of(title: String, artist: String?, durationMs: Long): LyricsQuery? {
            val parts = title.replace('_', ' ').split(" - ", limit = 2)
            val singer = (artist ?: parts[0].takeIf { parts.size == 2 })?.replace(CHANNEL, "")?.replace(GUEST, "")?.trim()
            if (singer.isNullOrEmpty()) return null
            val own = parts.size == 2 && TextNormalizer.normalize(parts[0].replace(GUEST, "")) == TextNormalizer.normalize(singer)
            val song = cleanTitle(if (own) parts[1] else title)
            return if (song.isEmpty() || durationMs <= 0) null else LyricsQuery(song, singer, ((durationMs + 500) / 1_000).toInt())
        }
    }
}

internal class HttpResult(val code: Int, val body: String, val retryAfterSec: Long? = null)

internal fun interface LyricsHttp {
    @Throws(IOException::class)
    fun get(url: String): HttpResult
}

sealed interface OnlineResult {
    data class Found(val lyrics: Lyrics) : OnlineResult
    data object NotFound : OnlineResult
    /** Sem internet ou serviço fora do ar. */
    data object Failed : OnlineResult
}

/** Busca no LRCLIB (https://lrclib.net), serviço gratuito e sem cadastro. Um pedido por vez, e respeita a espera que ele pedir. */
@Singleton
class OnlineLyrics internal constructor(private val http: LyricsHttp, private val io: CoroutineDispatcher, private val now: () -> Long) {
    @Inject constructor(@IoDispatcher io: CoroutineDispatcher) : this(LyricsHttp(::download), io, System::currentTimeMillis)

    private val mutex = Mutex()
    private var blockedUntil = 0L

    suspend fun find(title: String, artist: String?, durationMs: Long): OnlineResult {
        val query = LyricsQuery.of(title, artist, durationMs) ?: return OnlineResult.NotFound
        return mutex.withLock {
            withContext(io) {
                try {
                    search(query)
                } catch (_: IOException) {
                    OnlineResult.Failed
                } catch (_: IllegalArgumentException) { // resposta que não é JSON
                    OnlineResult.Failed
                }
            }
        }
    }

    /** Primeiro o pedido exato. Sem versão com tempos, procura outra da mesma música; em último caso fica o texto puro. */
    private suspend fun search(q: LyricsQuery): OnlineResult {
        val names = "track_name=${encode(q.title)}&artist_name=${encode(q.artist)}"
        val exact = request("get?$names&duration=${q.seconds}")?.let { it as? JsonObject ?: throw IOException("resposta inesperada") }
        lyrics(exact, "syncedLyrics")?.let { return OnlineResult.Found(it) }
        if (exact?.get("instrumental")?.jsonPrimitive?.booleanOrNull == true) return OnlineResult.NotFound
        delay(PAUSE_MS)
        val others = (request("search?$names")?.let { it as? JsonArray ?: throw IOException("resposta inesperada") }).orEmpty().filterIsInstance<JsonObject>().filter { same(q, it) }
        val best = others.sortedBy { distance(q, it) }.firstNotNullOfOrNull { lyrics(it, "syncedLyrics") }
            ?: lyrics(exact, "plainLyrics") ?: others.firstNotNullOfOrNull { lyrics(it, "plainLyrics") }
        return best?.let { OnlineResult.Found(it) } ?: OnlineResult.NotFound
    }

    private fun request(path: String): JsonElement? {
        if (now() < blockedUntil) throw IOException("aguardando o serviço")
        val r = http.get(BASE + path)
        return when (r.code) {
            200 -> Json.parseToJsonElement(r.body)
            404 -> null
            else -> {
                if (r.code == 429 || r.code == 503) blockedUntil = now() + (r.retryAfterSec ?: 60) * 1_300
                throw IOException("HTTP ${r.code}")
            }
        }
    }

    private fun lyrics(o: JsonObject?, key: String): Lyrics? = o?.text(key)?.let(Lyrics::parse)?.takeIf { l -> l.lines.any { it.text.isNotBlank() } }
    private fun distance(q: LyricsQuery, o: JsonObject) = abs((o["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0) - q.seconds)

    private fun same(q: LyricsQuery, o: JsonObject): Boolean {
        if (distance(q, o) > MAX_DIFFERENCE_SEC) return false
        val artist = TextNormalizer.normalize(o.text("artistName"))
        val wanted = TextNormalizer.normalize(q.artist)
        return artist.isNotEmpty() && (artist in wanted || wanted in artist) &&
            TextNormalizer.normalize(LyricsQuery.cleanTitle(o.text("trackName").orEmpty())) == TextNormalizer.normalize(q.title)
    }

    private fun JsonObject.text(key: String) = get(key)?.jsonPrimitive?.contentOrNull
    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8")

    private companion object {
        const val BASE = "https://lrclib.net/api/"
        const val PAUSE_MS = 300L
        /** Outra gravação da música tem outros tempos. */
        const val MAX_DIFFERENCE_SEC = 3.0
        const val TIMEOUT_MS = 10_000
        const val MAX_BODY = 1 shl 20

        fun download(url: String): HttpResult {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = TIMEOUT_MS
                c.readTimeout = TIMEOUT_MS
                c.setRequestProperty("User-Agent", "MusicPlayerAndroid/0.6")
                c.setRequestProperty("Accept", "application/json")
                val code = c.responseCode
                val body = if (code != 200) "" else c.inputStream.bufferedReader().use { r ->
                    val out = StringBuilder()
                    val chunk = CharArray(8 * 1024)
                    while (true) {
                        val n = r.read(chunk)
                        if (n < 0) break
                        out.appendRange(chunk, 0, n)
                        if (out.length > MAX_BODY) throw IOException("resposta grande demais")
                    }
                    out.toString()
                }
                return HttpResult(code, body, c.getHeaderField("Retry-After")?.toLongOrNull())
            } finally {
                c.disconnect()
            }
        }
    }
}
