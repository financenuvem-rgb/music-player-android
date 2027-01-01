package com.musicplayer.app.trim

/** Trecho escolhido dentro de uma música, sempre com pelo menos [MIN_MS] e dentro da duração. Lógica pura. */
data class TrimRange(val startMs: Long, val endMs: Long, val durationMs: Long) {
    val lengthMs get() = endMs - startMs

    fun withStart(ms: Long) = copy(startMs = ms.coerceIn(0, (endMs - MIN_MS).coerceAtLeast(0)))
    fun withEnd(ms: Long) = copy(endMs = ms.coerceIn((startMs + MIN_MS).coerceAtMost(durationMs), durationMs))

    companion object {
        const val MIN_MS = 1_000L
        private const val DEFAULT_MS = 30_000L

        fun of(durationMs: Long) = TrimRange(0, durationMs.coerceAtMost(DEFAULT_MS), durationMs)
    }
}

/** Nome de arquivo aceito pelo Android, sem caracteres reservados. Nulo quando não sobra nada. */
fun safeFileName(name: String): String? =
    name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().trimStart('.').take(80).trim().ifEmpty { null }

/** Minutos, segundos e décimos: o ajuste fino anda de décimo em décimo. */
fun formatTenths(ms: Long): String = "%d:%02d,%d".format(ms / 60_000, ms / 1_000 % 60, ms / 100 % 10)
