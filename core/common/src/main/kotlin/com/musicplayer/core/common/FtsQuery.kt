package com.musicplayer.core.common

/**
 * Converte o texto digitado em consulta FTS4 segura: cada termo normalizado vira prefixo ("termo*")
 * e todos os termos precisam casar (AND implícito). Retorna null quando não há termo pesquisável.
 */
object FtsQuery {
    private const val MAX_TERMS = 8

    fun build(raw: String?): String? {
        val terms = TextNormalizer.normalize(raw)
            .split(' ')
            .filter { it.isNotEmpty() }
            .take(MAX_TERMS)
        if (terms.isEmpty()) return null
        // Após a normalização só restam letras e números: não há aspas ou operadores a escapar.
        return terms.joinToString(" ") { "$it*" }
    }
}
