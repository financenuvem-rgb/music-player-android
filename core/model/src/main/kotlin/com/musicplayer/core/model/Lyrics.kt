package com.musicplayer.core.model

/** Verso da letra. [timeMs] nulo quando a letra ainda não tem tempo marcado. */
data class LyricLine(val timeMs: Long?, val text: String)

data class Lyrics(val lines: List<LyricLine>) {
    val synced: Boolean = lines.isNotEmpty() && lines.all { it.timeMs != null }

    /** Texto puro, para editar. */
    val text: String get() = lines.joinToString("\n") { it.text }

    /** Verso que está sendo cantado em [positionMs]; -1 antes do primeiro ou sem tempo marcado. */
    fun indexAt(positionMs: Long): Int = if (!synced) -1 else lines.indexOfLast { it.timeMs!! <= positionMs }

    /** Adianta (negativo) ou atrasa (positivo) a letra inteira. */
    fun shifted(deltaMs: Long) = Lyrics(lines.map { l -> l.copy(timeMs = l.timeMs?.let { (it + deltaMs).coerceAtLeast(0) }) })

    /** LRC quando há tempo marcado; senão, texto puro. */
    fun serialize(): String = if (!synced) text else lines.joinToString("\n") { "[${stamp(it.timeMs!!)}]${it.text}" }

    /**
     * Troca o texto e aproveita os tempos já marcados: versos iguais mantêm o seu, e os corrigidos entre eles herdam
     * o do verso antigo ou ficam espaçados por igual. Com menos da metade dos versos em comum é outra letra, sem tempos.
     */
    fun withText(newText: String): Lyrics {
        val new = parse(newText)
        if (!synced || new.synced) return new
        val pairs = common(lines.map { it.text.trim() }, new.lines.map { it.text.trim() })
        val sung = pairs.count { (_, n) -> isSung(new.lines[n].text) }
        if (sung == 0 || sung * 2 < new.lines.count { isSung(it.text) }) return new
        val times = LongArray(new.lines.size)
        var oldFrom = 0
        var newFrom = 0
        for ((o, n) in pairs + (lines.size to new.lines.size)) {
            val before = if (oldFrom == 0) 0L else lines[oldFrom - 1].timeMs!!
            val after = lines.getOrNull(o)?.timeMs ?: (lines.last().timeMs!! + LAST_GAP_MS)
            val gap = n - newFrom
            for (i in 0 until gap) {
                times[newFrom + i] = if (gap == o - oldFrom) lines[oldFrom + i].timeMs!! else before + (after - before) * (i + 1) / (gap + 1)
            }
            if (n < new.lines.size) times[n] = lines[o].timeMs!!
            oldFrom = o + 1
            newFrom = n + 1
        }
        return Lyrics(new.lines.mapIndexed { i, l -> l.copy(timeMs = times[i]) })
    }

    companion object {
        private const val LAST_GAP_MS = 4_000L
        private val STAMP = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
        private val WORD_STAMP = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")
        private val OFFSET = Regex("""^\[offset:\s*([+-]?\d{1,7})\s*]$""", RegexOption.IGNORE_CASE)

        /** Linha em branco ou só com marcação, como "[Refrão]", não é cantada e não pede toque. */
        fun isSung(line: String): Boolean = line.trim().let { it.isNotEmpty() && !(it.startsWith('[') && it.endsWith(']')) }

        /** Entende LRC (com várias marcas por linha, tempo por palavra e "offset") e texto puro. */
        fun parse(raw: String): Lyrics {
            val rows = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n').map { it.trim() }
            var offset = 0L
            val timed = ArrayList<LyricLine>()
            for (row in rows) {
                OFFSET.find(row)?.let { offset = it.groupValues[1].toLong() }
                val times = ArrayList<Long>()
                var at = 0
                while (true) {
                    val m = STAMP.matchAt(row, at) ?: break
                    times += millis(m)
                    at = m.range.last + 1
                    while (at < row.length && row[at] == ' ') at++
                }
                val text = row.substring(at).replace(WORD_STAMP, "").trim()
                times.mapTo(timed) { LyricLine(it, text) }
            }
            if (timed.isNotEmpty()) return Lyrics(timed.map { it.copy(timeMs = (it.timeMs!! - offset).coerceAtLeast(0)) }.sortedBy { it.timeMs })
            return Lyrics(rows.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }.map { LyricLine(null, it) })
        }

        private fun millis(m: MatchResult): Long {
            val (min, sec, fraction) = m.destructured
            return min.toLong() * 60_000 + sec.toLong() * 1_000 + if (fraction.isEmpty()) 0 else fraction.padEnd(3, '0').toLong()
        }

        private fun stamp(ms: Long): String {
            fun two(v: Long) = v.toString().padStart(2, '0')
            return "${two(ms / 60_000)}:${two(ms % 60_000 / 1_000)}.${(ms % 1_000).toString().padStart(3, '0')}"
        }

        /** Maior sequência de versos em comum, em pares (antigo, novo). */
        private fun common(a: List<String>, b: List<String>): List<Pair<Int, Int>> {
            val size = Array(a.size + 1) { IntArray(b.size + 1) }
            for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
                size[i][j] = if (a[i] == b[j]) size[i + 1][j + 1] + 1 else maxOf(size[i + 1][j], size[i][j + 1])
            }
            val out = ArrayList<Pair<Int, Int>>()
            var i = 0
            var j = 0
            while (i < a.size && j < b.size) when {
                a[i] == b[j] -> out += i++ to j++
                size[i + 1][j] >= size[i][j + 1] -> i++
                else -> j++
            }
            return out
        }
    }
}

/** Marcação por toque: cada toque guarda o tempo do próximo verso cantado. */
data class LyricsSync(val lines: List<String>, val marks: List<Long> = emptyList()) {
    private val sung = lines.indices.filter { Lyrics.isSung(lines[it]) }
    val total get() = sung.size
    val done get() = marks.size >= sung.size
    val previous: String? get() = marks.size.let { if (it == 0) null else lines[sung[it - 1]] }

    /** Próximos versos, a começar pelo que espera o toque. */
    fun next(count: Int): List<String> = sung.drop(marks.size).take(count).map { lines[it] }

    /** Ignora toque com a música antes do último verso marcado (voltou ou recomeçou). */
    fun mark(positionMs: Long): LyricsSync {
        val at = (positionMs - REACTION_MS).coerceAtLeast(0)
        val last = marks.lastOrNull()
        return if (done || (last != null && at <= last)) this else copy(marks = marks + at)
    }

    fun undo() = copy(marks = marks.dropLast(1))

    /** Linhas não cantadas aparecem junto do verso seguinte; as do fim são descartadas. */
    fun result(): Lyrics {
        check(done)
        var next = 0
        return Lyrics(lines.mapIndexedNotNull { i, text ->
            while (next < sung.size && sung[next] < i) next++
            marks.getOrNull(next)?.takeIf { next < sung.size }?.let { LyricLine(it, text) }
        })
    }

    private companion object {
        /** Atraso médio entre ouvir o verso e tocar na tela. */
        const val REACTION_MS = 200L
    }
}
