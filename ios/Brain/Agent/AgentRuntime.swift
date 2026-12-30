import Foundation
import HermesKit
import Observation

/// The Hermes agent inside this app: it starts here and answers over HermesKit's `GatewayClient`.
@MainActor @Observable
final class AgentRuntime {
    enum State: Equatable {
        case starting
        case running(AgentEndpoint)
        case failed(reason: String)
    }

    static let shared = AgentRuntime()

    private(set) var state = State.starting
    @ObservationIgnored private var connection: Task<AgentEndpoint, any Error>?

    /// Starts the agent, or tries again after a failure.
    func start(using model: ModelSetup?) {
        state = .starting
        connect(using: model)
    }

    /// Call when the app comes back. iOS may have closed the agent's port meanwhile, and then it gets a new one.
    func resume() {
        if case .running = state { connect(using: nil) }
    }

    /// Talks to the agent, once it has started.
    func client() async throws -> GatewayClient {
        guard let connection else { preconditionFailure("The app starts the agent before it shows anything.") }
        return GatewayClient(endpoint: try await connection.value, transport: URLSessionTransport())
    }

    /// Answers the next messages with this model.
    func use(_ model: ModelSetup) async throws {
        _ = try await connection?.value
        try await PythonThread.run { try Self.use(model) }
    }

    private func connect(using model: ModelSetup?) {
        let connection = Task { try await PythonThread.run { try Self.startAgent(using: model) } }
        self.connection = connection
        Task {
            do {
                state = .running(try await connection.value)
            } catch {
                state = .failed(reason: error.localizedDescription)
            }
        }
    }

    // MARK: - On Python's thread

    private nonisolated static func startAgent(using model: ModelSetup?) throws -> AgentEndpoint {
        let bundle = Bundle.main.bundlePath
        try PythonRuntime.start(
            withHome: "\(bundle)/python", searchPaths: ["\(bundle)/core", "\(bundle)/packages"], answer: AppDoor.answer)
        let answer = try call("start", with: [
            "home": home.path(percentEncoded: false), "library": LibraryFolder.root.path(percentEncoded: false)
        ])
        if let model { try use(model) }
        return try JSONDecoder().decode(AgentEndpoint.self, from: Data(answer.utf8))
    }

    private nonisolated static func use(_ model: ModelSetup) throws {
        _ = try call("use_model", with: model)
    }

    private nonisolated static func call(_ function: String, with options: some Encodable) throws -> String {
        try PythonRuntime.call(
            function, in: "brain_ios.agent_server",
            argument: String(decoding: try JSONEncoder().encode(options), as: UTF8.self))
    }

    /// Where the agent keeps its memory, skills and conversations. The test scheme names a folder of its own,
    /// so that tests never touch them.
    private nonisolated static var home: URL {
        URL.applicationSupportDirectory.appending(
            path: ProcessInfo.processInfo.environment["AGENT_FOLDER"] ?? "Agent", directoryHint: .isDirectory)
    }
}

/// A model and the person's key for it, as `agent_server.use_model` takes them.
struct ModelSetup: Encodable {
    var choice: ModelChoice
    var key: String

    private enum CodingKeys: String, CodingKey {
        case provider, model, address = "base_url", key = "api_key"
    }

    func encode(to encoder: any Encoder) throws {
        var values = encoder.container(keyedBy: CodingKeys.self)
        try values.encode(choice.provider, forKey: .provider)
        try values.encode(choice.model, forKey: .model)
        try values.encode(choice.address, forKey: .address)
        try values.encode(key, forKey: .key)
    }
}
