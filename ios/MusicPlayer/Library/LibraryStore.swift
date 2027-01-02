import MediaPlayer
import Observation

/// Biblioteca: arquivos da pasta do app e, se o usuário ligar, as músicas sem proteção do app Música.
@MainActor @Observable
final class LibraryStore {
    private(set) var catalog = Catalog([])
    private(set) var busy = false
    /// Falso até a primeira leitura terminar, para não mostrar "biblioteca vazia" cedo demais.
    private(set) var ready = false
    var message: String?
    private(set) var musicAppDenied = false

    private(set) var usesMusicApp: Bool {
        didSet { defaults.set(usesMusicApp, forKey: "usesMusicApp") }
    }

    let folder: MusicFolder
    private let indexURL: URL
    private let defaults: UserDefaults
    private var refreshing: Task<Void, Never>?

    init(root: URL = .documentsDirectory, indexURL: URL = .applicationSupportDirectory.appending(path: "biblioteca.json"), defaults: UserDefaults = .standard) {
        folder = MusicFolder(root: root)
        self.indexURL = indexURL
        self.defaults = defaults
        usesMusicApp = defaults.bool(forKey: "usesMusicApp")
        if let data = try? Data(contentsOf: indexURL), let saved = try? JSONDecoder().decode([Track].self, from: data), !saved.isEmpty {
            catalog = Catalog(saved)
            ready = true
        }
    }

    func url(for track: Track) -> URL? {
        switch track.source {
        case .file: folder.url(track.id)
        case .musicApp: track.assetURL
        }
    }

    /// Atualiza a lista. Chamadas seguidas entram em fila, uma de cada vez.
    func refresh() async {
        let previous = refreshing
        let task = Task { await previous?.value; await reload() }
        refreshing = task
        await task.value
    }

    private func reload() async {
        let known = catalog.byID
        let folder = folder
        let withMusicApp = usesMusicApp
        var tracks = await Task.detached(priority: .userInitiated) { await Self.readFolder(folder, known: known) }.value
        if withMusicApp {
            musicAppDenied = MPMediaLibrary.authorizationStatus() != .authorized
            if !musicAppDenied { tracks += await Task.detached(priority: .userInitiated) { Self.readMusicApp() }.value }
        }
        ready = true
        guard tracks != catalog.tracks else { return }
        catalog = Catalog(tracks)
        try? FileManager.default.createDirectory(at: indexURL.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? JSONEncoder().encode(tracks).write(to: indexURL, options: .atomic)
    }

    /// Só lê de novo as etiquetas de arquivos novos ou alterados.
    private nonisolated static func readFolder(_ folder: MusicFolder, known: [String: Track]) async -> [Track] {
        var out: [Track] = []
        for f in folder.scan() {
            if let old = known[f.path], old.size == f.size, old.modifiedAt == f.modified { out.append(old); continue }
            guard let tags = await TagReader.read(f.url) else { continue }
            out.append(Track(
                id: f.path, source: .file, title: tags.title ?? f.url.deletingPathExtension().lastPathComponent, artist: tags.artist, album: tags.album,
                albumArtist: tags.albumArtist, trackNo: tags.trackNo, discNo: tags.discNo, duration: tags.duration,
                addedAt: known[f.path]?.addedAt ?? f.created, size: f.size, modifiedAt: f.modified
            ))
        }
        return out.sorted { $0.id < $1.id }
    }

    /// Faixas do Apple Music e as que estão só na nuvem não têm arquivo acessível e ficam de fora.
    private nonisolated static func readMusicApp() -> [Track] {
        (MPMediaQuery.songs().items ?? []).compactMap { m in
            guard let url = m.assetURL, !m.hasProtectedAsset, !m.isCloudItem else { return nil }
            return Track(
                id: "musica:\(m.persistentID)", source: .musicApp, assetURL: url, title: m.title ?? "Sem título", artist: m.artist, album: m.albumTitle,
                albumArtist: m.albumArtist, trackNo: m.albumTrackNumber > 0 ? m.albumTrackNumber : nil, discNo: m.discNumber > 0 ? m.discNumber : nil,
                duration: m.playbackDuration, addedAt: m.dateAdded
            )
        }
    }

    func importFiles(_ urls: [URL]) async {
        busy = true
        let folder = folder
        let r = await Task.detached(priority: .userInitiated) { await folder.importFiles(urls) }.value
        await refresh()
        busy = false
        message = Self.describe(r)
    }

    static func describe(_ r: MusicFolder.ImportResult) -> String {
        var parts: [String] = []
        if r.added > 0 { parts.append("\(songCount(r.added)) \(r.added == 1 ? "importada" : "importadas").") }
        if r.repeated > 0 { parts.append("\(songCount(r.repeated)) já \(r.repeated == 1 ? "estava" : "estavam") no app.") }
        if r.failed > 0 { parts.append(r.failed == 1 ? "1 arquivo não pôde ser importado." : "\(r.failed) arquivos não puderam ser importados.") }
        return parts.isEmpty ? "Nenhuma música encontrada." : parts.joined(separator: " ")
    }

    func setUsesMusicApp(_ on: Bool) async {
        if on, await MPMediaLibrary.requestAuthorization() != .authorized { musicAppDenied = true; return }
        musicAppDenied = false
        usesMusicApp = on
        let before = catalog.tracks.count
        busy = true
        await refresh()
        busy = false
        if on, catalog.tracks.count == before { message = "O app Música não tem músicas sem proteção baixadas neste iPhone." }
    }

    /// Apaga a cópia guardada no app. Músicas do app Música não passam por aqui.
    func delete(_ track: Track) async {
        guard track.source == .file else { return }
        do { try FileManager.default.removeItem(at: folder.url(track.id)) } catch { message = "Não foi possível apagar esta música." }
        await refresh()
    }
}

func songCount(_ n: Int) -> String { n == 1 ? "1 música" : "\(n) músicas" }
