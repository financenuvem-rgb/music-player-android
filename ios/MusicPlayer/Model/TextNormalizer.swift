import Foundation

/// Mesma regra do app Android: minúsculas, sem acentos, pontuação vira espaço. "Ação & Reação" vira "acao reacao".
enum TextNormalizer {
    static func normalize(_ input: String?) -> String {
        guard let input else { return "" }
        let folded = input.decomposedStringWithCompatibilityMapping.unicodeScalars
            .filter { $0.properties.generalCategory != .nonspacingMark }
        return String(String.UnicodeScalarView(folded)).lowercased().replacingOccurrences(of: "ß", with: "ss")
            .components(separatedBy: CharacterSet.alphanumerics.inverted).filter { !$0.isEmpty }.joined(separator: " ")
    }

    /// Todas as palavras de `query`, já normalizada, começam alguma palavra de `text`.
    static func matches(_ query: String, _ text: String) -> Bool {
        guard !query.isEmpty else { return false }
        let words = normalize(text).split(separator: " ")
        return query.split(separator: " ").allSatisfy { q in words.contains { $0.hasPrefix(q) } }
    }
}
