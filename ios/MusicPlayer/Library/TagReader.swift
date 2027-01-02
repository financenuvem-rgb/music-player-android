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
        return withAudioFile(url) { file in
            var data: Unmanaged<CFData>?
            var size = UInt32(MemoryLayout.size(ofValue: data))
            guard AudioFileGetProperty(file, kAudioFilePropertyAlbumArtwork, &size, &data) == noErr else { return nil }
            return data?.takeRetainedValue() as Data?
        }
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
