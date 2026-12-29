import Foundation
import HermesKit
import Observation

/// The model that answers, remembered between launches.
@MainActor @Observable
final class ModelStore {
    static let shared = ModelStore()

    /// nil until the person picks one.
    private(set) var choice: ModelChoice?

    private static let storageKey = "modelChoice"

    init() {
        choice = UserDefaults.standard.data(forKey: Self.storageKey)
            .flatMap { try? JSONDecoder().decode(ModelChoice.self, from: $0) }
    }

    /// The picked model with its key, for the agent.
    var setup: ModelSetup? {
        choice.map { ModelSetup(choice: $0, key: KeyStore.key(for: $0.provider) ?? "") }
    }

    /// Answers the next messages with `choice`. An empty `key` keeps the saved one.
    func use(_ choice: ModelChoice, key: String) async throws {
        let saved = KeyStore.key(for: choice.provider) ?? ""
        try await AgentRuntime.shared.use(ModelSetup(choice: choice, key: key.isEmpty ? saved : key))
        if !key.isEmpty { try KeyStore.save(key, for: choice.provider) }
        UserDefaults.standard.set(try JSONEncoder().encode(choice), forKey: Self.storageKey)
        self.choice = choice
    }
}
