package com.musicplayer.core.playback

/**
 * Ids da árvore mostrada no carro. Uma faixa leva junto a lista de onde saiu ("album:chave|track:12"),
 * para que tocá-la coloque a lista inteira na fila. Lógica pura.
 */
internal object CarIds {
    const val ROOT = "root"
    const val HOME = "tab:home"
    const val PLAYLISTS = "tab:playlists"
    const val ALBUMS = "tab:albums"
    const val ARTISTS = "tab:artists"
    val TABS = listOf(HOME, PLAYLISTS, ALBUMS, ARTISTS)

    const val SONGS = "songs"
    const val RECENT = "recent"
    const val MOST_PLAYED = "most_played"
    const val NEW = "new"
    const val FOLDERS = "folders"
    const val EMPTY = "empty"
    const val SHUFFLE_ALL = "shuffle_all"

    const val PLAYLIST = "playlist:"
    const val ALBUM = "album:"
    const val ARTIST = "artist:"
    const val FOLDER = "folder:"
    const val SEARCH = "search:"

    private const val TRACK = "track:"
    private const val IN_LIST = "|$TRACK"

    fun track(id: Long) = "$TRACK$id"
    fun trackIn(list: String, id: Long) = "$list$IN_LIST$id"

    fun trackId(mediaId: String): Long? =
        (if (IN_LIST in mediaId) mediaId.substringAfterLast(IN_LIST) else mediaId.removePrefix(TRACK)).toLongOrNull()

    /** Lista de origem da faixa, ou nulo quando o id é só da faixa. */
    fun listOf(mediaId: String): String? =
        mediaId.substringBeforeLast(IN_LIST, "").takeIf { it.isNotEmpty() && trackId(mediaId) != null }

    fun folder(volume: String, path: String) = "$FOLDER$volume:$path"
    fun folderParts(id: String): Pair<String, String> = id.removePrefix(FOLDER).let { it.substringBefore(':') to it.substringAfter(':', "") }
}
