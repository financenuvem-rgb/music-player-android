import XCTest

final class ScreensTest: XCTestCase {
    private let app = XCUIApplication()
    private let fixtures = URL(filePath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appending(path: "Fixtures").path

    /// Segue depois de uma falha para mostrar todas as telas numa rodada só; qualquer falha ainda reprova o teste.
    override func setUp() { continueAfterFailure = true }

    private func check(_ ok: Bool, _ what: String, line: UInt = #line) {
        guard !ok else { return }
        XCTFail(what, line: line)
        print("ARVORE \(what)\n\(app.debugDescription)\nFIM-ARVORE")
        shot("falha-\(line)")
    }

    private func shot(_ name: String) {
        let image = XCUIScreen.main.screenshot()
        let a = XCTAttachment(screenshot: image)
        a.name = name; a.lifetime = .keepAlways
        add(a)
        try? image.pngRepresentation.write(to: URL(filePath: "/tmp/telas-ios/\(name).png"))
    }

    private func tab(_ name: String) {
        let found = app.buttons.matching(identifier: name)
        check(found.count == 1, "\(name) deve aparecer uma vez, apareceu \(found.count)")
        found.firstMatch.tap()
        check(found.firstMatch.isSelected, "aba \(name) aberta")
    }

    func testCaminhoPrincipal() {
        app.launchEnvironment = ["LIMPAR": "1"]
        app.launch()
        XCTAssertTrue(app.buttons["Importar músicas"].firstMatch.waitForExistence(timeout: 20))
        shot("1-vazio")
        app.terminate()

        app.launchEnvironment = ["LIMPAR": "1", "IMPORTAR": fixtures]
        app.launch()
        let alert = app.alerts["Biblioteca"]
        XCTAssertTrue(alert.waitForExistence(timeout: 30))
        XCTAssertTrue(alert.staticTexts["4 músicas importadas. 1 arquivo não pôde ser importado."].exists)
        alert.buttons.firstMatch.tap()
        sleep(1); shot("2-inicio")

        tab("Biblioteca")
        let song = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Água Viva'")).firstMatch
        XCTAssertTrue(song.waitForExistence(timeout: 5))
        song.tap()
        XCTAssertTrue(app.buttons["mini-player"].waitForExistence(timeout: 5))
        sleep(1); shot("3-biblioteca")
        check(!app.buttons["Tocar tudo"].exists, "as outras abas não ficam ao alcance do VoiceOver")

        app.buttons["mini-player"].tap()
        let progress = app.otherElements["player-progresso"]
        XCTAssertTrue(progress.waitForExistence(timeout: 5))
        sleep(3); shot("4-player")
        check(!app.buttons["mini-player"].exists && !app.buttons["Biblioteca"].exists, "nada atrás do player ao alcance do VoiceOver")
        let before = progress.value as? String
        sleep(2)
        XCTAssertNotEqual(before, progress.value as? String, "o tempo precisa andar")

        // Em segundo plano continua tocando.
        XCUIDevice.shared.press(.home)
        sleep(4)
        app.activate()
        XCTAssertEqual(app.buttons["player-tocar"].label, "Pausar")
        XCTAssertGreaterThan(seconds(progress.value as? String), seconds(before) + 4)

        app.buttons["player-proxima"].tap()
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label == 'Barco'")).firstMatch.waitForExistence(timeout: 5))
        app.buttons["player-fila"].tap()
        check(app.navigationBars["Fila"].waitForExistence(timeout: 5), "fila aberta")
        sleep(1); shot("5-fila")
        app.buttons["Fechar"].tap()
        app.buttons["Fechar player"].tap()
        check(app.buttons["mini-player"].waitForExistence(timeout: 5), "mini-player de volta")

        app.buttons["Mais opções de duna sem etiqueta"].tap()
        app.buttons["Apagar do app"].firstMatch.tap()
        check(app.staticTexts["Apagar duna sem etiqueta?"].waitForExistence(timeout: 5), "pede confirmação")
        app.buttons["Apagar do app"].firstMatch.tap()
        check(app.buttons["Mais opções de duna sem etiqueta"].waitForNonExistence(timeout: 5), "música apagada")

        app.buttons["Mais opções de Barco"].tap()
        app.buttons["Ir para o artista"].tap()
        check(app.staticTexts["Nina Alves"].firstMatch.waitForExistence(timeout: 5) && app.navigationBars.buttons.firstMatch.exists, "artista aberto pelo menu")
        app.navigationBars.buttons.firstMatch.tap()

        app.buttons["Álbuns"].firstMatch.tap()
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Maré Alta'")).firstMatch.tap()
        check(app.buttons["Aleatório"].firstMatch.waitForExistence(timeout: 5), "tela esperada")
        sleep(1); shot("6-album")

        tab("Busca")
        let field = app.textFields.firstMatch
        field.tap(); field.typeText("agua")
        check(app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Água Viva'")).firstMatch.waitForExistence(timeout: 5), "tela esperada")
        shot("7-busca")
        app.staticTexts["Busca"].firstMatch.tap()
        check(app.keyboards.firstMatch.waitForNonExistence(timeout: 5), "tocar fora fecha o teclado")

        tab("Ajustes")
        app.buttons["Escuro"].tap()
        check(app.buttons["Escuro"].isSelected, "tema escuro escolhido")
        sleep(1); shot("8-ajustes-escuro")
        tab("Início")
        sleep(1); shot("9-inicio-escuro")
    }

    private func seconds(_ value: String?) -> Int {
        let parts = (value ?? "").components(separatedBy: " ").first?.split(separator: ":").compactMap { Int($0) } ?? []
        return parts.reduce(0) { $0 * 60 + $1 }
    }
}
