package com.musicplayer.app.ui

import com.musicplayer.core.common.TextNormalizer
import com.musicplayer.core.model.SongSort
import com.musicplayer.core.model.Track

/** Músicas ordenadas e, na ordem por título, a primeira posição de cada letra para a rolagem rápida. */
data class SongList(val tracks: List<Track>, val sections: List<Section>) {
    data class Section(val letter: Char, val index: Int)

    companion object {
        val Empty = SongList(emptyList(), emptyList())

        /** "Água" fica junto do A: a ordem ignora acentos, maiúsculas e pontuação, como a busca. */
        fun of(tracks: List<Track>, sort: SongSort): SongList {
            val keyed = tracks.map { it to TextNormalizer.normalize(it.title) }
            val sorted = when (sort) {
                SongSort.TITLE -> keyed.sortedWith(compareBy({ sectionOf(it.second) != '#' }, { it.second }))
                SongSort.ARTIST -> keyed.map { Triple(it.first, TextNormalizer.normalize(it.first.artist), it.second) }
                    .sortedWith(compareBy({ it.second.isEmpty() }, { it.second }, { it.third })).map { it.first to it.third }
                SongSort.RECENTLY_ADDED -> keyed.sortedWith(compareBy({ -it.first.dateAddedSec }, { it.second }))
                SongSort.DURATION -> keyed.sortedWith(compareBy({ it.first.durationMs }, { it.second }))
            }
            val sections = if (sort != SongSort.TITLE) emptyList() else {
                sorted.mapIndexed { i, (_, key) -> Section(sectionOf(key), i) }.distinctBy { it.letter }
            }
            return SongList(sorted.map { it.first }, sections)
        }

        private fun sectionOf(key: String): Char = key.firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar() ?: '#'
    }
}
