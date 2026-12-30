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
        #expect(turn.steps.map(\.failed) == [false, false, false])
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

    @Test(.timeLimit(.minutes(5))) func theAgentWritesToTheLibraryAndThePhone() async throws {
        let name = "Bread \(UUID().uuidString.prefix(8))"
        try await play([
            ["tool": "write_file", "args": ["path": "Recipes/\(name).md", "content": "# Bread\n\nRest it **12 hours**.\n"]],
            ["tool": "brain_calendar", "args": [
                "action": "create", "title": name, "date": "2031-03-03", "start_time": "18:00", "reminders": [10, 60],
            ]],
            ["tool": "brain_reminders", "args": ["action": "create", "title": name, "date": "2031-03-04", "time": "08:00"]],
            ["tool": "brain_calendar", "args": ["action": "list", "date": "2031-03-03"]],
            ["text": "All set."],
        ])
        store.startNew()
        store.current.send("Plan my bread")
        approvals.accept(try await change(by: "write_file").id)
        let event = try await change(by: "brain_calendar")
        try await picture("approval-calendar")
        approvals.accept(event.id, edits: ["start_time": "19:00"])
        approvals.accept(try await change(by: "brain_reminders").id)
        try await until { !store.current.isWorking }

        let folder = LibraryFolder.root.appending(path: "Recipes")
        let page = try #require(try LibraryFolder.items(in: folder).first { $0.name == "\(name).md" })
        #expect(try LibraryFolder.text(of: page) == "# Bread\n\nRest it **12 hours**.\n")
        try await picture("library", of: LibraryScreen())
        try await picture("page", of: NavigationStack { PageScreen(item: page) })

        let listed = try #require(try await lastRequest().toolResults.last)
        #expect(listed.contains(name) && listed.contains("19:00") && listed.contains("20:00"))
        let reminders = try await reminders(#"{"action": "list"}"#).reminders ?? []
        let reminder = try #require(reminders.first { $0.title == name })
        #expect([reminder.date, reminder.time] == ["2031-03-04", "08:00"])
        _ = try await self.reminders(#"{"action": "update", "id": "\#(reminder.id)", "done": true}"#)
        #expect(try await self.reminders(#"{"action": "list", "done": true}"#).reminders?.contains { $0.title == name } == true)
        _ = try await self.reminders(#"{"action": "delete", "id": "\#(reminder.id)"}"#)
        await #expect(throws: PhoneProblem.self) {
            _ = try await self.reminders(#"{"action": "describe", "id": "\#(reminder.id)"}"#)
        }
    }

    @Test func oneDayOfARepeatingEventChangesAlone() async throws {
        let week = #""from": "2031-05-05", "to": "2031-05-09""#
        let created = try await calendar(
            #"{"action": "create", "title": "Shift", "date": "2031-05-05", "start_time": "09:00", "end_time": "11:30", "#
                + #""repeat": "weekdays", "repeat_until": "2031-05-09"}"#)
        let id = try #require(created.event).id
        func starts() async throws -> [String] {
            try await calendar("{\"action\": \"list\", \(week)}").events?.filter { $0.title == "Shift" }
                .map { "\($0.date.suffix(2)) \($0.startTime ?? "")-\($0.endTime ?? "")" } ?? []
        }
        #expect(try await starts() == (5...9).map { "0\($0) 09:00-11:30" })

        await #expect(throws: PhoneProblem.self) { _ = try await calendar(#"{"action": "delete", "id": "\#(id)"}"#) }
        _ = try await calendar(
            #"{"action": "update", "id": "\#(id)", "on_date": "2031-05-06", "scope": "this", "start_time": "10:00"}"#)
        #expect(try await starts() == ["05 09:00-11:30", "06 10:00-12:30"] + (7...9).map { "0\($0) 09:00-11:30" })

        _ = try await calendar(#"{"action": "delete", "id": "\#(id)", "on_date": "2031-05-08", "scope": "following"}"#)
        #expect(try await starts() == ["05 09:00-11:30", "06 10:00-12:30", "07 09:00-11:30"])
        _ = try await calendar(#"{"action": "delete", "id": "\#(id)", "scope": "all"}"#)
        #expect(try await starts() == [])
    }

    // TEMPORARY: a real search, to see it once.
    @Test(.timeLimit(.minutes(3))) func webOnce() async throws {
        try await play([["tool": "web_search", "args": ["query": "Lindau Bodensee"]],
                        ["tool": "web_extract", "args": ["urls": ["https://example.com"]]], ["text": "ok"]])
        store.startNew()
        store.current.send("search")
        try await until { !store.current.isWorking }
        for result in try await lastRequest().toolResults { print("WEB", result.prefix(900)) }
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

    private func calendar(_ request: String) async throws -> PhoneCalendar.Answer {
        try await PhoneCalendar.shared.answer(Self.decoder.decode(PhoneCalendar.Request.self, from: Data(request.utf8)))
    }

    private func reminders(_ request: String) async throws -> PhoneReminders.Answer {
        try await PhoneReminders.shared.answer(Self.decoder.decode(PhoneReminders.Request.self, from: Data(request.utf8)))
    }

    /// Reads names as Python writes them.
    private static var decoder: JSONDecoder {
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        return decoder
    }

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
        return try Self.decoder.decode(ModelRequest.self, from: Data(answer.utf8))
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
