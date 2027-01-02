import Foundation

/// Uma música. `id` é o caminho dentro da pasta do app ou "musica:<id>" quando vem do app Música.
struct Track: Codable, Identifiable, Hashable, Sendable {
    enum Source: String, Codable, Sendable { case file, musicApp }

    var id: String
    var source: Source
    /// Endereço no app Música. Arquivos usam o caminho em `id`, porque a pasta do app muda a cada atualização.
    var assetURL: URL?
    var title: String
    var artist: String?
    var album: String?
    var albumArtist: String?
    var trackNo: Int?
    var discNo: Int?
    var duration: TimeInterval
    var addedAt: Date
    var size: Int = 0
    var modifiedAt: Date = .distantPast

    var subtitle: String { [artist, album].compactMap { $0 }.joined(separator: " · ") }
}
