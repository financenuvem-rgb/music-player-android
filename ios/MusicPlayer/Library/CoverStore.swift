import ImageIO
import MediaPlayer
import SwiftUI

/// Capa com o tom escuro tirado dela, usado no fundo do player.
final class Cover: Sendable {
    let image: UIImage
    let tone: CoverTone
    init(_ image: UIImage) { self.image = image; tone = CoverTone(image) }
}

/// Capas reduzidas em dois tamanhos. A memória é liberada pelo sistema quando falta.
actor CoverStore {
    static let shared = CoverStore()
    static let sizes: [CGFloat] = [192, 1080]

    private final class Entry { let cover: Cover?; init(_ c: Cover?) { cover = c } }
    private let cache: NSCache<NSString, Entry> = { let c = NSCache<NSString, Entry>(); c.totalCostLimit = 96 << 20; return c }()
    private var loading: [String: Task<Cover?, Never>] = [:]

    func cover(_ track: Track, url: URL?, points: CGFloat, scale: CGFloat) async -> Cover? {
        let size = Self.sizes.first { $0 >= points * scale } ?? Self.sizes.last!
        let key = "\(track.id)|\(track.modifiedAt.timeIntervalSince1970)|\(size)"
        if let hit = cache.object(forKey: key as NSString) { return hit.cover }
        if let running = loading[key] { return await running.value }
        let task = Task.detached(priority: .utility) { await Self.load(track, url, size) }
        loading[key] = task
        let cover = await task.value
        loading[key] = nil
        let cost = cover.map { Int($0.image.size.width * $0.image.size.height * 4) } ?? 1
        cache.setObject(Entry(cover), forKey: key as NSString, cost: cost)
        return cover
    }

    private static func load(_ track: Track, _ url: URL?, _ size: CGFloat) async -> Cover? {
        if track.source == .musicApp {
            let query = MPMediaQuery.songs()
            query.addFilterPredicate(MPMediaPropertyPredicate(value: UInt64(track.id.dropFirst("musica:".count)), forProperty: MPMediaItemPropertyPersistentID))
            return query.items?.first?.artwork?.image(at: CGSize(width: size, height: size)).map(Cover.init)
        }
        guard let url, let data = await TagReader.cover(url), let source = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, [
                  kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceThumbnailMaxPixelSize: size,
                  kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceShouldCacheImmediately: true,
              ] as CFDictionary) else { return nil }
        return Cover(UIImage(cgImage: image))
    }
}

/// Mesmo cálculo do Android: só a matiz vem da capa; claridade e saturação são fixas para o texto branco ficar legível.
struct CoverTone: Equatable, Sendable {
    let hue: Double, saturation: Double
    static let standard = CoverTone(hue: 208, saturation: 0.06)
    private static let lightness = 0.13

    var color: Color {
        let c = (1 - abs(2 * Self.lightness - 1)) * saturation
        let top = Self.lightness + c / 2
        return Color(hue: hue / 360, saturation: top == 0 ? 0 : 2 * (1 - Self.lightness / top), brightness: top)
    }

    init(hue: Double, saturation: Double) { self.hue = hue; self.saturation = saturation }

    init(_ image: UIImage) {
        let n = 24
        var px = [UInt8](repeating: 0, count: n * n * 4)
        let drawn = px.withUnsafeMutableBytes { buffer -> Bool in
            guard let cg = image.cgImage, let ctx = CGContext(data: buffer.baseAddress, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n * 4,
                                                              space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return false }
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: n, height: n))
            return true
        }
        self = drawn ? CoverTone(pixels: px) : .standard
    }

    /// Pixels em RGBA.
    init(pixels px: [UInt8]) {
        let buckets = 24
        var area = [Double](repeating: 0, count: buckets)
        for i in stride(from: 0, to: px.count, by: 4) {
            let r = Double(px[i]) / 255, g = Double(px[i + 1]) / 255, b = Double(px[i + 2]) / 255
            let hi = max(r, g, b), lo = min(r, g, b), d = hi - lo, l = (hi + lo) / 2
            guard d > 0, l >= 0.06, l <= 0.95 else { continue }
            let s = d / (1 - abs(2 * l - 1))
            guard s >= 0.12 else { continue }
            let h = hi == r ? ((g - b) / d + 6).truncatingRemainder(dividingBy: 6) : hi == g ? (b - r) / d + 2 : (r - g) / d + 4
            area[min(Int(h / 6 * Double(buckets)), buckets - 1)] += s
        }
        guard area.reduce(0, +) >= Double(px.count / 4) * 0.02, let top = area.indices.max(by: { area[$0] < area[$1] }) else { self = .standard; return }
        self.init(hue: (Double(top) + 0.5) * 360 / Double(buckets), saturation: 0.42)
    }
}
