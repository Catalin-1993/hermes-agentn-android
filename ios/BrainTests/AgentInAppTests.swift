import HermesKit
import SwiftUI
import Testing
@testable import Brain

/// Uses the real agent inside the running app, through what the screens use. Only the model is scripted.
@MainActor @Suite(.serialized) struct AgentInAppTests {
    private let store = ConversationStore.shared
    private let approvals = ApprovalCenter.shared

    @Test(.timeLimit(.minutes(5))) func aConversationUsesToolsAndTheNextOneRemembers() async throws {
        // Another name each time: a skill can be created only once, and the test folder outlives a run.
        let skill = "phone-note-\(UUID().uuidString.prefix(8).lowercased())"
        let content = "---\nname: \(skill)\ndescription: Written on the phone\n---\n# Steps\nSay hello.\n"
        let step: [String: Any] = ["id": "1", "content": "Say hello", "status": "completed"]
        try await play([
            ["tool": "memory", "args": ["action": "add", "target": "user", "content": "Lives in Lisbon"]],
            ["tool": "todo_list", "args": ["todos": [step]]],
            ["tool": "skill_manage", "args": ["action": "create", "name": skill, "content": content]],
            ["text": "Everything is saved."],
        ])
        store.startNew()
        let first = store.current
        first.send("I live in Lisbon")

        let memory = try await change(by: "memory")
        #expect(memory.conversation == first.sessionID)
        try await picture("approval")
        approvals.accept(memory.id, edits: ["content": "Lives in Porto"])
        approvals.accept(try await change(by: "skill_manage").id)
        try await until { !first.isWorking }

        let turn = try #require(first.turns.last)
        #expect(turn.state == .finished)
        #expect(turn.reply == "Everything is saved.")
        #expect(turn.steps.map(\.tool) == ["memory", "todo_list", "skill_manage"])
        #expect(!turn.steps.contains(where: \.failed))
        try await until { first.turns.last?.steps.contains { $0.result.isEmpty } == false }
        try await picture("steps", of: StepsScreen(turn: try #require(first.turns.last)))

        try await play([["tool": "session_search", "args": ["query": "Lisbon"]], ["text": "In Porto."]])
        store.startNew()
        store.current.send("Where do I live?")
        try await until { !store.current.isWorking }
        #expect(store.current.turns.last?.reply == "In Porto.")
        let request = try await lastRequest()
        #expect(request.key == "test-model-key")
        #expect(request.system.contains("Lives in Porto"))
        #expect(request.system.contains(skill))
        #expect(request.toolResults.first?.contains("I live in Lisbon") == true)

        try await store.refresh()
        let stored = try #require(store.sessions.first { $0.id == first.sessionID })
        let reopened = Conversation(sessionID: stored.id)
        await reopened.load()
        #expect(reopened.turns.map(\.reply) == ["Everything is saved."])
    }

    @Test(.timeLimit(.minutes(5))) func stoppingAnswersNoAndTheConversationGoesOn() async throws {
        try await play([
            ["tool": "memory", "args": ["action": "add", "target": "user", "content": "Never saved"]],
            ["text": "Hello again."],
        ])
        store.startNew()
        let conversation = store.current
        conversation.send("Remember this")
        _ = try await change(by: "memory")
        conversation.stop()
        #expect(conversation.turns.last?.state == .stopped)
        try await until { approvals.pending.isEmpty }

        conversation.send("Hello")
        try await until { !conversation.isWorking }
        #expect(conversation.turns.last?.reply == "Hello again.")
        #expect(try await !lastRequest().system.contains("Never saved"))
    }

    @Test(.timeLimit(.minutes(5))) func onlyThisAppCanTalkToTheAgent() async throws {
        _ = try await AgentRuntime.shared.client()
        try await until { AgentRuntime.shared.state != .starting }
        guard case .running(let endpoint) = AgentRuntime.shared.state else { return }
        let stranger = GatewayClient(
            endpoint: AgentEndpoint(address: endpoint.address, key: "guess"), transport: URLSessionTransport())
        await #expect(throws: GatewayError.keyRefused) { _ = try await stranger.sessions() }
    }

    @Test func aKeyStaysInTheKeychain() throws {
        try KeyStore.save("first", for: "test")
        try KeyStore.save("second", for: "test")
        #expect(KeyStore.key(for: "test") == "second")
        KeyStore.remove(for: "test")
        #expect(KeyStore.key(for: "test") == nil)
    }

    /// Draws every screen once, so that a person can look at them after a run.
    @Test(.timeLimit(.minutes(5))) func screens() async throws {
        store.startNew()
        try await picture("empty")
        let reply = """
            Here is a **simple plan** for your bread, with a [recipe](https://example.com).

            ## Steps
            1. Mix `500 g` flour with water
            2. Let it rest for *one hour*
               - Cover it
            3. Bake

            > Keep the oven closed for the first 20 minutes.

            | Time | Heat |
            |------|------|
            | 20 m | 240° |

            ```swift
            let minutes = 45
            ```
            """
        try await play([["text": reply]])
        store.current.send("How do I bake bread?")
        try await until { !store.current.isWorking }
        try await picture("reply")
        try await store.refresh()
        try await picture("conversations", of: ConversationsScreen())
        try await picture("models", of: NavigationStack { ModelsScreen() })
        let provider = try #require(ModelProvider.known.first)
        try await picture("provider", of: NavigationStack { ProviderPage(provider: provider) })
        try await picture("settings", of: SettingsScreen())
    }

    // MARK: - The app and the scripted model

    private func change(by tool: String) async throws -> ChangeRequest {
        try await until { approvals.pending.first?.change.tool == tool }
        return try #require(approvals.pending.first).change
    }

    private func until(_ condition: () -> Bool) async throws {
        while !condition() { try await Task.sleep(for: .milliseconds(50)) }
    }

    /// Picks the scripted model, which plays these steps next.
    private func play(_ steps: [[String: Any]]) async throws {
        let script = String(decoding: try JSONSerialization.data(withJSONObject: steps), as: UTF8.self)
        let tests = Bundle(for: BundleMarker.self).bundleURL.path(percentEncoded: false)
        _ = try await AgentRuntime.shared.client()
        let address = try await PythonThread.run {
            _ = try PythonRuntime.call("addsitedir", in: "site", argument: tests)
            return try PythonRuntime.call("play", in: "scripted_model", argument: script)
        }
        let model = ModelChoice(provider: ModelProvider.custom.id, model: "scripted", address: address)
        try await ModelStore.shared.use(model, key: "test-model-key")
    }

    private func lastRequest() async throws -> ModelRequest {
        let answer = try await PythonThread.run { try PythonRuntime.call("last_request", in: "scripted_model", argument: "") }
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        return try decoder.decode(ModelRequest.self, from: Data(answer.utf8))
    }

    // MARK: - Pictures

    /// Shows `screen` over the app and keeps a picture of it.
    private func picture(_ name: String, of screen: some View) async throws {
        let page = UIHostingController(rootView: screen
            .environment(AgentRuntime.shared).environment(approvals).environment(store).environment(ModelStore.shared))
        page.modalPresentationStyle = .fullScreen
        let app = try #require(window.rootViewController)
        app.present(page, animated: false)
        try await picture(name)
        app.dismiss(animated: false)
    }

    /// Keeps a picture of the app in the folder that `SCREENS` names, when it names one.
    private func picture(_ name: String) async throws {
        try await Task.sleep(for: .seconds(1))
        let window = window
        let image = UIGraphicsImageRenderer(bounds: window.bounds).image { _ in
            window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
        }
        guard let folder = ProcessInfo.processInfo.environment["SCREENS"], !folder.isEmpty else { return }
        try image.pngData()?.write(to: URL(filePath: folder).appending(path: "\(name).png"))
    }

    private var window: UIWindow {
        UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }[0]
    }
}

/// A provider's screen as the models screen opens it.
private struct ProviderPage: View {
    let provider: ModelProvider
    @Environment(\.dismiss) private var dismiss

    var body: some View { ProviderScreen(provider: provider, current: nil, done: dismiss) }
}

private struct ModelRequest: Decodable {
    var key: String
    var system: String
    var toolResults: [String]
}

private final class BundleMarker {}
