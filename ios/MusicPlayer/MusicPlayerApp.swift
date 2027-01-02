import SwiftUI

@main
struct MusicPlayerApp: App {
    @State private var library: LibraryStore
    @State private var player: Player
    @AppStorage("theme") private var theme = ThemeMode.system

    init() {
        #if DEBUG
        TestSetup.reset()
        #endif
        let library = LibraryStore()
        _library = State(initialValue: library)
        _player = State(initialValue: Player(library: library))
    }

    var body: some Scene {
        WindowGroup {
            RootView().environment(library).environment(player).preferredColorScheme(theme.scheme)
                #if DEBUG
                .task { await TestSetup.importFixtures(library) }
                #endif
        }
    }
}

#if DEBUG
/// Só nos testes de tela: começa do zero e importa as músicas de teste pelo mesmo caminho do usuário.
@MainActor enum TestSetup {
    private static let env = ProcessInfo.processInfo.environment

    static func reset() {
        guard env["LIMPAR"] == "1" else { return }
        UserDefaults.standard.removePersistentDomain(forName: Bundle.main.bundleIdentifier!)
        let old = (try? FileManager.default.contentsOfDirectory(at: .documentsDirectory, includingPropertiesForKeys: nil)) ?? []
        for file in old + [URL.applicationSupportDirectory.appending(path: "biblioteca.json")] { try? FileManager.default.removeItem(at: file) }
    }

    static func importFixtures(_ library: LibraryStore) async {
        guard let path = env["IMPORTAR"] else { return }
        let files = (try? FileManager.default.contentsOfDirectory(at: URL(filePath: path), includingPropertiesForKeys: nil)) ?? []
        await library.importFiles(files)
    }
}
#endif
