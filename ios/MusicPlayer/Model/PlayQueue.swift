import Foundation

enum RepeatMode: String, Codable { case off, all, one }

/// Fila de reprodução, sem dependência de áudio. Cada entrada tem identidade própria: a mesma música pode aparecer duas vezes.
struct PlayQueue: Codable, Equatable {
    struct Entry: Codable, Equatable, Identifiable {
        var id = UUID()
        var track: String
    }

    private(set) var entries: [Entry] = []
    /// Ordem antes do aleatório, para voltar a ela.
    private var original: [Entry] = []
    private(set) var index = 0
    private(set) var shuffle = false
    var repeatMode = RepeatMode.off

    var current: Entry? { entries.indices.contains(index) ? entries[index] : nil }
    var hasNext: Bool { !entries.isEmpty && (index + 1 < entries.count || repeatMode == .all) }

    mutating func start(_ tracks: [String], at position: Int, shuffle: Bool? = nil) {
        original = tracks.map { Entry(track: $0) }
        entries = original
        index = min(max(position, 0), max(tracks.count - 1, 0))
        self.shuffle = shuffle ?? self.shuffle
        if self.shuffle { shuffleAroundCurrent() }
    }

    mutating func toggleShuffle() {
        shuffle.toggle()
        if shuffle { shuffleAroundCurrent(); return }
        let now = current?.id
        entries = original
        index = entries.firstIndex { $0.id == now } ?? 0
    }

    /// Avança. Falso quando a fila acabou. `automatic`: a música terminou sozinha, então "repetir uma" vale.
    mutating func advance(automatic: Bool) -> Bool {
        guard !entries.isEmpty else { return false }
        if automatic && repeatMode == .one { return true }
        if index + 1 < entries.count { index += 1; return true }
        guard repeatMode == .all else { return false }
        index = 0
        return true
    }

    mutating func back() {
        if index > 0 { index -= 1 } else if repeatMode == .all { index = max(entries.count - 1, 0) }
    }

    mutating func jump(to id: UUID) {
        if let i = entries.firstIndex(where: { $0.id == id }) { index = i }
    }

    mutating func playNext(_ track: String) {
        let entry = Entry(track: track)
        let after = current.flatMap { now in original.firstIndex { $0.id == now.id } }
        original.insert(entry, at: after.map { $0 + 1 } ?? original.count)
        entries.insert(entry, at: min(index + 1, entries.count))
    }

    mutating func append(_ track: String) {
        let entry = Entry(track: track)
        original.append(entry)
        entries.append(entry)
    }

    mutating func move(from: IndexSet, to: Int) {
        let now = current?.id
        let moving = from.map { entries[$0] }
        let target = to - from.filter { $0 < to }.count
        entries = entries.enumerated().filter { !from.contains($0.offset) }.map(\.element)
        entries.insert(contentsOf: moving, at: target)
        if !shuffle { original = entries }
        index = entries.firstIndex { $0.id == now } ?? 0
    }

    /// Tira entradas da fila. Verdadeiro quando a atual saiu e a seguinte assumiu o lugar.
    @discardableResult
    mutating func remove(where gone: (Entry) -> Bool) -> Bool {
        let removedCurrent = current.map(gone) ?? false
        let before = entries.prefix(index).filter(gone).count
        entries.removeAll(where: gone)
        original.removeAll(where: gone)
        index = min(index - before, max(entries.count - 1, 0))
        return removedCurrent
    }

    private mutating func shuffleAroundCurrent() {
        guard let now = current else { return }
        entries = [now] + entries.filter { $0.id != now.id }.shuffled()
        index = 0
    }
}
