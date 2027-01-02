import AudioToolbox
import AVFoundation

/// Lê etiquetas e capa de um arquivo de áudio. Nulo quando o iPhone não consegue tocar o arquivo.
enum TagReader {
    struct Tags {
        var title, artist, album, albumArtist: String?
        var trackNo, discNo: Int?
        var duration: TimeInterval
    }

    static func read(_ url: URL) async -> Tags? {
        let asset = AVURLAsset(url: url)
        guard let (playable, protected, duration) = try? await asset.load(.isPlayable, .hasProtectedContent, .duration),
              playable, !protected, duration.seconds.isFinite, duration.seconds > 0 else { return nil }
        let items = (try? await asset.load(.metadata)) ?? []

        func item(_ ids: [AVMetadataIdentifier]) -> AVMetadataItem? {
            ids.lazy.compactMap { AVMetadataItem.metadataItems(from: items, filteredByIdentifier: $0).first }.first
        }
        func text(_ ids: AVMetadataIdentifier...) async -> String? {
            guard let found = item(ids) else { return nil }
            return clean(try? await found.load(.stringValue))
        }
        /// "3/12" no MP3; oito bytes no M4A, com o número nos bytes 2 e 3.
        func number(_ ids: AVMetadataIdentifier...) async -> Int? {
            guard let found = item(ids) else { return nil }
            if let s = try? await found.load(.stringValue), let n = leadingNumber(s) { return n }
            guard let d = try? await found.load(.dataValue), d.count >= 4 else { return nil }
            let n = Int(d[d.startIndex + 2]) << 8 | Int(d[d.startIndex + 3])
            return n > 0 ? n : nil
        }

        // O AVFoundation não entrega as etiquetas do FLAC; o AudioToolbox entrega.
        let extra = infoDictionary(url)
        return Tags(
            title: await text(.commonIdentifierTitle) ?? extra["title"],
            artist: await text(.commonIdentifierArtist) ?? extra["artist"],
            album: await text(.commonIdentifierAlbumName) ?? extra["album"],
            albumArtist: await text(.id3MetadataBand, .iTunesMetadataAlbumArtist) ?? extra["album artist"] ?? extra["album_artist"],
            trackNo: await number(.id3MetadataTrackNumber, .iTunesMetadataTrackNumber) ?? extra["track number"].flatMap(leadingNumber),
            discNo: await number(.id3MetadataPartOfASet, .iTunesMetadataDiscNumber) ?? extra["disc number"].flatMap(leadingNumber),
            duration: duration.seconds
        )
    }

    /// Só a capa gravada dentro do arquivo.
    static func cover(_ url: URL) async -> Data? {
        let items = (try? await AVURLAsset(url: url).load(.commonMetadata)) ?? []
        if let art = AVMetadataItem.metadataItems(from: items, filteredByIdentifier: .commonIdentifierArtwork).first,
           let data = try? await art.load(.dataValue) { return data }
        return flacCover(url)
    }

    /// O iPhone não entrega a capa do FLAC: ela fica no bloco 6 do começo do arquivo.
    private static func flacCover(_ url: URL) -> Data? {
        guard let file = try? FileHandle(forReadingFrom: url) else { return nil }
        defer { try? file.close() }
        func read(_ n: Int) -> Data? { (try? file.read(upToCount: n)).flatMap { $0.count == n ? $0 : nil } }
        func int(_ d: Data) -> Int { d.reduce(0) { $0 << 8 | Int($1) } }
        guard read(4) == Data("fLaC".utf8) else { return nil }
        while let head = read(4) {
            let size = int(head.dropFirst())
            if head[head.startIndex] & 0x7F == 6 {
                guard let block = read(size) else { return nil }
                // Tipo, formato, descrição, 16 bytes de medidas e, por fim, a imagem com o tamanho na frente.
                var at = block.startIndex + 4
                func field() -> Data? {
                    guard at + 4 <= block.endIndex else { return nil }
                    let start = at + 4, end = start + int(block[at..<start])
                    guard end <= block.endIndex else { return nil }
                    at = end
                    return block[start..<end]
                }
                guard field() != nil, field() != nil else { return nil }
                at += 16
                return field().map { Data($0) }
            }
            if head[head.startIndex] & 0x80 != 0 { return nil }
            guard let here = try? file.offset(), (try? file.seek(toOffset: here + UInt64(size))) != nil else { return nil }
        }
        return nil
    }

    private static func infoDictionary(_ url: URL) -> [String: String] {
        let found: [String: String]? = withAudioFile(url) { file in
            var info: Unmanaged<CFDictionary>?
            var size = UInt32(MemoryLayout.size(ofValue: info))
            guard AudioFileGetProperty(file, kAudioFilePropertyInfoDictionary, &size, &info) == noErr,
                  let dict = info?.takeRetainedValue() as? [String: Any] else { return nil }
            return Dictionary(dict.compactMap { k, v in clean(v as? String).map { (k.lowercased(), $0) } }, uniquingKeysWith: { a, _ in a })
        }
        return found ?? [:]
    }

    private static func withAudioFile<T>(_ url: URL, _ body: (AudioFileID) -> T?) -> T? {
        var file: AudioFileID?
        guard AudioFileOpenURL(url as CFURL, .readPermission, 0, &file) == noErr, let file else { return nil }
        defer { AudioFileClose(file) }
        return body(file)
    }

    private static func clean(_ s: String?) -> String? {
        let t = s?.trimmingCharacters(in: .whitespacesAndNewlines.union(.controlCharacters))
        return t?.isEmpty == false ? t : nil
    }

    private static func leadingNumber(_ s: String) -> Int? {
        Int(s.prefix { $0.isNumber }).flatMap { $0 > 0 ? $0 : nil }
    }
}
