import SwiftUI

enum Tab: CaseIterable {
    case home, library, search, settings

    var label: LocalizedStringKey {
        switch self { case .home: "Início"; case .library: "Biblioteca"; case .search: "Busca"; case .settings: "Ajustes" }
    }
    var icon: String {
        switch self { case .home: "home"; case .library: "library"; case .search: "search"; case .settings: "settings" }
    }
}

/// Abas, mini-player encostado na barra e player em tela cheia.
/// Abas e player usam as estruturas do sistema: o que não está visível sai da tela e o VoiceOver não alcança.
struct RootView: View {
    @Environment(LibraryStore.self) private var library
    @Environment(Player.self) private var player
    @Environment(\.scenePhase) private var phase
    @State private var tab = Tab.home
    @State private var section = LibrarySection.songs
    @State private var paths: [Tab: NavigationPath] = [:]
    @State private var playerOpen = false
    @State private var queueOpen = false
    @State private var importing = false

    var body: some View {
        ZStack {
            VStack(spacing: 0) {
                TabView(selection: $tab) {
                    ForEach(Tab.allCases, id: \.self) { t in
                        NavigationStack(path: Binding(get: { paths[t] ?? NavigationPath() }, set: { paths[t] = $0 })) {
                            screen(t).background(Ink.background).toolbar(.hidden, for: .navigationBar)
                                .navigationDestination(for: TrackGroup.self) { GroupScreen(group: $0) }
                        }
                        .environment(\.openGroup) { paths[t, default: NavigationPath()].append($0) }
                        .toolbar(.hidden, for: .tabBar)
                        .tag(t)
                    }
                }
                if player.track != nil { MiniPlayer(onOpen: { playerOpen = true }, onQueue: { queueOpen = true }) }
                bar
            }
            .background(Ink.background)
            if library.busy {
                ProgressView("Atualizando a biblioteca…").padding(24).background(.regularMaterial, in: .rect(cornerRadius: 10)).zIndex(1)
            }
        }
        .ignoresSafeArea(.keyboard, edges: .bottom)
        .modifier(Importer(open: $importing))
        .sheet(isPresented: $queueOpen) { QueueScreen() }
        .fullScreenCover(isPresented: $playerOpen) { PlayerScreen { playerOpen = false } }
        .alert("Biblioteca", isPresented: shown(library.message) { library.message = nil }) {} message: { Text(library.message ?? "") }
        .modifier(PlayerAlert(enabled: !playerOpen))
        .onChange(of: phase) { _, now in if now == .active { Task { await library.refresh() } } }
        .onChange(of: library.catalog.tracks) { player.libraryChanged() }
        .onChange(of: player.track == nil) { _, empty in if empty { playerOpen = false } }
        .onOpenURL { url in playerOpen = false; queueOpen = false; Task { await library.importFiles([url]) } }
    }

    private func shown(_ text: String?, clear: @escaping () -> Void) -> Binding<Bool> {
        Binding(get: { text != nil }, set: { if !$0 { clear() } })
    }

    @ViewBuilder private func screen(_ t: Tab) -> some View {
        switch t {
        case .home: HomeScreen(onImport: { importing = true }) { section = $0; paths[.library] = nil; tab = .library }
        case .library: LibraryScreen(section: $section) { importing = true }
        case .search: SearchScreen()
        case .settings: SettingsScreen { importing = true }
        }
    }

    private var bar: some View {
        HStack(spacing: 0) {
            ForEach(Tab.allCases, id: \.self) { t in
                let on = t == tab
                Button { if on { paths[t] = nil } else { tab = t } } label: {
                    VStack(spacing: 3) {
                        Icon(on && t != .search ? t.icon + "_fill" : t.icon)
                        Text(t.label).text(.tab, on ? Ink.text : Ink.secondary).lineLimit(1)
                    }
                    .foregroundStyle(on ? Ink.text : Ink.secondary).frame(maxWidth: .infinity, minHeight: 56).contentShape(Rectangle())
                }
                .buttonStyle(.plain).accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .background(Ink.surface.ignoresSafeArea(edges: .bottom))
    }
}

extension EnvironmentValues {
    /// Abre um álbum ou artista na aba atual.
    @Entry var openGroup: (TrackGroup) -> Void = { _ in }
}

/// Aviso de reprodução, mostrado pela tela que está à frente.
struct PlayerAlert: ViewModifier {
    @Environment(Player.self) private var player
    let enabled: Bool

    func body(content: Content) -> some View {
        content.alert("Reprodução", isPresented: Binding(get: { enabled && player.message != nil }, set: { if !$0, enabled { player.message = nil } })) {} message: {
            Text(player.message ?? "")
        }
    }
}

/// Toque ou deslizar para cima abre o player; deslizar para os lados troca a música.
struct MiniPlayer: View {
    @Environment(Player.self) private var player
    let onOpen: () -> Void
    let onQueue: () -> Void

    var body: some View {
        HStack(spacing: 0) {
            Button(action: onOpen) {
                HStack(spacing: 12) {
                    CoverView(track: player.track, points: 44).frame(width: 44, height: 44).clipShape(.rect(cornerRadius: 4))
                    VStack(alignment: .leading, spacing: 1) {
                        Text(player.track?.title ?? "").text(.itemTitle).lineLimit(1)
                        if let artist = player.track?.artist { Text(artist).text(.small, Ink.secondary).lineLimit(1) }
                    }
                    Spacer(minLength: 0)
                }.contentShape(Rectangle())
            }
            .buttonStyle(.plain).accessibilityAddTraits(.isButton)
            .accessibilityHint("Abrir player").accessibilityIdentifier("mini-player")
            IconButton(icon: player.isPlaying ? "pause" : "play", label: player.isPlaying ? "Pausar" : "Tocar", size: 28) { player.togglePlay() }
            IconButton(icon: "next", label: "Próxima") { player.next() }.disabled(!player.queue.hasNext).opacity(player.queue.hasNext ? 1 : 0.38)
            IconButton(icon: "queue", label: "Fila", action: onQueue)
        }
        .padding(.leading, screenEdge).padding(.trailing, 4).frame(height: 64)
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .background(Ink.surface)
        .overlay(alignment: .topLeading) {
            GeometryReader { g in Ink.text.frame(width: player.duration > 0 ? g.size.width * min(player.position / player.duration, 1) : 0, height: 2) }.accessibilityHidden(true)
        }
        .simultaneousGesture(DragGesture(minimumDistance: 24).onEnded { d in
            let x = d.translation.width, y = d.translation.height
            if abs(x) > abs(y) { if x < -48 { player.next() } else if x > 48 { player.previous() } } else if y < -48 { onOpen() }
        })
    }
}
