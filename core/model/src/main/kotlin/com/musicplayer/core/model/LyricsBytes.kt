package com.musicplayer.core.model

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** Letra em bytes: arquivo .lrc ou quadros ID3 do MP3. */
object LyricsBytes {
    /** Arquivos antigos costumam vir em Windows-1252, sem aviso. Nulo se não for texto. */
    fun decodeFile(bytes: ByteArray): String? {
        fun at(i: Int) = bytes.getOrElse(i) { 0 }.toInt() and 0xFF
        if ((at(0) == 0xFF && at(1) == 0xFE) || (at(0) == 0xFE && at(1) == 0xFF)) return String(bytes, Charsets.UTF_16)
        if (bytes.any { it.toInt() == 0 }) return null
        return try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, WINDOWS)
        }
    }

    /** USLT: codificação, idioma (3), descrição, texto. */
    fun uslt(data: ByteArray): String? {
        if (data.size < 5) return null
        val text = skipText(data, 4, data[0])
        return string(data, text, data.size, data[0]).trimEnd('\u0000').takeIf { it.isNotBlank() }
    }

    /** SYLT: codificação, idioma (3), formato do tempo, tipo, descrição e pares de texto e tempo. Só tempo em milissegundos. */
    fun sylt(data: ByteArray): Lyrics? {
        if (data.size < 7 || data[4].toInt() != 2) return null
        val encoding = data[0]
        var at = skipText(data, 6, encoding)
        val parts = ArrayList<LyricLine>()
        while (at < data.size) {
            val next = skipText(data, at, encoding)
            if (next + 4 > data.size) break
            val text = string(data, at, next - if (wide(encoding)) 2 else 1, encoding)
            parts += LyricLine(ByteBuffer.wrap(data, next, 4).int.toLong() and 0xFFFFFFFFL, text)
            at = next + 4
        }
        if (parts.isEmpty()) return null
        // Tempo por sílaba: a quebra de linha no início do trecho abre um verso novo.
        val syllables = parts.drop(1).any { it.text.startsWith('\n') || it.text.startsWith("\r\n") }
        val lines = if (!syllables) parts else parts.fold(ArrayList<LyricLine>()) { out, p ->
            if (out.isEmpty() || p.text.startsWith('\n') || p.text.startsWith('\r')) out += p
            else out[out.lastIndex] = out.last().let { it.copy(text = it.text + p.text) }
            out
        }
        return Lyrics(lines.map { it.copy(text = it.text.replace(Regex("\\s+"), " ").trim()) }.sortedBy { it.timeMs })
    }

    private val WINDOWS: Charset = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
    private fun wide(encoding: Byte) = encoding.toInt() == 1 || encoding.toInt() == 2

    /** Posição logo depois do terminador do texto que começa em [from]. */
    private fun skipText(data: ByteArray, from: Int, encoding: Byte): Int {
        var i = from
        if (wide(encoding)) {
            while (i + 1 < data.size) { if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) return i + 2; i += 2 }
        } else {
            while (i < data.size) { if (data[i].toInt() == 0) return i + 1; i++ }
        }
        return data.size
    }

    private fun string(data: ByteArray, from: Int, to: Int, encoding: Byte): String {
        if (to <= from) return ""
        val charset = when (encoding.toInt()) {
            0 -> WINDOWS
            // Sem a marca de ordem, os programas gravam em little-endian.
            1 -> if (to - from >= 2 && (data[from].toInt() and 0xFF) >= 0xFE && (data[from + 1].toInt() and 0xFF) >= 0xFE) Charsets.UTF_16 else Charsets.UTF_16LE
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return String(data, from, to - from, charset)
    }
}
