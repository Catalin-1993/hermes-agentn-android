import SwiftUI

struct SettingsScreen: View {
    @Environment(AgentRuntime.self) private var agent
    @Environment(ModelStore.self) private var models
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    var body: some View {
        NavigationStack {
            List {
                Section {
                    NavigationLink {
                        ModelsScreen()
                    } label: {
                        LabeledContent("Models") { Text(verbatim: models.choice?.model ?? "") }
                    }
                    Button {
                        openURL(URL(string: UIApplication.openSettingsURLString)!)
                    } label: {
                        LabeledContent("App language") {
                            Text(verbatim: Locale.current.localizedString(forIdentifier: Bundle.main.preferredLocalizations[0]) ?? "")
                        }
                        .foregroundStyle(.primary)
                    }
                }
                Section {
                    LabeledContent("Agent") { status }
                    LabeledContent("Version") {
                        Text(verbatim: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "")
                    }
                } footer: {
                    Text("The agent runs on this iPhone. What you write goes to the model you chose.")
                }
            }
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }

    @ViewBuilder private var status: some View {
        switch agent.state {
        case .starting: Text("Starting…")
        case .running: Text("Ready")
        case .failed: Text("Did not start").foregroundStyle(Color(.danger))
        }
    }
}
