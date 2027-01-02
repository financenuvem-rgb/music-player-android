import AVFoundation
import Combine
import MediaPlayer
import Observation

/// Toca a fila, também em segundo plano, e atende à tela bloqueada, à Central de Controle e ao fone.
@MainActor @Observable
final class Player {
    private(set) var queue = PlayQueue()
    private(set) var track: Track?
    private(set) var isPlaying = false
    private(set) var position: TimeInterval = 0
    private(set) var duration: TimeInterval = 0
    var message: String?

    @ObservationIgnored private let engine = AVPlayer()
    @ObservationIgnored private let library: LibraryStore
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var observers: [NSObjectProtocol] = []
    @ObservationIgnored private var itemStatus: AnyCancellable?
    @ObservationIgnored private var resumeAfterInterruption = false
    @ObservationIgnored private var seeking = false
    /// Músicas seguidas que falharam: para em vez de girar para sempre na fila.
    @ObservationIgnored private var failures = 0

    init(library: LibraryStore, defaults: UserDefaults = .standard) {
        self.library = library
        self.defaults = defaults
        engine.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 2), queue: .main) { [weak self] time in
            MainActor.assumeIsolated { self?.tick(time.seconds) }
        }
        observeSystem()
        setUpRemote()
        restore()
    }

    // MARK: Comandos

    func play(_ tracks: [Track], at index: Int) {
        guard !tracks.isEmpty else { return }
        queue.start(tracks.map(\.id), at: index)
        failures = 0
        load(play: true)
    }

    func shuffleAll(_ tracks: [Track]) {
        guard !tracks.isEmpty else { return }
        queue.start(tracks.map(\.id), at: .random(in: tracks.indices), shuffle: true)
        failures = 0
        load(play: true)
    }

    func togglePlay() { isPlaying ? pause() : resume() }

    func resume() {
        guard track != nil else { return }
        if engine.currentItem == nil || engine.currentItem?.status == .failed { load(play: true, at: position); return }
        if duration > 0, position >= duration - 0.3 { seek(to: 0) }
        guard activateSession() else { return }
        engine.play()
        isPlaying = true
        publish()
    }

    func pause() {
        engine.pause()
        isPlaying = false
        publish()
        save()
    }

    func next() {
        failures = 0
        if queue.advance(automatic: false) { load(play: isPlaying) }
    }

    /// Como no Android: depois de 3 segundos volta ao começo da mesma música.
    func previous() {
        failures = 0
        if position > 3 { seek(to: 0); return }
        queue.back()
        load(play: isPlaying)
    }

    func seek(to seconds: TimeInterval) {
        guard engine.currentItem != nil else { return }
        position = min(max(seconds, 0), duration)
        seeking = true
        engine.seek(to: CMTime(seconds: position, preferredTimescale: 1000), toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] done in
            Task { @MainActor in
                guard let self, done else { return }
                self.seeking = false
                self.publish()
            }
        }
        publish()
    }

    func toggleShuffle() { queue.toggleShuffle(); publish(); save() }
    func cycleRepeat() {
        queue.repeatMode = switch queue.repeatMode { case .off: .all; case .all: .one; case .one: .off }
        publish(); save()
    }

    func jump(to entry: PlayQueue.Entry) { failures = 0; queue.jump(to: entry.id); load(play: true) }
    func playNext(_ t: Track) { if queue.entries.isEmpty { play([t], at: 0) } else { queue.playNext(t.id); publish(); save() } }
    func addToQueue(_ t: Track) { if queue.entries.isEmpty { play([t], at: 0) } else { queue.append(t.id); publish(); save() } }
    func moveInQueue(from: IndexSet, to: Int) { queue.move(from: from, to: to); publish(); save() }
    func removeFromQueue(_ ids: Set<UUID>) { dropFromQueue { ids.contains($0.id) } }

    /// Tira da fila o que saiu da biblioteca e atualiza os dados da música atual.
    func libraryChanged() {
        let known = library.catalog.byID
        guard library.ready else { return }
        dropFromQueue { known[$0.track] == nil }
        if let id = queue.current?.track, let fresh = known[id], fresh != track { track = fresh; publish() }
    }

    private func dropFromQueue(_ gone: (PlayQueue.Entry) -> Bool) {
        guard queue.entries.contains(where: gone) else { return }
        if queue.remove(where: gone) { load(play: isPlaying && !queue.entries.isEmpty) } else { publish(); save() }
    }

    // MARK: Motor

    private func load(play: Bool, at start: TimeInterval = 0) {
        guard let id = queue.current?.track, let next = library.catalog.byID[id], let url = library.url(for: next) else { stop(); return }
        track = next
        duration = next.duration
        position = start
        seeking = false
        let item = AVPlayerItem(asset: AVURLAsset(url: url, options: [AVURLAssetPreferPreciseDurationAndTimingKey: true]))
        itemStatus = item.publisher(for: \.status).receive(on: DispatchQueue.main).sink { [weak self, weak item] status in
            MainActor.assumeIsolated {
                guard let self, let item, item === self.engine.currentItem else { return }
                if status == .failed { self.failed() }
                if status == .readyToPlay, item.duration.seconds.isFinite { self.duration = item.duration.seconds; self.publish() }
            }
        }
        engine.replaceCurrentItem(with: item)
        if start > 0 { seek(to: start) }
        if play, activateSession() { engine.play(); isPlaying = true } else { engine.pause(); isPlaying = false }
        publish()
        save()
    }

    private func stop() {
        itemStatus = nil
        engine.replaceCurrentItem(with: nil)
        track = nil
        isPlaying = false
        position = 0
        duration = 0
        queue.remove { _ in true }
        publish()
        save()
    }

    private func finished() {
        failures = 0
        if queue.advance(automatic: true) { load(play: true); return }
        isPlaying = false
        position = duration
        publish()
        save()
    }

    private func failed() {
        failures += 1
        message = "Não foi possível tocar \(track?.title ?? "esta música")."
        if isPlaying, failures < queue.entries.count, queue.advance(automatic: false) { load(play: true); return }
        engine.pause()
        isPlaying = false
        publish()
    }

    private func tick(_ seconds: TimeInterval) {
        guard isPlaying, !seeking, seconds.isFinite, engine.currentItem?.status == .readyToPlay else { return }
        position = min(seconds, duration)
        if seconds > 1 { failures = 0 }
        if Int(seconds * 2) % 20 == 0 { save() }
    }

    private func activateSession() -> Bool {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default, policy: .longFormAudio)
            try session.setActive(true)
            return true
        } catch {
            message = "Outro app está usando o som. Tente de novo."
            return false
        }
    }

    // MARK: Sistema

    private func observe(_ name: Notification.Name, _ body: @escaping @MainActor (Notification) -> Void) {
        observers.append(NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) { note in
            nonisolated(unsafe) let note = note
            MainActor.assumeIsolated { body(note) }
        })
    }

    private func observeSystem() {
        observe(AVPlayerItem.didPlayToEndTimeNotification) { [weak self] n in
            guard let self, n.object as? AVPlayerItem === self.engine.currentItem else { return }
            self.finished()
        }
        observe(AVPlayerItem.failedToPlayToEndTimeNotification) { [weak self] n in
            guard let self, n.object as? AVPlayerItem === self.engine.currentItem else { return }
            self.failed()
        }
        // Ligação, alarme ou outro app: pausa e volta sozinho quando o sistema permitir.
        observe(AVAudioSession.interruptionNotification) { [weak self] n in
            guard let self, let raw = n.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt else { return }
            if raw == AVAudioSession.InterruptionType.began.rawValue {
                self.resumeAfterInterruption = self.isPlaying
                if self.isPlaying { self.pause() }
            } else if self.resumeAfterInterruption {
                self.resumeAfterInterruption = false
                let options = AVAudioSession.InterruptionOptions(rawValue: n.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0)
                if options.contains(.shouldResume) { self.resume() }
            }
        }
        // Fone ou carro desconectado: pausa em vez de tocar no alto-falante.
        observe(AVAudioSession.routeChangeNotification) { [weak self] n in
            guard let self, self.isPlaying, n.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue else { return }
            self.pause()
        }
        observe(AVAudioSession.mediaServicesWereResetNotification) { [weak self] _ in
            guard let self, self.track != nil else { return }
            self.load(play: false, at: self.position)
        }
    }

    private func setUpRemote() {
        let c = MPRemoteCommandCenter.shared()
        func on(_ command: MPRemoteCommand, _ action: @escaping @MainActor (Player, MPRemoteCommandEvent) -> Void) {
            command.addTarget { [weak self] event in
                nonisolated(unsafe) let event = event
                return MainActor.assumeIsolated {
                    guard let self, self.track != nil else { return .noActionableNowPlayingItem }
                    action(self, event)
                    return .success
                }
            }
        }
        on(c.playCommand) { p, _ in p.resume() }
        on(c.pauseCommand) { p, _ in p.pause() }
        on(c.togglePlayPauseCommand) { p, _ in p.togglePlay() }
        on(c.nextTrackCommand) { p, _ in p.next() }
        on(c.previousTrackCommand) { p, _ in p.previous() }
        on(c.changePlaybackPositionCommand) { p, e in
            if let e = e as? MPChangePlaybackPositionCommandEvent { p.seek(to: e.positionTime) }
        }
    }

    /// Dados da tela bloqueada. O sistema conta o tempo sozinho a partir daqui.
    private func publish() {
        let center = MPNowPlayingInfoCenter.default()
        MPRemoteCommandCenter.shared().nextTrackCommand.isEnabled = queue.hasNext
        guard let track else { center.nowPlayingInfo = nil; return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: track.title, MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: position, MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? 1.0 : 0.0,
            MPNowPlayingInfoPropertyMediaType: MPNowPlayingInfoMediaType.audio.rawValue,
        ]
        info[MPMediaItemPropertyArtist] = track.artist
        info[MPMediaItemPropertyAlbumTitle] = track.album
        if artwork?.id == track.id { info[MPMediaItemPropertyArtwork] = artwork?.art } else { loadArtwork(track) }
        center.nowPlayingInfo = info
    }

    @ObservationIgnored private var artwork: (id: String, art: MPMediaItemArtwork?)?

    private func loadArtwork(_ t: Track) {
        artwork = (t.id, nil)
        let url = library.url(for: t)
        Task {
            guard let cover = await CoverStore.shared.cover(t, url: url, points: 400, scale: 2), artwork?.id == t.id else { return }
            artwork = (t.id, Self.artwork(cover.image))
            publish()
        }
    }

    /// Fora do ator principal: o sistema pede a imagem em outra thread.
    private nonisolated static func artwork(_ image: UIImage) -> MPMediaItemArtwork {
        MPMediaItemArtwork(boundsSize: image.size) { _ in image }
    }

    // MARK: Retomar

    private struct Saved: Codable { var queue: PlayQueue; var position: TimeInterval }

    private func save() {
        if let data = try? JSONEncoder().encode(Saved(queue: queue, position: position)) { defaults.set(data, forKey: "queue") }
    }

    /// Reabre pausado, na mesma música e no mesmo ponto.
    private func restore() {
        guard let data = defaults.data(forKey: "queue"), let saved = try? JSONDecoder().decode(Saved.self, from: data) else { return }
        queue = saved.queue
        queue.remove { library.catalog.byID[$0.track] == nil }
        if queue.current != nil { load(play: false, at: queue.current?.track == saved.queue.current?.track ? saved.position : 0) }
    }
}
