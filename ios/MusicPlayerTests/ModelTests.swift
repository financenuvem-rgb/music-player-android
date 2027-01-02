import XCTest
@testable import MusicPlayer

final class ModelTests: XCTestCase {
    private func track(_ id: String, _ title: String, artist: String? = nil, album: String? = nil, no: Int? = nil) -> Track {
        Track(id: id, source: .file, title: title, artist: artist, album: album, trackNo: no, duration: 10, addedAt: .now)
    }

    func testBuscaIgnoraAcentosEPontuacao() {
        XCTAssertEqual(TextNormalizer.normalize("Ação & Reação"), "acao reacao")
        let c = Catalog([track("1", "Água Viva", artist: "Nina"), track("2", "Barco")])
        XCTAssertEqual(c.search("agua nin").songs.map(\.id), ["1"])
        XCTAssertTrue(c.search("gua").songs.isEmpty)
    }

    func testOrdemEAgrupamento() {
        let c = Catalog([track("1", "Zeta", artist: "Nina", album: "Maré", no: 1), track("2", "Água", artist: "nina", album: "MARE", no: 2), track("3", "10 dias")])
        XCTAssertEqual(Catalog.sorted(c.tracks, by: .title).map(\.id), ["3", "2", "1"])
        XCTAssertEqual(c.albums.map { $0.tracks.map(\.id) }, [["1", "2"]])
        XCTAssertEqual(c.artists.count, 1)
    }

    func testFilaAvancaRepeteEAcaba() {
        var q = PlayQueue()
        q.start(["a", "b"], at: 1)
        XCTAssertFalse(q.hasNext)
        XCTAssertFalse(q.advance(automatic: true))
        q.repeatMode = .all
        XCTAssertTrue(q.advance(automatic: true)); XCTAssertEqual(q.current?.track, "a")
        q.repeatMode = .one
        XCTAssertTrue(q.advance(automatic: true)); XCTAssertEqual(q.current?.track, "a")
        XCTAssertTrue(q.advance(automatic: false)); XCTAssertEqual(q.current?.track, "b")
    }

    func testAleatorioMantemAtualEVoltaAOrdem() {
        var q = PlayQueue()
        let all = (0..<20).map(String.init)
        q.start(all, at: 7)
        q.toggleShuffle()
        XCTAssertEqual(q.current?.track, "7"); XCTAssertEqual(Set(q.entries.map(\.track)), Set(all))
        q.toggleShuffle()
        XCTAssertEqual(q.entries.map(\.track), all); XCTAssertEqual(q.current?.track, "7")
    }

    func testEditarFilaMantemAtual() {
        var q = PlayQueue()
        q.start(["a", "b", "c"], at: 1)
        q.playNext("x")
        XCTAssertEqual(q.entries.map(\.track), ["a", "b", "x", "c"])
        q.move(from: IndexSet(integer: 0), to: 4)
        XCTAssertEqual(q.entries.map(\.track), ["b", "x", "c", "a"]); XCTAssertEqual(q.current?.track, "b")
        XCTAssertFalse(q.remove { $0.track == "c" }); XCTAssertEqual(q.current?.track, "b")
        XCTAssertTrue(q.remove { $0.track == "b" }); XCTAssertEqual(q.current?.track, "x")
        XCTAssertTrue(q.remove { _ in true }); XCTAssertNil(q.current)
    }

    func testCorDaCapa() {
        let blue = CoverTone(pixels: (0..<576).flatMap { _ in [UInt8]([0x13, 0x3A, 0x5E, 255]) })
        XCTAssertEqual(blue.hue, 208, accuracy: 15); XCTAssertEqual(blue.saturation, 0.42)
        XCTAssertEqual(CoverTone(pixels: [UInt8](repeating: 128, count: 2304)), .standard)
    }
}
