import SwiftUI

/// Player escuro nos dois temas, com a cor tirada da capa. Arrastar para baixo fecha.
struct PlayerScreen: View {
    @Environment(Player.self) private var player
    let onClose: () -> Void
    @State private var queueOpen = false
    @State private var cover: Cover?
    @State private var pull: CGFloat = 0
    @State private var swipe: CGFloat = 0

    var body: some View {
        let tone = (cover?.tone ?? .standard).color
        GeometryReader { g in
            let full = g.size.height + g.safeAreaInsets.top + g.safeAreaInsets.bottom
            // A capa cede altura aos controles em telas baixas.
            let coverHeight = min(max(full - 330 - g.safeAreaInsets.bottom, full * 0.38), full * 0.62)
            ZStack(alignment: .top) {
                tone
                CoverView(track: player.track, points: 400, container: .white.opacity(0.06), tint: .white.opacity(0.6)) { cover = $0 }
                    .frame(width: g.size.width, height: coverHeight)
                    .overlay { LinearGradient(stops: [.init(color: tone.opacity(0), location: 0.55), .init(color: tone, location: 1)], startPoint: .top, endPoint: .bottom) }
                    .overlay(alignment: .top) {
                        if cover != nil {
                            LinearGradient(stops: [.init(color: .black.opacity(0.62), location: 0), .init(color: .black.opacity(0.55), location: 0.6), .init(color: .clear, location: 1)],
                                           startPoint: .top, endPoint: .bottom).frame(height: 160)
                        }
                    }
                    .offset(x: swipe)
                    .gesture(drag)
                VStack(spacing: 0) {
                    HStack {
                        IconButton(icon: "expand_more", label: "Fechar player", tint: .white, action: onClose)
                        Text(player.track?.album ?? "").text(.itemTitle, .white).lineLimit(1).frame(maxWidth: .infinity)
                        Color.clear.frame(width: 48, height: 48)
                    }.padding(.horizontal, 8).padding(.top, g.safeAreaInsets.top)
                    Spacer(minLength: 0).allowsHitTesting(false)
                    controls(tone).padding(.horizontal, screenEdge).padding(.bottom, g.safeAreaInsets.bottom + 8)
                }.frame(height: full)
            }
            .frame(height: full).ignoresSafeArea()
        }
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .offset(y: pull)
        .environment(\.colorScheme, .dark)
        .preferredColorScheme(.dark)
        .accessibilityAction(.escape, onClose)
        .sheet(isPresented: $queueOpen) { QueueScreen() }
        .modifier(PlayerAlert(enabled: true))
    }

    /// Para os lados troca a música; para baixo fecha.
    private var drag: some Gesture {
        DragGesture(minimumDistance: 12)
            .onChanged { d in
                if abs(d.translation.width) > abs(d.translation.height) { swipe = d.translation.width; pull = 0 } else { pull = max(d.translation.height, 0); swipe = 0 }
            }
            .onEnded { _ in
                if pull > 120 { onClose(); return }
                if swipe < -72, player.queue.hasNext { player.next() } else if swipe > 72 { player.previous() }
                withAnimation(.easeOut(duration: 0.2)) { swipe = 0; pull = 0 }
            }
    }

    private func controls(_ tone: Color) -> some View {
        VStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(player.track?.title ?? "").text(.display, Ink.onPlayer).lineLimit(1).minimumScaleFactor(0.7).accessibilityAddTraits(.isHeader).accessibilityIdentifier("player-titulo")
                Text(player.track?.artist ?? " ").text(.rowTitle, Ink.onPlayerSecondary).lineLimit(1)
            }.frame(maxWidth: .infinity, alignment: .leading)
            SeekBar()
            HStack {
                toggle("shuffle", "Ordem aleatória", player.queue.shuffle ? "Ligado" : "Desligado", player.queue.shuffle) { player.toggleShuffle() }
                Spacer()
                IconButton(icon: "previous", label: "Anterior", tint: Ink.onPlayer, size: 40) { player.previous() }
                Spacer()
                Button { player.togglePlay() } label: {
                    Icon(player.isPlaying ? "pause" : "play", size: 42).foregroundStyle(tone).frame(width: 76, height: 76).background(Ink.onPlayer, in: .circle)
                }.buttonStyle(.plain).accessibilityLabel(player.isPlaying ? "Pausar" : "Tocar").accessibilityIdentifier("player-tocar")
                Spacer()
                IconButton(icon: "next", label: "Próxima", tint: Ink.onPlayer, size: 40) { player.next() }
                    .disabled(!player.queue.hasNext).opacity(player.queue.hasNext ? 1 : 0.38).accessibilityIdentifier("player-proxima")
                Spacer()
                toggle(player.queue.repeatMode == .one ? "repeat_one" : "repeat", "Repetir", repeatText, player.queue.repeatMode != .off) { player.cycleRepeat() }
            }
            Button { queueOpen = true } label: {
                HStack(spacing: 8) { Icon("queue"); Text("Fila").text(.button, Ink.onPlayer) }.foregroundStyle(Ink.onPlayer).frame(maxWidth: .infinity, minHeight: 48).contentShape(Rectangle())
            }.buttonStyle(.plain).accessibilityIdentifier("player-fila")
        }
    }

    private var repeatText: LocalizedStringKey {
        switch player.queue.repeatMode { case .off: "Desligado"; case .all: "Repetir tudo"; case .one: "Repetir uma" }
    }

    /// Ligado mostra também um ponto, para não depender só da cor.
    private func toggle(_ icon: String, _ label: LocalizedStringKey, _ state: LocalizedStringKey, _ on: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Icon(icon).foregroundStyle(on ? Ink.onPlayer : Ink.onPlayerSecondary).frame(width: 48, height: 56).contentShape(Rectangle())
                .overlay(alignment: .bottom) { Circle().fill(on ? Ink.onPlayer : .clear).frame(width: 5, height: 5).padding(.bottom, 5) }
        }.buttonStyle(.plain).accessibilityLabel(label).accessibilityValue(Text(state))
    }
}

