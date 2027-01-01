package com.musicplayer.core.playback

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.musicplayer.core.common.TextNormalizer
import com.musicplayer.core.data.LibraryRepository
import com.musicplayer.core.data.UserDataRepository
import com.musicplayer.core.model.PlaylistSummary
import com.musicplayer.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * Biblioteca como o Android Auto e o Bluetooth a enxergam (seção 20): quatro abas, pouca profundidade.
 * Aqui só se decide o conteúdo; o desenho é da central.
 */
@OptIn(UnstableApi::class)
class CarLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val userData: UserDataRepository,
) {
    fun root(): MediaItem = folder(CarIds.ROOT, null)

    /** Conteúdo de [parentId], ou nulo se ele não existe. */
    suspend fun children(parentId: String): List<MediaItem>? = when (parentId) {
        CarIds.ROOT -> tabs()
        CarIds.HOME -> home()
        CarIds.PLAYLISTS -> userData.playlists.first().map { p ->
            folder(
                CarIds.PLAYLIST + p.id, p.title(), count(p.trackCount),
                art = if (p.isFavorites) icon(R.drawable.car_favorite) else CoverProvider.uriFor(context, p.artUris.firstOrNull()),
            )
        }
        CarIds.ALBUMS -> library.albums.first().map { folder(CarIds.ALBUM + it.key, it.name, it.artist, CoverProvider.uriFor(context, it.artUri)) }
        CarIds.ARTISTS -> library.artists.first().map { folder(CarIds.ARTIST + it.key, it.name, count(it.trackCount), CoverProvider.uriFor(context, it.artUri)) }
        CarIds.FOLDERS -> library.folders.first().map {
            folder(CarIds.folder(it.volume.orEmpty(), it.key), it.name, count(it.trackCount), icon(R.drawable.car_folder))
        }
        CarIds.EMPTY -> emptyList()
        else -> tracks(parentId)?.take(MAX_ITEMS)?.map { item(it, CarIds.trackIn(parentId, it.id)) }
    }

    suspend fun item(id: String): MediaItem? {
        if (id == CarIds.ROOT) return root()
        CarIds.trackId(id)?.let { trackId -> return library.track(trackId)?.let { item(it, id) } }
        val parent = when {
            id in CarIds.TABS -> CarIds.ROOT
            id.startsWith(CarIds.PLAYLIST) -> CarIds.PLAYLISTS
            id.startsWith(CarIds.ALBUM) -> CarIds.ALBUMS
            id.startsWith(CarIds.ARTIST) -> CarIds.ARTISTS
            id.startsWith(CarIds.FOLDER) -> CarIds.FOLDERS
            else -> CarIds.HOME
        }
        return children(parent)?.firstOrNull { it.mediaId == id }
    }

    /** Faixas de uma lista na ordem em que aparecem, ou nulo se [listId] não é uma lista. */
    suspend fun tracks(listId: String): List<Track>? = when {
        listId == CarIds.SONGS -> library.tracks.first().map { TextNormalizer.key(it.title) to it }.sortedBy { it.first }.map { it.second }
        listId == CarIds.RECENT -> library.recentlyPlayed(RECENT).first()
        listId == CarIds.MOST_PLAYED -> library.mostPlayed(SHORTLIST).first()
        listId == CarIds.NEW -> library.tracks.first().sortedByDescending { it.dateAddedSec }.take(SHORTLIST)
        listId.startsWith(CarIds.PLAYLIST) -> listId.removePrefix(CarIds.PLAYLIST).toLongOrNull()?.let { playlist(it) }
        listId.startsWith(CarIds.ALBUM) -> library.albumTracks(listId.removePrefix(CarIds.ALBUM))
        listId.startsWith(CarIds.ARTIST) -> library.artistTracks(listId.removePrefix(CarIds.ARTIST))
        listId.startsWith(CarIds.FOLDER) -> CarIds.folderParts(listId).let { (volume, path) -> library.folderTracks(volume, path) }
        listId.startsWith(CarIds.SEARCH) -> library.search(listId.removePrefix(CarIds.SEARCH), SEARCH_LIMIT)
        else -> null
    }

    suspend fun searchItems(query: String): List<MediaItem> = children(CarIds.SEARCH + query).orEmpty()

    /** Pedido por voz: lista, artista ou álbum com esse nome; senão, as músicas encontradas. */
    suspend fun voice(query: String): List<Track> {
        val key = TextNormalizer.key(query)
        userData.playlists.first().firstOrNull { it.trackCount > 0 && TextNormalizer.key(it.title()) == key }?.let { return playlist(it.id) }
        library.artists.first().firstOrNull { TextNormalizer.key(it.name) == key }?.let { return library.artistTracks(it.key) }
        library.albums.first().firstOrNull { TextNormalizer.key(it.name) == key }?.let { return library.albumTracks(it.key) }
        return library.search(query, SEARCH_LIMIT)
    }

    suspend fun everything(): List<Track> = library.tracks.first()

    private suspend fun playlist(id: Long) = userData.playlistTracks(id).first().map { it.track }

    private fun tabs() = listOf(
        folder(CarIds.HOME, context.getString(R.string.car_home), art = icon(R.drawable.car_home), extras = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
        }),
        folder(CarIds.PLAYLISTS, context.getString(R.string.car_playlists), art = icon(R.drawable.car_playlist)),
        folder(CarIds.ALBUMS, context.getString(R.string.car_albums), art = icon(R.drawable.car_album), extras = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
        }),
        folder(CarIds.ARTISTS, context.getString(R.string.car_artists), art = icon(R.drawable.car_person)),
    )

    private suspend fun home(): List<MediaItem> {
        if (library.trackCount.first() == 0) return listOf(folder(CarIds.EMPTY, context.getString(R.string.car_empty), art = icon(R.drawable.car_music)))
        val recent = tracks(CarIds.RECENT).orEmpty().map { item(it, CarIds.trackIn(CarIds.RECENT, it.id), group(R.string.car_group_recent)) }
        val favorites = userData.playlists.first().firstOrNull { it.isFavorites && it.trackCount > 0 }
        // O Android Auto junta em um grupo só os itens vizinhos com o mesmo título de grupo.
        val shortcuts = listOfNotNull(
            MediaItem.Builder().setMediaId(CarIds.SHUFFLE_ALL).setMediaMetadata(
                MediaMetadata.Builder().setTitle(context.getString(R.string.car_shuffle_all)).setArtworkUri(icon(R.drawable.car_shuffle))
                    .setIsBrowsable(false).setIsPlayable(true).setExtras(
                        group(R.string.car_group_shortcuts).apply {
                            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                        },
                    ).build(),
            ).build(),
            favorites?.let { shortcut(CarIds.PLAYLIST + it.id, R.string.car_favorites, R.drawable.car_favorite) },
            if (recent.isEmpty()) null else shortcut(CarIds.MOST_PLAYED, R.string.car_most_played, R.drawable.car_most_played),
            shortcut(CarIds.NEW, R.string.car_recently_added, R.drawable.car_new),
            shortcut(CarIds.SONGS, R.string.car_all_songs, R.drawable.car_music),
            shortcut(CarIds.FOLDERS, R.string.car_folders, R.drawable.car_folder),
        )
        return recent + shortcuts
    }

    private fun shortcut(id: String, title: Int, @DrawableRes image: Int) =
        folder(id, context.getString(title), art = icon(image), extras = group(R.string.car_group_shortcuts))

    private fun group(title: Int) = Bundle().apply { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, context.getString(title)) }

    private fun folder(id: String, title: String?, subtitle: String? = null, art: Uri? = null, extras: Bundle? = null) =
        MediaItem.Builder().setMediaId(id).setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setSubtitle(subtitle).setArtworkUri(art)
                .setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).setExtras(extras).build(),
        ).build()

    private fun PlaylistSummary.title() = if (isFavorites) context.getString(R.string.car_favorites) else name

    private fun count(n: Int) = context.resources.getQuantityString(R.plurals.car_tracks, n, n)

    /** Faixa da lista do carro. Sem a URI do arquivo: quem toca pede só o id. */
    private fun item(track: Track, id: String, extras: Bundle? = null) = MediaItem.Builder().setMediaId(id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album)
            .setArtworkUri(CoverProvider.uriFor(context, track.uri)).setDurationMs(track.durationMs)
            .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setExtras(extras).build(),
    ).build()

    private fun icon(@DrawableRes id: Int): Uri {
        val r = context.resources
        val builder = Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE).authority(context.packageName)
        val name = r.getResourceEntryName(id)
        // A build release pode apagar os nomes dos recursos; nesse caso vale o número.
        @Suppress("DiscouragedApi")
        val named = r.getIdentifier(name, "drawable", context.packageName) == id
        return (if (named) builder.appendPath("drawable").appendPath(name) else builder.appendPath(id.toString())).build()
    }

    companion object {
        /** Teto por lista: o carro não serve para rolar milhares de linhas. */
        const val MAX_ITEMS = 1_000
        private const val RECENT = 8
        private const val SHORTLIST = 50
        private const val SEARCH_LIMIT = 100
    }
}
