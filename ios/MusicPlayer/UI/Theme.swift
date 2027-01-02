import CoreText
import SwiftUI

/// Cores do visual aprovado, iguais às de ArcticTokens no Android.
enum Ink {
    static let background = pair(0xFFFFFF, 0x0D0D0E)
    static let surface = pair(0xF1F1F2, 0x1B1B1D)
    static let surfaceVariant = pair(0xE6E6E8, 0x29292C)
    static let secondary = pair(0x606065, 0xA5A5A8)
    static let accent = pair(0x1D63A8, 0x8EC5F4)
    static let text = pair(0x111112, 0xF5F5F4)
    static let onPlayer = Color.white
    static let onPlayerSecondary = Color(white: 218 / 255)

    private static func pair(_ light: UInt32, _ dark: UInt32) -> Color {
        func ui(_ v: UInt32) -> UIColor {
            UIColor(red: CGFloat(v >> 16 & 255) / 255, green: CGFloat(v >> 8 & 255) / 255, blue: CGFloat(v & 255) / 255, alpha: 1)
        }
        return Color(UIColor { $0.userInterfaceStyle == .dark ? ui(dark) : ui(light) })
    }
}

enum ThemeMode: String, CaseIterable {
    case system, light, dark
    var label: LocalizedStringKey { switch self { case .system: "Auto"; case .light: "Claro"; case .dark: "Escuro" } }
    var scheme: ColorScheme? { switch self { case .system: nil; case .light: .light; case .dark: .dark } }
}

/// Estilos de texto do app. Crescem com o tamanho de letra escolhido no iPhone.
enum TextKind {
    case display, number, title, rowTitle, itemTitle, button, body, small, label, tab

    fileprivate var spec: (file: String, size: CGFloat, style: Font.TextStyle) {
        switch self {
        case .display: ("archivo_display", 34, .largeTitle)
        case .number: ("archivo_display", 24, .title2)
        case .title: ("archivo_semibold", 20, .title3)
        case .rowTitle: ("archivo_medium", 16.5, .body)
        case .itemTitle: ("archivo_medium", 15, .subheadline)
        case .button: ("archivo_semibold", 15, .subheadline)
        case .body: ("archivo_regular", 14, .subheadline)
        case .small: ("archivo_regular", 13.5, .footnote)
        case .label: ("archivo_medium", 13, .footnote)
        case .tab: ("archivo_medium", 11.5, .caption2)
        }
    }
}

/// Os quatro arquivos da Archivo têm o mesmo nome interno, então cada um é aberto pelo arquivo e não pelo nome.
private enum Archivo {
    static let descriptors: [String: CTFontDescriptor] = {
        var out: [String: CTFontDescriptor] = [:]
        for file in ["archivo_regular", "archivo_medium", "archivo_semibold", "archivo_display"] {
            guard let url = Bundle.main.url(forResource: file, withExtension: "ttf"),
                  let found = CTFontManagerCreateFontDescriptorsFromURL(url as CFURL) as? [CTFontDescriptor] else { continue }
            out[file] = found.first
        }
        return out
    }()
}

private struct ArchivoText: ViewModifier {
    let kind: TextKind
    @ScaledMetric private var size: CGFloat

    init(_ kind: TextKind) {
        self.kind = kind
        _size = ScaledMetric(wrappedValue: kind.spec.size, relativeTo: kind.spec.style)
    }

    func body(content: Content) -> some View {
        let font = Archivo.descriptors[kind.spec.file].map { Font(CTFontCreateWithFontDescriptor($0, size, nil)) } ?? .system(size: size)
        content.font(font).tracking(kind == .display || kind == .number ? -0.025 * size : 0)
    }
}

extension View {
    func text(_ kind: TextKind, _ color: Color = Ink.text) -> some View { modifier(ArchivoText(kind)).foregroundStyle(color) }
}

/// Ícone do app (Material Symbols Rounded), o mesmo do Android.
struct Icon: View {
    let name: String
    var size: CGFloat = 24
    init(_ name: String, size: CGFloat = 24) { self.name = name; self.size = size }
    var body: some View { Image("ic_" + name).resizable().scaledToFit().frame(width: size, height: size).accessibilityHidden(true) }
}

struct IconButton: View {
    let icon: String
    let label: LocalizedStringKey
    var tint = Ink.text
    var size: CGFloat = 24
    let action: () -> Void

    var body: some View {
        Button(action: action) { Icon(icon, size: size).foregroundStyle(tint).frame(width: 48, height: 48).contentShape(Rectangle()) }
            .buttonStyle(.plain).accessibilityLabel(label)
    }
}

/// Botão de 48 pt: cor do texto no principal, cinza nos demais.
struct PillButton: View {
    let title: LocalizedStringKey
    var icon: String?
    var primary = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                if let icon { Icon(icon, size: 22) }
                Text(title).text(.button, primary ? Ink.background : Ink.text).multilineTextAlignment(.center)
            }
            .foregroundStyle(primary ? Ink.background : Ink.text)
            .padding(.horizontal, 16).frame(maxWidth: .infinity, minHeight: 48)
            .background(primary ? Ink.text : Ink.surfaceVariant, in: .rect(cornerRadius: 8))
        }.buttonStyle(.plain)
    }
}
