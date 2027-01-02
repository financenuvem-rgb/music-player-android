import AVFoundation
import UniformTypeIdentifiers

/// A pasta do app: aparece no app Arquivos e no computador, e guarda uma cópia de cada música importada.
struct MusicFolder: Sendable {
    let root: URL

    struct ImportResult: Equatable, Sendable {
        var added = 0, repeated = 0, failed = 0
    }

    struct Found: Sendable { let path: String, url: URL, size: Int, modified: Date, created: Date }

    func url(_ path: String) -> URL { root.appending(path: path) }

    static func isAudio(_ url: URL) -> Bool { UTType(filenameExtension: url.pathExtension)?.conforms(to: .audio) == true }

    /// Arquivos de áudio em `folder`, com as subpastas.
    private func audioFiles(in folder: URL) -> [URL] {
        let all = FileManager.default.enumerator(at: folder, includingPropertiesForKeys: [.isRegularFileKey], options: [.skipsHiddenFiles, .skipsPackageDescendants])
        return (all?.allObjects as? [URL] ?? []).filter { Self.isAudio($0) && (try? $0.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true }
    }

    func scan() -> [Found] {
        let base = root.resolvingSymlinksInPath().path(percentEncoded: false)
        let prefix = base.hasSuffix("/") ? base : base + "/"
        return audioFiles(in: root).compactMap { url in
            let full = url.resolvingSymlinksInPath().path(percentEncoded: false)
            guard full.hasPrefix(prefix),
                  let v = try? url.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey, .addedToDirectoryDateKey, .creationDateKey]) else { return nil }
            return Found(path: String(full.dropFirst(prefix.count)), url: url, size: v.fileSize ?? 0,
                         modified: v.contentModificationDate ?? .distantPast, created: v.addedToDirectoryDate ?? v.creationDate ?? .now)
        }
    }

    /// Copia músicas e pastas escolhidas. O original não muda.
    func importFiles(_ picked: [URL]) async -> ImportResult {
        var result = ImportResult()
        for url in picked {
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            if (try? url.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) == true {
                let folder = root.appending(path: url.lastPathComponent)
                for file in audioFiles(in: url) { await copy(file, to: folder, &result) }
            } else {
                await copy(url, to: root, &result)
            }
        }
        return result
    }

    private func copy(_ source: URL, to folder: URL, _ result: inout ImportResult) async {
        let fm = FileManager.default
        // A cópia só ganha o nome final depois de conferida: uma importação interrompida não deixa arquivo pela metade.
        let temp = fm.temporaryDirectory.appending(path: UUID().uuidString + "." + source.pathExtension)
        defer { try? fm.removeItem(at: temp) }
        do {
            try coordinatedCopy(source, temp)
            guard try await AVURLAsset(url: temp).load(.isPlayable) else { result.failed += 1; return }
            try fm.createDirectory(at: folder, withIntermediateDirectories: true)
            let name = source.deletingPathExtension().lastPathComponent
            var target = folder.appending(path: source.lastPathComponent)
            var n = 2
            while fm.fileExists(atPath: target.path(percentEncoded: false)) {
                if fm.contentsEqual(atPath: target.path(percentEncoded: false), andPath: temp.path(percentEncoded: false)) { result.repeated += 1; return }
                target = folder.appending(path: "\(name) \(n).\(source.pathExtension)")
                n += 1
            }
            try fm.moveItem(at: temp, to: target)
            result.added += 1
        } catch {
            result.failed += 1
        }
    }

    /// A leitura coordenada baixa antes o arquivo que ainda está só no iCloud.
    private func coordinatedCopy(_ source: URL, _ target: URL) throws {
        var outer: NSError?
        var inner: Error?
        NSFileCoordinator().coordinate(readingItemAt: source, options: .withoutChanges, error: &outer) { url in
            do { try FileManager.default.copyItem(at: url, to: target) } catch { inner = error }
        }
        if let error = outer ?? inner { throw error }
    }
}