private struct SeekBar: View {
    @Environment(Player.self) private var player
    @State private var drag: Double?

    var body: some View {
        let total = max(player.duration, 0.1)
        let fraction = drag ?? min(player.position / total, 1)
        let shown = drag.map { $0 * total } ?? player.position
        VStack(spacing: 0) {
            GeometryReader { g in
                let height: CGFloat = drag == nil ? 3 : 6
                ZStack(alignment: .leading) {
                    Capsule().fill(Ink.onPlayer.opacity(0.3)).frame(height: height)
                    Capsule().fill(Ink.onPlayer).frame(width: g.size.width * fraction, height: height)
                    Circle().fill(Ink.onPlayer).frame(width: 14, height: 14).offset(x: (g.size.width - 14) * fraction)
                }
                .frame(maxHeight: .infinity).contentShape(Rectangle())
                .gesture(DragGesture(minimumDistance: 0)
                    .onChanged { drag = min(max($0.location.x / g.size.width, 0), 1) }
                    .onEnded { player.seek(to: min(max($0.location.x / g.size.width, 0), 1) * total); drag = nil })
            }.frame(height: 32)
            HStack {
                Text(clock(shown)).text(.label, Ink.onPlayerSecondary).accessibilityIdentifier("player-tempo")
                Spacer()
                Text("−" + clock(total - shown)).text(.label, Ink.onPlayerSecondary)
            }.monospacedDigit()
        }
        .accessibilityElement(children: .ignore).accessibilityLabel("Progresso da música").accessibilityValue("\(clock(shown)) de \(clock(player.duration))")
        .accessibilityIdentifier("player-progresso")
        .accessibilityAdjustableAction { player.seek(to: player.position + ($0 == .increment ? 10 : -10)) }
    }
}

struct QueueScreen: View {
    @Environment(Player.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(player.queue.entries) { e in
                    let track = library.catalog.byID[e.track]
                    let on = player.queue.current?.id == e.id
                    Button { player.jump(to: e) } label: {
                        HStack(spacing: 12) {
                            CoverView(track: track, points: 44).frame(width: 44, height: 44).clipShape(.rect(cornerRadius: 4))
                            VStack(alignment: .leading, spacing: 1) {
                                Text(track?.title ?? "").text(.rowTitle, on ? Ink.accent : Ink.text).lineLimit(1)
                                if let artist = track?.artist { Text(artist).text(.small, Ink.secondary).lineLimit(1) }
                            }
                            Spacer(minLength: 0)
                            if on { Icon("playing", size: 20).foregroundStyle(Ink.accent) }
                        }.contentShape(Rectangle())
                    }
                    .buttonStyle(.plain).accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
                    .listRowBackground(Ink.background).listRowSeparator(.hidden)
                }
                .onMove { player.moveInQueue(from: $0, to: $1) }
                .onDelete { offsets in player.removeFromQueue(Set(offsets.map { player.queue.entries[$0].id })) }
            }
            .listStyle(.plain).scrollContentBackground(.hidden).background(Ink.background)
            .navigationTitle("Fila").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { EditButton() }
                ToolbarItem(placement: .topBarTrailing) { Button("Fechar") { dismiss() } }
            }
            .tint(Ink.text)
        }
    }
}
