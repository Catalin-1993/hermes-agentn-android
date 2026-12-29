import HermesKit
import SwiftUI

/// The key and the model for one provider.
struct ProviderScreen: View {
    let provider: ModelProvider
    /// Leaves the models, once this one answers.
    let done: DismissAction
    @Environment(ModelStore.self) private var models
    @State private var key = ""
    @State private var hasKey: Bool
    @State private var model: String
    @State private var address: String
    @State private var problem: String?
    @State private var isSaving = false

    init(provider: ModelProvider, current: ModelChoice?, done: DismissAction) {
        self.provider = provider
        self.done = done
        let mine = current.flatMap { $0.provider == provider.id ? $0 : nil }
        hasKey = KeyStore.key(for: provider.id) != nil
        model = mine?.model ?? provider.suggestedModel
        address = mine?.address ?? provider.address
    }

    private var isCustom: Bool { provider.id == ModelProvider.custom.id }
    private var host: String? { URL(string: address).flatMap { $0.scheme?.hasPrefix("http") == true ? $0.host() : nil } }
    /// A server of one's own may need no key.
    private var isComplete: Bool { host != nil && !model.isEmpty && (isCustom || hasKey || !key.isEmpty) }

    var body: some View {
        Form {
            if isCustom {
                Section("Address") {
                    TextField("Address", text: $address, prompt: Text(verbatim: "https://example.com/v1"))
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
            }
            Section {
                SecureField("Key", text: $key)
                if let page = provider.keyPage { Link("Get a key", destination: page) }
                if hasKey { Button("Delete the key", role: .destructive, action: deleteKey) }
            } header: {
                Text("Key")
            } footer: {
                Text(hasKey ? "Saved. Paste a new one to replace it." : "Kept only on this iPhone, in the Keychain.")
            }
            Section {
                TextField("Model", text: $model)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
            } header: {
                Text("Model")
            } footer: {
                if let host { Text("Messages go to \(host)") }
            }
            Section {
                Button("Save and use", action: save).disabled(!isComplete || isSaving)
            } footer: {
                if let problem { Text(verbatim: problem).foregroundStyle(Color(.danger)) }
            }
        }
        .navigationTitle(provider.title)
        .navigationBarTitleDisplayMode(.inline)
    }

    private func save() {
        isSaving = true
        Task {
            defer { isSaving = false }
            do {
                let choice = ModelChoice(provider: provider.id, model: model.trimmingCharacters(in: .whitespaces), address: address)
                try await models.use(choice, key: key.trimmingCharacters(in: .whitespacesAndNewlines))
                done()
            } catch {
                problem = error.localizedDescription
            }
        }
    }

    private func deleteKey() {
        KeyStore.remove(for: provider.id)
        hasKey = false
    }
}
