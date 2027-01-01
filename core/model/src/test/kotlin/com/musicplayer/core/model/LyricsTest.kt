package com.musicplayer.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LyricsTest {
    private fun times(l: Lyrics) = l.lines.map { it.timeMs }
    private fun texts(l: Lyrics) = l.lines.map { it.text }

    @Test fun lrc_tagsRepeatsWordsAndOffset() {
        val l = Lyrics.parse("\uFEFF[ar:Nina]\r\n[offset:+500]\r\n[00:10.50][01:00.5]Refrão\r\n[00:05]<00:05.00>Um <00:05.50>verso\r\n[00:20:25]")
        assertThat(texts(l)).containsExactly("Um verso", "Refrão", "", "Refrão").inOrder()
        assertThat(times(l)).containsExactly(4_500L, 10_000L, 19_750L, 60_000L).inOrder()
        assertThat(l.indexAt(0)).isEqualTo(-1)
        assertThat(l.indexAt(10_000)).isEqualTo(1)
        assertThat(l.indexAt(999_999)).isEqualTo(3)
    }

    @Test fun plainText_keepsStanzasAndSerializesBack() {
        val l = Lyrics.parse("\n[Refrão]\nA\n\nB\n\n")
        assertThat(l.synced).isFalse()
        assertThat(l.serialize()).isEqualTo("[Refrão]\nA\n\nB")
        assertThat(l.indexAt(5_000)).isEqualTo(-1)
        assertThat(Lyrics.parse("  ").text).isEmpty()
    }

    @Test fun sync_marksOnlySungLines_andRoundTrips() {
        var s = LyricsSync(Lyrics.parse("[Verso]\nA\n\nB\nC\n\n[Fim]").lines.map { it.text })
        assertThat(s.total).isEqualTo(3)
        assertThat(s.next(2)).containsExactly("A", "B").inOrder()
        s = s.mark(100).mark(5_200)
        assertThat(s.mark(4_000)).isEqualTo(s)
        assertThat(s.previous).isEqualTo("B")
        s = s.undo().mark(6_200).mark(9_200)
        assertThat(s.done).isTrue()
        assertThat(s.mark(20_000)).isEqualTo(s)
        val l = s.result()
        assertThat(l.lines).containsExactly(
            LyricLine(0, "[Verso]"), LyricLine(0, "A"), LyricLine(6_000, ""), LyricLine(6_000, "B"), LyricLine(9_000, "C"),
        ).inOrder()
        assertThat(Lyrics.parse(l.serialize())).isEqualTo(l)
        // Em pausa de estrofe, o destaque cai no verso e não na linha vazia.
        assertThat(l.lines[l.indexAt(6_000)].text).isEqualTo("B")
    }

    @Test fun edit_keepsTimes_unlessItIsAnotherSong() {
        val l = Lyrics.parse("[00:01]a\n[00:02]b\n[00:03]c\n[00:04]d")
        assertThat(times(l.withText("a\nB!\nc\nd"))).containsExactly(1_000L, 2_000L, 3_000L, 4_000L).inOrder()
        assertThat(times(l.withText("a\nb\nnovo\nc\nd"))).containsExactly(1_000L, 2_000L, 2_500L, 3_000L, 4_000L).inOrder()
        assertThat(times(l.withText("a\nd\nfim"))).containsExactly(1_000L, 4_000L, 6_000L).inOrder()
        assertThat(times(l.withText("b\nc\nd"))).containsExactly(2_000L, 3_000L, 4_000L).inOrder()
        assertThat(l.withText("w\nx\ny\nz").synced).isFalse()
        assertThat(l.withText("[00:09]w").lines).containsExactly(LyricLine(9_000, "w"))
    }

    @Test fun shift_neverGoesBelowZero() {
        assertThat(times(Lyrics.parse("[00:00.20]a\n[00:02]b").shifted(-500))).containsExactly(0L, 1_500L).inOrder()
    }

    @Test fun file_encodings() {
        assertThat(LyricsBytes.decodeFile("Canção".toByteArray())).isEqualTo("Canção")
        assertThat(LyricsBytes.decodeFile("Canção".toByteArray(Charsets.ISO_8859_1))).isEqualTo("Canção")
        assertThat(LyricsBytes.decodeFile("Canção".toByteArray(Charsets.UTF_16))).isEqualTo("Canção")
        assertThat(LyricsBytes.decodeFile(byteArrayOf(1, 0, 2))).isNull()
    }

    @Test fun id3_uslt() {
        val por = "por".toByteArray()
        assertThat(LyricsBytes.uslt(byteArrayOf(3) + por + "desc\u0000Olá\nmar".toByteArray())).isEqualTo("Olá\nmar")
        assertThat(LyricsBytes.uslt(byteArrayOf(1) + por + "".toByteArray() + byteArrayOf(-2, -1, 0, 0) + "Olá".toByteArray(Charsets.UTF_16))).isEqualTo("Olá")
        assertThat(LyricsBytes.uslt(byteArrayOf(0) + por + byteArrayOf(0) + "Olá".toByteArray(Charsets.ISO_8859_1))).isEqualTo("Olá")
        assertThat(LyricsBytes.uslt(byteArrayOf(0) + por)).isNull()
    }

    @Test fun id3_sylt_linesAndSyllables() {
        fun frame(vararg parts: Pair<String, Int>) = parts.fold(byteArrayOf(3) + "por".toByteArray() + byteArrayOf(2, 1, 0)) { a, (t, ms) ->
            a + t.toByteArray() + byteArrayOf(0) + java.nio.ByteBuffer.allocate(4).putInt(ms).array()
        }
        assertThat(LyricsBytes.sylt(frame("Olá" to 1_000, "mar" to 2_000))!!.lines).containsExactly(LyricLine(1_000, "Olá"), LyricLine(2_000, "mar")).inOrder()
        assertThat(LyricsBytes.sylt(frame("O" to 1_000, "lá" to 1_200, "\nmar" to 2_000))!!.lines).containsExactly(LyricLine(1_000, "Olá"), LyricLine(2_000, "mar")).inOrder()
        assertThat(LyricsBytes.sylt(frame("a" to 1).copyOf(9))).isNull()
    }
}
