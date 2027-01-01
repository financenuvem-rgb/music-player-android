package com.musicplayer.core.mediastore

/**
 * Separa música de áudio de conversa, gravação e toque. O MediaStore marca como "música" áudios de
 * mensageiros e de alguns gravadores, então a decisão é feita pela pasta e pelo nome do arquivo.
 */
object MusicFilter {
    /** Aumente ao mudar as regras: força uma nova indexação em quem já usa o app. */
    const val RULES_VERSION = 2

    /** "WhatsApp", "WhatsApp Business", "WhatsApp Audio", "com.whatsapp.w4b"... em qualquer nível do caminho. */
    private val messenger = Regex("^(com\\.)?(gb|yo|fm|ob)?whatsapp.*")

    /** Áudio recebido (AUD-20270101-WA0001) ou mensagem de voz (PTT-...), mesmo copiado para outra pasta. */
    private val messengerFile = Regex("^(aud|ptt)-\\d{8}-wa\\d+.*", RegexOption.IGNORE_CASE)

    private val folders = setOf(
        "telegram audio", "ringtones", "notifications", "alarms", "call recordings", "callrecordings", "call_rec",
        "sound_recorder", "voice recorder", "voicerecorder", "voice recordings",
    )

    /** Só no primeiro nível: "Music/Recordings" pode ser um álbum. */
    private val topFolders = setOf("recordings", "recorder", "call")

    fun isMusic(relativePath: String, fileName: String): Boolean {
        if (messengerFile.matches(fileName)) return false
        val segments = relativePath.split('/').filter { it.isNotBlank() }.map { it.trim().lowercase() }
        if (segments.firstOrNull() in topFolders) return false
        return segments.none { it in folders || messenger.matches(it) }
    }
}
