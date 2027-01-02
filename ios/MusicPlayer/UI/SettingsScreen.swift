import SwiftUI

struct SettingsScreen: View {
    @Environment(LibraryStore.self) private var library
    @AppStorage("theme") private var theme = ThemeMode.system
    let onImport: () -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                ScreenTitle(text: "Ajustes")
                VStack(alignment: .leading, spacing: 12) {
                    title("Aparência")
                    Picker("Tema", selection: $theme) { ForEach(ThemeMode.allCases, id: \.self) { Text($0.label).tag($0) } }.pickerStyle(.segmented)
                    title("Músicas").padding(.top, 20)
                    PillButton(title: "Importar músicas", icon: "add", primary: true, action: onImport)
                    Text("Também dá para copiar músicas para a pasta Music Player, no app Arquivos ou pelo computador com o cabo.").text(.small, Ink.secondary)
                    Toggle(isOn: Binding(get: { library.usesMusicApp }, set: { on in Task { await library.setUsesMusicApp(on) } })) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Músicas do app Música").text(.rowTitle)
                            Text("Mostra as que estão no iPhone e não têm proteção. As do Apple Music não podem tocar aqui.").text(.small, Ink.secondary)
                        }
                    }.tint(Ink.accent).padding(.top, 8)
                    if library.musicAppDenied { MusicAppDenied() }
                    title("Sobre").padding(.top, 20)
                    Text("Versão \(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")").text(.rowTitle)
                    Text("Sem anúncios, cadastro ou internet.").text(.small, Ink.secondary)
                }.padding(.horizontal, screenEdge)
            }.padding(.bottom, 24)
        }
    }

    private func title(_ text: LocalizedStringKey) -> some View { Text(text).text(.title).accessibilityAddTraits(.isHeader) }
}
