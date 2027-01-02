import SwiftUI

enum LibrarySection: CaseIterable {
    case songs, albums, artists
    var label: LocalizedStringKey { switch self { case .songs: "Músicas"; case .albums: "Álbuns"; case .artists: "Artistas" } }
}

struct LibraryScreen: View {
    @Environment(LibraryStore.self) private var library
    @Environment(Player.self) private var player
    @Binding var section: LibrarySection
    let onImport: () -> Void
    @AppStorage("songSort") private var sort = SongSort.title
    @State private var songs: [Track] = []

    var body: some View {
        let c = library.catalog
        VStack(spacing: 0) {
            ScreenTitle(text: "Biblioteca") { IconButton(icon: "add", label: "Importar músicas", action: onImport) }
            HStack(spacing: 22) {
                ForEach(LibrarySection.allCases, id: \.self) { s in
                    Button { section = s } label: {
                        Text(s.label).text(s == section ? .button : .rowTitle, s == section ? Ink.text : Ink.secondary).frame(minHeight: 48).contentShape(Rectangle())
                    }.buttonStyle(.plain).accessibilityAddTraits(s == section ? .isSelected : [])
                }
                Spacer(minLength: 0)
            }.padding(.horizontal, screenEdge)
            if c.tracks.isEmpty {
                ScrollView { EmptyLibrary(onImport: onImport) }
            } else {
                switch section {
                case .songs: songList
                case .albums: albumGrid(c.albums)
                case .artists: artistList(c.artists)
                }
            }
        }
        .frame(maxHeight: .infinity, alignment: .top)
        .onChange(of: c.tracks, initial: true) { songs = Catalog.sorted(c.tracks, by: sort) }
        .onChange(of: sort) { songs = Catalog.sorted(c.tracks, by: sort) }
    }

    private var songList: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                HStack(spacing: 0) {
                    Text(songCount(songs.count)).text(.body, Ink.secondary)
                    Spacer()
                    Menu {
                        Picker("Ordenar", selection: $sort) { ForEach(SongSort.allCases, id: \.self) { Text($0.label).tag($0) } }
                    } label: { Icon("sort").foregroundStyle(Ink.text).frame(width: 48, height: 48) }.accessibilityLabel("Ordenar")
                    IconButton(icon: "shuffle", label: "Aleatório") { player.shuffleAll(songs) }
                }.padding(.leading, screenEdge).padding(.trailing, 8)
                ForEach(Array(songs.enumerated()), id: \.element.id) { i, t in TrackRow(track: t) { player.play(songs, at: i) } }
            }
        }
    }

    private func albumGrid(_ albums: [TrackGroup]) -> some View {
        ScrollView {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 140), spacing: 14, alignment: .top)], spacing: 20) {
                ForEach(albums) { a in NavigationLink(value: a) { AlbumCard(album: a) }.buttonStyle(.plain) }
            }.padding(.horizontal, screenEdge).padding(.vertical, 8)
        }
    }

    private func artistList(_ artists: [TrackGroup]) -> some View {
        ScrollView {
            LazyVStack(spacing: 0) { ForEach(artists) { ArtistRow(artist: $0) } }.padding(.vertical, 8)
        }
    }
}

