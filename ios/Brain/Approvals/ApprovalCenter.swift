import Foundation
import HermesKit
import Observation

/// Holds every change the agent wants to make until the person answers.
@MainActor @Observable
final class ApprovalCenter {
    struct Pending: Identifiable {
        let change: ChangeRequest
        let expiresAt: Date
        fileprivate let answer: CheckedContinuation<ChangeAnswer, Never>

        var id: UUID { change.id }
    }

    static let shared = ApprovalCenter()
    /// No answer for this long counts as a no.
    static let patience: TimeInterval = 10 * 60

    private(set) var pending: [Pending] = []

    func ask(_ change: ChangeRequest) async -> ChangeAnswer {
        let expiry = Task {
            try await Task.sleep(for: .seconds(Self.patience))
            finish(change.id, .reject(reason: "no answer within 10 minutes"))
        }
        defer { expiry.cancel() }
        return await withCheckedContinuation { answer in
            pending.append(Pending(change: change, expiresAt: .now + Self.patience, answer: answer))
        }
    }

    /// `edits` holds only the fields the person changed.
    func accept(_ id: UUID, edits: [String: String] = [:]) { finish(id, .accept(edits: edits)) }

    func reject(_ id: UUID) { finish(id, .reject()) }

    func rejectAll(in conversation: String) {
        for waiting in pending where waiting.change.conversation == conversation { reject(waiting.id) }
    }

    private func finish(_ id: UUID, _ answer: ChangeAnswer) {
        guard let index = pending.firstIndex(where: { $0.id == id }) else { return }
        pending.remove(at: index).answer.resume(returning: answer)
    }
}
