import SwiftUI

struct HomeScreen: View {
    @Environment(LibraryStore.self) private var library
    @Environment(Player.self) private var player
    let onImport: () -> Void
    let onSection: (LibrarySection) -> Void

    var body: some View {
        let c = library.catalog
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                ScreenTitle(text: "Início") {
                    if !c.tracks.isEmpty {
                        Button { player.shuffleAll(c.tracks) } label: {
                            HStack(spacing: 10) { Icon("shuffle", size: 22); Text("Tocar tudo").text(.itemTitle) }
                                .foregroundStyle(Ink.text).padding(.horizontal, 12).frame(minHeight: 48).contentShape(Rectangle())
                        }.buttonStyle(.plain)
                    }
                }
                if c.tracks.isEmpty {
                    EmptyLibrary(onImport: onImport)
                } else {
                    HStack(spacing: 8) {
                        tile("Músicas", "music_note", c.tracks.count, .songs)
                        tile("Álbuns", "album", c.albums.count, .albums)
                        tile("Artistas", "person", c.artists.count, .artists)
                    }.padding(.horizontal, screenEdge)
                    PillButton(title: "Importar músicas", icon: "add", action: onImport).padding(.horizontal, screenEdge).padding(.top, 8)
                    if !c.recentAlbums.isEmpty { shelf(c.recentAlbums) }
                }
            }.padding(.bottom, 24)
        }
    }

    private func tile(_ label: LocalizedStringKey, _ icon: String, _ count: Int, _ section: LibrarySection) -> some View {
        Button { onSection(section) } label: {
            VStack(alignment: .leading) {
                HStack { Text(count, format: .number).text(.number).lineLimit(1).minimumScaleFactor(0.6); Spacer(); Icon(icon).foregroundStyle(Ink.secondary) }
                Spacer(minLength: 8)
                Text(label).text(.label).lineLimit(2)
            }
            .padding(.horizontal, 12).padding(.vertical, 10).frame(maxWidth: .infinity, minHeight: 92).background(Ink.surface, in: .rect(cornerRadius: 8))
        }.buttonStyle(.plain).accessibilityElement(children: .combine).accessibilityAddTraits(.isButton)
    }

    private func shelf(_ albums: [TrackGroup]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Adicionadas recentemente").text(.title).accessibilityAddTraits(.isHeader).padding(.horizontal, screenEdge)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 14) {
                    ForEach(albums) { a in NavigationLink(value: a) { AlbumCard(album: a).frame(width: 148) }.buttonStyle(.plain) }
                }.padding(.horizontal, screenEdge)
            }
        }.padding(.top, 28)
    }
}

struct AlbumCard: View {
    let album: TrackGroup
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            CoverView(track: album.tracks.first, points: 180).aspectRatio(1, contentMode: .fit).clipShape(.rect(cornerRadius: 6)).padding(.bottom, 6)
            Text(album.name).text(.itemTitle).lineLimit(1)
            Text(album.artist ?? "").text(.small, Ink.secondary).lineLimit(1)
        }.contentShape(Rectangle()).accessibilityElement(children: .combine)
    }
}
