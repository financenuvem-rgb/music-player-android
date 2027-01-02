import Foundation

enum SongSort: String, CaseIterable, Codable {
    case title, artist, recent, duration

    var label: LocalizedStringResource {
        switch self {
        case .title: "Título"
        case .artist: "Artista"
        case .recent: "Adicionadas recentemente"
        case .duration: "Duração"
        }
    }
}

/// Álbum ou artista, com as músicas na ordem de tocar.
struct TrackGroup: Identifiable, Hashable {
    enum Kind { case album, artist }
    let kind: Kind
    let id: String
    let name: String
    let artist: String?
    let tracks: [Track]
}

/// Ordenação e agrupamento da biblioteca. Calculado uma vez a cada mudança.
struct Catalog {
    let tracks: [Track]
    let byID: [String: Track]
    let albums: [TrackGroup]
    let artists: [TrackGroup]
    /// Álbuns com músicas adicionadas por último.
    let recentAlbums: [TrackGroup]

    init(_ tracks: [Track]) {
        self.tracks = tracks
        byID = Dictionary(tracks.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })

        func groups(_ kind: TrackGroup.Kind, key: (Track) -> String?, make: (String, [Track]) -> TrackGroup) -> [TrackGroup] {
            let grouped = Dictionary(grouping: tracks.filter { key($0) != nil }) { key($0)! }
            return grouped.map { make($0.key, $0.value) }
                .map { ($0, TextNormalizer.normalize($0.name)) }.sorted { ($0.1, $0.0.id) < ($1.1, $1.0.id) }.map(\.0)
        }
        func filled(_ s: String?) -> String? { TextNormalizer.normalize(s).isEmpty ? nil : s }

        albums = groups(.album) { t in
            guard let album = filled(t.album) else { return nil }
            return TextNormalizer.normalize(album) + "|" + TextNormalizer.normalize(t.albumArtist ?? t.artist)
        } make: { key, list in
            let ordered = list.sorted { ($0.discNo ?? 1, $0.trackNo ?? .max, $0.title) < ($1.discNo ?? 1, $1.trackNo ?? .max, $1.title) }
            return TrackGroup(kind: .album, id: "a|" + key, name: ordered[0].album!, artist: ordered[0].albumArtist ?? ordered[0].artist, tracks: ordered)
        }
        artists = groups(.artist) { t in filled(t.albumArtist ?? t.artist).map { TextNormalizer.normalize($0) } } make: { key, list in
            let ordered = Catalog.sorted(list, by: .title)
            return TrackGroup(kind: .artist, id: "p|" + key, name: ordered[0].albumArtist ?? ordered[0].artist!, artist: nil, tracks: ordered)
        }
        recentAlbums = Array(albums.map { ($0, $0.tracks.map(\.addedAt).max()!) }.sorted { $0.1 > $1.1 }.map(\.0).prefix(12))
    }

    /// "Água" fica junto do A; títulos que não começam por letra vêm antes.
    static func sorted(_ tracks: [Track], by sort: SongSort) -> [Track] {
        let keyed = tracks.map { (t: $0, title: TextNormalizer.normalize($0.title), artist: TextNormalizer.normalize($0.artist)) }
        func letter(_ s: String) -> Int { s.first?.isLetter == true ? 1 : 0 }
        return keyed.sorted { a, b in
            switch sort {
            case .title: (letter(a.title), a.title, a.t.id) < (letter(b.title), b.title, b.t.id)
            case .artist: (a.artist.isEmpty ? 1 : 0, a.artist, a.title, a.t.id) < (b.artist.isEmpty ? 1 : 0, b.artist, b.title, b.t.id)
            case .recent: a.t.addedAt != b.t.addedAt ? a.t.addedAt > b.t.addedAt : a.title < b.title
            case .duration: (a.t.duration, a.title) < (b.t.duration, b.title)
            }
        }.map(\.t)
    }

    func search(_ text: String) -> (songs: [Track], albums: [TrackGroup], artists: [TrackGroup]) {
        let q = TextNormalizer.normalize(text)
        return (
            Catalog.sorted(tracks.filter { TextNormalizer.matches(q, [$0.title, $0.artist ?? "", $0.album ?? ""].joined(separator: " ")) }, by: .title),
            albums.filter { TextNormalizer.matches(q, $0.name) }, artists.filter { TextNormalizer.matches(q, $0.name) }
        )
    }

    func album(of t: Track) -> TrackGroup? { albums.first { $0.tracks.contains { $0.id == t.id } } }
    func artist(of t: Track) -> TrackGroup? { artists.first { $0.tracks.contains { $0.id == t.id } } }
}