struct ArtistRow: View {
    let artist: TrackGroup
    var body: some View {
        NavigationLink(value: artist) {
            HStack(spacing: 14) {
                CoverView(track: artist.tracks.first, points: 52).frame(width: 52, height: 52).clipShape(Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(artist.name).text(.rowTitle).lineLimit(1)
                    Text(songCount(artist.tracks.count)).text(.small, Ink.secondary)
                }
                Spacer(minLength: 0)
            }.padding(.horizontal, screenEdge).frame(minHeight: 66).contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}

/// Álbum ou artista. Procura a versão atual do grupo para acompanhar músicas apagadas.
struct GroupScreen: View {
    @Environment(LibraryStore.self) private var library
    @Environment(Player.self) private var player
    let group: TrackGroup

    var body: some View {
        let c = library.catalog
        let now = (group.kind == .album ? c.albums : c.artists).first { $0.id == group.id }
        let tracks = now?.tracks ?? []
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                CoverView(track: tracks.first, points: 400).frame(height: 340).padding(.bottom, screenEdge)
                VStack(alignment: .leading, spacing: 4) {
                    Text(group.name).text(.display).lineLimit(3).accessibilityAddTraits(.isHeader)
                    Text([now?.artist, songCount(tracks.count), tracks.isEmpty ? nil : longDuration(tracks.reduce(0) { $0 + $1.duration })].compactMap { $0 }.joined(separator: " · "))
                        .text(.body, Ink.secondary)
                    if !tracks.isEmpty {
                        HStack(spacing: 8) {
                            PillButton(title: "Tocar", icon: "play", primary: true) { player.play(tracks, at: 0) }
                            PillButton(title: "Aleatório", icon: "shuffle") { player.shuffleAll(tracks) }
                        }.padding(.top, 12)
                    }
                }.padding(.horizontal, screenEdge).padding(.bottom, 8)
                ForEach(Array(tracks.enumerated()), id: \.element.id) { i, t in TrackRow(track: t) { player.play(tracks, at: i) } }
            }.padding(.bottom, 16)
        }
        .ignoresSafeArea(edges: .top) // a capa vai até o topo, atrás do botão de voltar
        .background(Ink.background).navigationBarTitleDisplayMode(.inline).toolbar(.hidden, for: .tabBar).tint(Ink.text)
    }
}

struct SearchScreen: View {
    @Environment(LibraryStore.self) private var library
    @Environment(Player.self) private var player
    @State private var query = ""
    @FocusState private var focused: Bool

    var body: some View {
        VStack(spacing: 0) {
            ScreenTitle(text: "Busca")
            HStack(spacing: 12) {
                Icon("search").foregroundStyle(Ink.secondary)
                TextField("Busca", text: $query, prompt: Text("Título, artista ou álbum").foregroundStyle(Ink.secondary)).text(.rowTitle).focused($focused).submitLabel(.search).autocorrectionDisabled().textInputAutocapitalization(.never)
                if !query.isEmpty { IconButton(icon: "close", label: "Limpar busca", tint: Ink.secondary) { query = "" } }
            }
            .padding(.leading, 16).padding(.trailing, 4).frame(minHeight: 52).background(Ink.surface, in: .rect(cornerRadius: 8))
            .padding(.horizontal, screenEdge).padding(.vertical, 8)
            .onTapGesture { focused = true }
            if !TextNormalizer.normalize(query).isEmpty { results }
            Spacer(minLength: 0)
        }
        // O teclado cobre a barra de abas: tocar fora do campo o fecha.
        .contentShape(Rectangle()).onTapGesture { focused = false }
    }

    @ViewBuilder private var results: some View {
        let r = library.catalog.search(query)
        if r.songs.isEmpty && r.albums.isEmpty && r.artists.isEmpty {
            Text("Nada encontrado").text(.body, Ink.secondary).frame(maxWidth: .infinity, alignment: .leading).padding(screenEdge)
        } else {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    if !r.artists.isEmpty { header("Artistas"); ForEach(r.artists) { ArtistRow(artist: $0) } }
                    if !r.albums.isEmpty {
                        header("Álbuns")
                        ScrollView(.horizontal, showsIndicators: false) {
                            LazyHStack(alignment: .top, spacing: 14) {
                                ForEach(r.albums) { a in NavigationLink(value: a) { AlbumCard(album: a).frame(width: 118) }.buttonStyle(.plain) }
                            }.padding(.horizontal, screenEdge)
                        }.padding(.bottom, 8)
                    }
                    if !r.songs.isEmpty {
                        header("Músicas")
                        ForEach(Array(r.songs.enumerated()), id: \.element.id) { i, t in TrackRow(track: t) { player.play(r.songs, at: i) } }
                    }
                }.padding(.bottom, 16)
            }.scrollDismissesKeyboard(.immediately)
        }
    }

    private func header(_ text: LocalizedStringKey) -> some View {
        Text(text).text(.title).accessibilityAddTraits(.isHeader).padding(.horizontal, screenEdge).padding(.top, 16).padding(.bottom, 8)
    }
}
