import Foundation
import HermesKit
import Observation

/// One conversation as the chat screen shows it. A turn goes on while another conversation is open.
@MainActor @Observable
final class Conversation: Identifiable {
    /// nil until the first message creates it.
    private(set) var sessionID: String?
    private(set) var turns: [ChatTurn] = []
    private(set) var isLoading = false
    /// Why the stored messages could not be read.
    private(set) var problem: String?
    var draft = ""

    var isWorking: Bool { turns.last?.state == .working }

    private let agent: AgentRuntime
    private let approvals: ApprovalCenter
    @ObservationIgnored private var answering: Task<Void, Never>?
    @ObservationIgnored private var runID: String?

    init(sessionID: String? = nil, agent: AgentRuntime = .shared, approvals: ApprovalCenter = .shared) {
        self.sessionID = sessionID
        self.agent = agent
        self.approvals = approvals
    }

    func load() async {
        guard let sessionID, turns.isEmpty else { return }
        isLoading = true
        defer { isLoading = false }
        do {
            problem = nil
            turns = try await agent.client().turns(in: sessionID)
        } catch {
            problem = error.localizedDescription
        }
    }

    func send(_ text: String) {
        let question = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !question.isEmpty, !isWorking, !isLoading else { return }
        let turn = ChatTurn(question: question, askedAt: .now)
        turns.append(turn)
        runID = nil
        answering = Task {
            let time = BackgroundTime()
            await answer(turn)
            time.end()
        }
    }

    /// Asks the last question again after it got no answer.
    func retry() {
        guard !isWorking, let turn = turns.popLast() else { return }
        send(turn.question)
    }

    func stop() {
        guard isWorking, let turn = turns.last else { return }
        update(turn.id) { $0.end(.stopped, at: .now) }
        let (answering, runID, sessionID) = (answering, runID, sessionID)
        Task {
            let client = try? await agent.client()
            // A stopped run ends its stream by itself. Without a run there is only the request to drop.
            if let runID, let client, (try? await client.stop(runID: runID)) != nil {} else { answering?.cancel() }
            // After the stop, so the agent does not go on when its question is answered with no.
            if let sessionID { approvals.rejectAll(in: sessionID) }
        }
    }

    /// Call when the app comes back: a turn that lost its connection may have ended well.
    func recover() async {
        if let turn = turns.last, turn.state == .interrupted { await completeFromStore(turn.id) }
    }

    private func answer(_ turn: ChatTurn) async {
        do {
            let client = try await agent.client()
            let session = try await openSession(with: client)
            for try await event in client.chat(in: session, message: turn.question) {
                if case .runStarted(let id) = event { runID = id }
                update(turn.id) { $0.apply(event, at: .now) }
            }
            update(turn.id) { $0.end(.interrupted, at: .now) }
        } catch {
            let ending: ChatTurn.State = error is URLError ? .interrupted : .failed(reason: error.localizedDescription)
            update(turn.id) { $0.end(ending, at: .now) }
        }
        await completeFromStore(turn.id)
    }

    private func openSession(with client: GatewayClient) async throws -> String {
        if let sessionID { return sessionID }
        let created = try await client.createSession()
        sessionID = created
        return created
    }

    private func completeFromStore(_ id: ChatTurn.ID) async {
        guard let sessionID, let stored = try? await agent.client().turns(in: sessionID).last else { return }
        update(id) { $0.complete(from: stored) }
    }

    private func update(_ id: ChatTurn.ID, _ change: (inout ChatTurn) -> Void) {
        if let index = turns.lastIndex(where: { $0.id == id }) { change(&turns[index]) }
    }
}
