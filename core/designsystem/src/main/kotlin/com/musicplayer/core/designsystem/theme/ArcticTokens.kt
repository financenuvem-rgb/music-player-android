package com.musicplayer.core.designsystem.theme

/**
 * Tokens de cor da paleta Arctic Blue (seção 17 do documento mestre), em ARGB.
 * Mantidos como Long puros para que os testes de contraste rodem sem Android.
 * Valores iniciais a validar no design; alterar aqui propaga para os dois temas.
 */
object ArcticTokens {
    object Light {
        const val background = 0xFFF4F7FA       // Branco gelo
        const val surface = 0xFFFFFFFF          // Branco
        const val surfaceVariant = 0xFFE3E9F0   // Cinza claro
        const val textSecondary = 0xFF58687D    // Azul acinzentado (doc: #5B6B80; ajustado p/ 4,65:1 sobre cinza claro)
        const val primary = 0xFF2F6FA8          // Azul médio
        const val deep = 0xFF16324F             // Azul profundo
        const val onPrimary = 0xFFFFFFFF
        const val error = 0xFFB3261E
        const val onError = 0xFFFFFFFF
        const val outline = 0xFF8A99AB
    }

    object Dark {
        const val background = 0xFF0F1722       // Azul noite (não preto puro)
        const val surface = 0xFF172231
        const val surfaceVariant = 0xFF1F2D3F
        const val textSecondary = 0xFF9AAABD
        const val primary = 0xFF7FB2E5
        const val deep = 0xFFDCE8F5
        const val onPrimary = 0xFF0F1722
        const val error = 0xFFF2B8B5
        const val onError = 0xFF601410
        const val outline = 0xFF5F7088
    }
}
