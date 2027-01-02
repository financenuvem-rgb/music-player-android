import SwiftUI

let screenEdge: CGFloat = 20

func clock(_ t: TimeInterval) -> String {
    let s = t.isFinite ? max(Int(t), 0) : 0
    return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
}

func longDuration(_ t: TimeInterval) -> String {
    let m = max(Int(t / 60), 1)
    return m >= 60 ? "\(m / 60) h \(m % 60) min" : "\(m) min"
}

struct ScreenTitle<Actions: View>: View {
    let text: LocalizedStringKey
    @ViewBuilder var actions: Actions

    var body: some View {
        HStack {
            Text(text).text(.display).lineLimit(1).minimumScaleFactor(0.6).accessibilityAddTraits(.isHeader)
            Spacer(minLength: 8)
            actions
        }
        .frame(minHeight: 52).padding(.leading, screenEdge).padding(.trailing, 8).padding(.top, 8).padding(.bottom, 8)
    }
}

extension ScreenTitle where Actions == EmptyView {
    init(text: LocalizedStringKey) { self.init(text: text) { EmptyView() } }
}

/// Capa da faixa, ou a nota musical quando não há capa. Decorativa: o título ao lado já identifica a música.
struct CoverView: View {
    @Environment(LibraryStore.self) private var library
    @Environment(\.displayScale) private var scale
    let track: Track?
    /// Tamanho em que a capa aparece, para escolher a resolução.
    let points: CGFloat
    var container = Ink.surfaceVariant
    var tint = Ink.secondary
    var onLoad: (Cover?) -> Void = { _ in }
    @State private var cover: Cover?

    var body: some View {
        Rectangle().fill(container)
            .overlay {
                if let cover { Image(uiImage: cover.image).resizable().scaledToFill() } else { Icon("music_note", size: min(points / 2, 96)).foregroundStyle(tint) }
            }
            .clipped()
            .accessibilityHidden(true)
            .task(id: track) {
                guard let track else { cover = nil; onLoad(nil); return }
                let found = await CoverStore.shared.cover(track, url: library.url(for: track), points: points, scale: scale)
                guard !Task.isCancelled else { return }
                cover = found
                onLoad(found)
            }
    }
}

struct MediaRow<Trailing: View>: View {
    let title: String
    let subtitle: String
    let cover: Track?
    var round = false
    var highlighted = false
    let action: () -> Void
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: 0) {
            Button(action: action) {
                HStack(spacing: 14) {
                    CoverView(track: cover, points: 52).frame(width: 52, height: 52).clipShape(.rect(cornerRadius: round ? 26 : 4))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title).text(.rowTitle, highlighted ? Ink.accent : Ink.text).lineLimit(1)
                        if !subtitle.isEmpty { Text(subtitle).text(.small, Ink.secondary).lineLimit(1) }
                    }
                    Spacer(minLength: 0)
                }
                .frame(minHeight: 66).contentShape(Rectangle())
            }
            .buttonStyle(.plain).accessibilityAddTraits(highlighted ? [.isButton, .isSelected] : .isButton)
            trailing
        }
        .padding(.leading, screenEdge).padding(.trailing, 8)
    }
}

struct TrackRow: View {
    @Environment(Player.self) private var player
    let track: Track
    let action: () -> Void

    var body: some View {
        MediaRow(title: track.title, subtitle: track.subtitle, cover: track, highlighted: player.track?.id == track.id, action: action) { TrackMenu(track: track) }
    }
}

struct TrackMenu: View {
    @Environment(Player.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(\.openGroup) private var openGroup
    let track: Track
    @State private var confirming = false

    var body: some View {
        Menu {
            Button("Tocar a seguir") { player.playNext(track) }
            Button("Adicionar à fila") { player.addToQueue(track) }
            if let album = library.catalog.album(of: track) { Button("Ir para o álbum") { openGroup(album) } }
            if let artist = library.catalog.artist(of: track) { Button("Ir para o artista") { openGroup(artist) } }
            if track.source == .file { Button("Apagar do app", role: .destructive) { confirming = true } }
        } label: {
            Icon("more").foregroundStyle(Ink.secondary).frame(width: 48, height: 48).contentShape(Rectangle())
        }
        .accessibilityLabel("Mais opções de \(track.title)")
        .confirmationDialog("Apagar \(track.title)?", isPresented: $confirming, titleVisibility: .visible) {
            Button("Apagar do app", role: .destructive) { Task { await library.delete(track) } }
        } message: { Text("A cópia guardada no app será apagada. O arquivo original não muda.") }
    }
}

/// Escolha de arquivos e pastas do app Arquivos.
struct Importer: ViewModifier {
    @Environment(LibraryStore.self) private var library
    @Binding var open: Bool

    func body(content: Content) -> some View {
        content.fileImporter(isPresented: $open, allowedContentTypes: [.audio, .folder], allowsMultipleSelection: true) { result in
            switch result {
            case .success(let urls): Task { await library.importFiles(urls) }
            case .failure: library.message = "Não foi possível abrir os arquivos escolhidos."
            }
        }
    }
}

/// Biblioteca sem músicas: os dois caminhos para trazer músicas.
struct EmptyLibrary: View {
    @Environment(LibraryStore.self) private var library
    let onImport: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            if library.ready {
                Text("Traga suas músicas").text(.title)
                Text("Escolha músicas ou pastas no app Arquivos. O app guarda uma cópia e toca sem internet.").text(.body, Ink.secondary)
                PillButton(title: "Importar músicas", icon: "add", primary: true, action: onImport)
                PillButton(title: "Usar as do app Música", icon: "library") { Task { await library.setUsesMusicApp(true) } }
                if library.musicAppDenied { MusicAppDenied() }
            } else {
                Text("Procurando músicas…").text(.body, Ink.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading).padding(screenEdge)
    }
}

struct MusicAppDenied: View {
    @Environment(\.openURL) private var openURL
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("O acesso ao app Música está desligado nos Ajustes do iPhone.").text(.small, Ink.secondary)
            Button("Abrir Ajustes") { openURL(URL(string: UIApplication.openSettingsURLString)!) }.text(.button, Ink.accent).frame(minHeight: 44)
        }
    }
}
