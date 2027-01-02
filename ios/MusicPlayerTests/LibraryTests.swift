import AVFoundation
import XCTest
@testable import MusicPlayer

/// Importa arquivos de verdade e toca no simulador.
@MainActor final class LibraryTests: XCTestCase {
    private let fixtures = URL(filePath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appending(path: "Fixtures")
    private var root: URL!
    private var defaults: UserDefaults!

    override func setUp() async throws {
        root = .temporaryDirectory.appending(path: UUID().uuidString)
        try FileManager.default.createDirectory(at: root.appending(path: "musicas"), withIntermediateDirectories: true)
        defaults = UserDefaults(suiteName: root.lastPathComponent)
    }

    override func tearDown() async throws { try? FileManager.default.removeItem(at: root) }

    private func store() -> LibraryStore { LibraryStore(root: root.appending(path: "musicas"), indexURL: root.appending(path: "indice/b.json"), defaults: defaults) }
    private func all() throws -> [URL] { try FileManager.default.contentsOfDirectory(at: fixtures, includingPropertiesForKeys: nil) }

    func testImportaLeEtiquetasERecusaQuebrado() async throws {
        let s = store()
        await s.importFiles(try all())
        XCTAssertEqual(s.message, "4 músicas importadas. 1 arquivo não pôde ser importado.")
        for (id, title, no) in [("agua-viva.mp3", "Água Viva", 1), ("barco.m4a", "Barco", 2), ("canoa.flac", "Canoa", 3)] {
            let t = try XCTUnwrap(s.catalog.byID[id], id)
            XCTAssertEqual(t.title, title); XCTAssertEqual(t.artist, "Nina Alves", id); XCTAssertEqual(t.album, "Maré Alta", id); XCTAssertEqual(t.trackNo, no, id)
            let cover = await TagReader.cover(s.folder.url(id))
            XCTAssertNotNil(cover, "capa de \(id)")
        }
        XCTAssertEqual(s.catalog.byID["duna sem etiqueta.mp3"]?.title, "duna sem etiqueta")
        XCTAssertEqual(s.catalog.albums.map(\.tracks.count), [3])

        await s.importFiles([fixtures.appending(path: "barco.m4a")])
        XCTAssertEqual(s.message, "1 música já estava no app.")
        // Reabrir usa o índice gravado, sem reler os arquivos.
        XCTAssertEqual(store().catalog.tracks, s.catalog.tracks)
    }

    func testImportaPastaEApaga() async throws {
        let s = store()
        await s.importFiles([fixtures])
        XCTAssertEqual(s.catalog.tracks.count, 4)
        let t = try XCTUnwrap(s.catalog.byID["Fixtures/barco.m4a"])
        await s.delete(t)
        XCTAssertNil(s.catalog.byID[t.id])
        XCTAssertTrue(FileManager.default.fileExists(atPath: fixtures.appending(path: "barco.m4a").path(percentEncoded: false)))
    }

    func testTocaAteOFimPassaParaAProximaERetoma() async throws {
        let s = store()
        await s.importFiles(try all())
        let p = Player(library: s, defaults: defaults)
        let tracks = ["duna sem etiqueta.mp3", "canoa.flac", "barco.m4a"].map { s.catalog.byID[$0]! }
        p.play(tracks, at: 0)
        XCTAssertTrue(p.isPlaying)
        try await wait("avança", 10) { p.position > 1 }
        try await wait("passa para o FLAC sozinho", 10) { p.track?.id == "canoa.flac" && p.position > 0.5 }
        p.next()
        try await wait("toca o M4A", 10) { p.track?.id == "barco.m4a" && p.position > 0.5 }
        p.seek(to: 12)
        try await wait("continua do ponto escolhido", 10) { p.position > 12.4 && p.position < 15 }
        p.pause()
        let stopped = p.position
        let again = Player(library: s, defaults: defaults)
        XCTAssertEqual(again.track?.id, "barco.m4a"); XCTAssertFalse(again.isPlaying); XCTAssertEqual(again.position, stopped, accuracy: 0.6)
        p.seek(to: 19.5); p.resume()
        try await wait("para no fim da fila", 10) { !p.isPlaying }
        p.resume()
        try await wait("recomeça", 10) { p.isPlaying && p.position > 0.4 && p.position < 5 }
        // Apagar a música atual tira da fila.
        await s.delete(s.catalog.byID["barco.m4a"]!)
        p.libraryChanged()
        XCTAssertEqual(p.track?.id, "canoa.flac")
        p.pause()
    }

    private func wait(_ what: String, _ seconds: Double, _ done: () -> Bool) async throws {
        let limit = Date.now.addingTimeInterval(seconds)
        while !done() {
            guard Date.now < limit else { XCTFail("Não aconteceu: \(what)"); throw CancellationError() }
            try await Task.sleep(for: .milliseconds(100))
        }
    }
}
