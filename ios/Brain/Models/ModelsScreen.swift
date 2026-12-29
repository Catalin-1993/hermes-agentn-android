import HermesKit
import SwiftUI

/// Which model answers, and the providers to choose from.
struct ModelsScreen: View {
    @Environment(ModelStore.self) private var models
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List {
            if let choice = models.choice {
                Section("In use") {
                    LabeledContent {
                        Text(verbatim: choice.model)
                    } label: {
                        Text(verbatim: ModelProvider.with(id: choice.provider).title)
                    }
                }
            }
            Section("With your own key") {
                ForEach(ModelProvider.known.filter(\.popular), content: link)
                DisclosureGroup("More providers") {
                    ForEach(ModelProvider.known.filter { !$0.popular }, content: link)
                }
            }
            Section {
                link(to: .custom)
            } footer: {
                Text("Any address that speaks the OpenAI format")
            }
        }
        .navigationTitle("Models")
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(for: ModelProvider.self) { ProviderScreen(provider: $0, current: models.choice, done: dismiss) }
    }

    private func link(to provider: ModelProvider) -> some View {
        NavigationLink(value: provider) { Text(verbatim: provider.title) }
    }
}

extension ModelProvider {
    static func with(id: String) -> ModelProvider { known.first { $0.id == id } ?? .custom }

    var title: String { name.isEmpty ? String(localized: "Another server") : name }
}
