package com.musicplayer.core.designsystem.theme

/**
 * Tokens de cor do visual aprovado em 01/01/2027, em ARGB: neutros sem matiz e um único azul de destaque.
 * Mantidos como Long puros para que os testes de contraste rodem sem Android.
 * Alterar aqui propaga para os dois temas.
 */
object ArcticTokens {
    object Light {
        const val background = 0xFFFFFFFF
        const val surface = 0xFFF1F1F2          // Atalhos, mini-player e barra inferior
        const val surfaceVariant = 0xFFE6E6E8   // Botões secundários e faixa sem capa
        const val textSecondary = 0xFF606065
        const val primary = 0xFF1D63A8          // Só para a faixa atual, favoritos e seleção
        const val deep = 0xFF111112             // Texto e botões principais
        const val onPrimary = 0xFFFFFFFF
        const val error = 0xFFB3261E
        const val onError = 0xFFFFFFFF
        const val outline = 0xFF85858B
    }

    object Dark {
        const val background = 0xFF0D0D0E
        const val surface = 0xFF1B1B1D
        const val surfaceVariant = 0xFF29292C
        const val textSecondary = 0xFFA5A5A8
        const val primary = 0xFF8EC5F4
        const val deep = 0xFFF5F5F4
        const val onPrimary = 0xFF0D0D0E
        const val error = 0xFFF2B8B5
        const val onError = 0xFF601410
        const val outline = 0xFF77777C
    }
}
