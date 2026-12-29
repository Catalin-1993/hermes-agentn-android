import Foundation
import HermesKit
import Testing
@testable import Brain

/// Talks to the real agent inside the running app, as the chat screen does. Only the model is scripted.
@MainActor @Suite(.serialized) struct AgentInAppTests {
    @Test(.timeLimit(.minutes(5))) func aTurnUsesToolsAndTheNextChatRemembers() async throws {
        let client = GatewayClient(endpoint: try await runningAgent(), transport: URLSessionTransport())
        // Another name each time: a skill can be created only once, and the test folder outlives a run.
        let skill = "phone-note-\(UUID().uuidString.prefix(8).lowercased())"
        let content = "---\nname: \(skill)\ndescription: Written on the phone\n---\n# Steps\nSay hello.\n"
        let step: [String: Any] = ["id": "1", "content": "Say hello", "status": "pending"]
        try await play([
            ["tool": "memory", "args": ["action": "add", "target": "user", "content": "Lives in Lisbon"]],
            ["tool": "todo_list", "args": ["todos": [step]]],
            ["tool": "skill_manage", "args": ["action": "create", "name": skill, "content": content]],
            ["text": "Everything is saved."],
        ])
        let first = try await client.createSession(title: "")
        let events = try await self.events(of: client.chat(in: first, message: "I live in Lisbon"))

        #expect(events.contains(.toolFinished(name: "memory", failed: false)))
        #expect(events.contains(.toolFinished(name: "todo_list", failed: false)))
        #expect(events.contains(.toolFinished(name: "skill_manage", failed: false)))
        #expect(events.contains(.replyCompleted("Everything is saved.")))
        #expect(events.suffix(2) == [.runEnded(.completed), .done])
        #expect(try await client.messages(in: first).map(\.text) == ["I live in Lisbon", "Everything is saved."])

        try await play([["tool": "session_search", "args": ["query": "Lisbon"]], ["text": "In Lisbon."]])
        let second = try await client.createSession(title: "")
        let answers = try await self.events(of: client.chat(in: second, message: "Where do I live?"))
        #expect(answers.contains(.replyCompleted("In Lisbon.")))

        let request = try await lastRequest()
        #expect(request.key == "test-model-key")
        #expect(request.system.contains("Lives in Lisbon"))
        #expect(request.system.contains(skill))
        #expect(request.toolResults.first?.contains("I live in Lisbon") == true)
    }

    @Test(.timeLimit(.minutes(5))) func onlyThisAppCanTalkToTheAgent() async throws {
        let endpoint = try await runningAgent()
        let stranger = GatewayClient(
            endpoint: AgentEndpoint(address: endpoint.address, key: "guess"), transport: URLSessionTransport())
        await #expect(throws: GatewayError.keyRefused) { _ = try await stranger.sessions() }
    }

    // MARK: - The app and the scripted model

    private func runningAgent() async throws -> AgentEndpoint {
        while true {
            switch AgentRuntime.shared.state {
            case .running(let endpoint): return endpoint
            case .failed(let reason): throw AgentDidNotStart(reason: reason)
            case .starting: try await Task.sleep(for: .milliseconds(200))
            }
        }
    }

    /// Makes the agent use the scripted model, which plays these steps next.
    private func play(_ steps: [[String: Any]]) async throws {
        let script = String(decoding: try JSONSerialization.data(withJSONObject: steps), as: UTF8.self)
        let tests = Bundle(for: BundleMarker.self).bundleURL.path(percentEncoded: false)
        try await PythonThread.run {
            _ = try PythonRuntime.call("addsitedir", in: "site", argument: tests)
            let address = try PythonRuntime.call("play", in: "scripted_model", argument: script)
            let model = ["provider": "custom", "model": "scripted", "base_url": address, "api_key": "test-model-key"]
            _ = try PythonRuntime.call("use_model", in: "brain_ios.agent_server",
                                       argument: String(decoding: try JSONEncoder().encode(model), as: UTF8.self))
        }
    }

    private func lastRequest() async throws -> ModelRequest {
        let answer = try await PythonThread.run { try PythonRuntime.call("last_request", in: "scripted_model", argument: "") }
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        return try decoder.decode(ModelRequest.self, from: Data(answer.utf8))
    }

    private func events(of chat: AsyncThrowingStream<ChatEvent, any Error>) async throws -> [ChatEvent] {
        var events: [ChatEvent] = []
        for try await event in chat { events.append(event) }
        return events
    }
}

private struct ModelRequest: Decodable {
    var key: String
    var system: String
    var toolResults: [String]
}

private struct AgentDidNotStart: Error {
    var reason: String
}

private final class BundleMarker {}
