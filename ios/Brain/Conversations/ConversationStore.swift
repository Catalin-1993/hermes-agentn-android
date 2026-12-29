import Foundation
import HermesKit
import Observation

/// The conversations the agent keeps, and the one on the screen.
@MainActor @Observable
final class ConversationStore {
    static let shared = ConversationStore()

    private(set) var sessions: [ChatSession] = []
    private(set) var current: Conversation
    /// The ones shown since the app opened. They stay, because their turns go on while another is shown.
    private var opened: [Conversation]

    private let agent: AgentRuntime

    init(agent: AgentRuntime = .shared) {
        self.agent = agent
        let first = Conversation(agent: agent)
        current = first
        opened = [first]
    }

    func refresh() async throws {
        sessions = try await agent.client().sessions().filter { $0.messageCount > 0 }
            .sorted { ($0.pinned ? 1 : 0, $0.lastActive ?? 0) > ($1.pinned ? 1 : 0, $1.lastActive ?? 0) }
    }

    func isWorking(_ session: ChatSession) -> Bool {
        opened.contains { $0.sessionID == session.id && $0.isWorking }
    }

    func startNew() {
        if !current.turns.isEmpty || current.sessionID != nil { show(Conversation(agent: agent)) }
    }

    func open(_ session: ChatSession) {
        show(opened.first { $0.sessionID == session.id } ?? Conversation(sessionID: session.id, agent: agent))
        Task { [current] in await current.load() }
    }

    func rename(_ session: ChatSession, to title: String) async throws {
        try await agent.client().rename(session.id, to: title)
        try await refresh()
    }

    func setPinned(_ pinned: Bool, _ session: ChatSession) async throws {
        try await agent.client().setPinned(pinned, for: session.id)
        try await refresh()
    }

    func delete(_ session: ChatSession) async throws {
        try await agent.client().delete(session.id)
        if let index = opened.firstIndex(where: { $0.sessionID == session.id }) {
            let deleted = opened.remove(at: index)
            deleted.stop()
            if deleted === current { show(Conversation(agent: agent)) }
        }
        try await refresh()
    }

    /// Call when the app comes back to the screen.
    func resume() async {
        agent.resume()
        for conversation in opened { await conversation.recover() }
    }

    private func show(_ conversation: Conversation) {
        current = conversation
        if !opened.contains(where: { $0 === conversation }) { opened.append(conversation) }
    }
}
