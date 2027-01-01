package com.musicplayer.core.common

import java.text.Normalizer
import java.util.Locale

/**
 * Normalização usada na busca e nas chaves de agrupamento: minúsculas, sem acentos,
 * pontuação vira espaço e espaços repetidos são colapsados. "Ação & Reação" -> "acao reacao".
 */
object TextNormalizer {
    private val MARKS = Regex("\\p{Mn}+")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]+")

    fun normalize(input: String?): String {
        if (input.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFKD)
        return MARKS.replace(decomposed, "")
            .lowercase(Locale.ROOT)
            .replace("ß", "ss")
            .let { NON_ALNUM.replace(it, " ") }
            .trim()
    }

    /** Todas as palavras de [normalizedQuery] são prefixo de alguma palavra de [text] (mesma regra da busca de faixas). */
    fun matchesPrefixes(normalizedQuery: String, text: String?): Boolean {
        if (normalizedQuery.isEmpty()) return false
        val words = normalize(text).split(' ')
        return normalizedQuery.split(' ').all { q -> words.any { it.startsWith(q) } }
    }

    /** Chave de agrupamento estável (álbum/artista/gênero). */
    fun key(vararg parts: String?): String = parts.joinToString("|") { normalize(it) }
}
