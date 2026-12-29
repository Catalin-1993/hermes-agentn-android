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

    /// Starts the agent, or tries again after a failure.
    func start() async {
        state = .starting
        do {
            state = .running(try await PythonThread.run(Self.startAgent))
        } catch {
            state = .failed(reason: error.localizedDescription)
        }
    }

    private nonisolated static func startAgent() throws -> AgentEndpoint {
        let bundle = Bundle.main.bundlePath
        try PythonRuntime.start(withHome: "\(bundle)/python", searchPaths: ["\(bundle)/core", "\(bundle)/packages"])
        let options = try JSONEncoder().encode(["home": home.path(percentEncoded: false)])
        let answer = try PythonRuntime.call(
            "start", in: "brain_ios.agent_server", argument: String(decoding: options, as: UTF8.self))
        return try JSONDecoder().decode(AgentEndpoint.self, from: Data(answer.utf8))
    }

    /// Where the agent keeps its memory, skills and conversations. The test scheme names a folder of its own,
    /// so that tests never touch them.
    private nonisolated static var home: URL {
        URL.applicationSupportDirectory.appending(
            path: ProcessInfo.processInfo.environment["AGENT_FOLDER"] ?? "Agent", directoryHint: .isDirectory)
    }
}
