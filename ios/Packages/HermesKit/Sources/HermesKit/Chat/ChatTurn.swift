import Foundation

/// One message of a person and all the agent did to answer it.
public struct ChatTurn: Equatable, Identifiable, Sendable {
    public enum State: Equatable, Sendable {
        case working
        case finished
        /// The person stopped it.
        case stopped
        /// It never ended: the app was closed or suspended meanwhile.
        case interrupted
        case failed(reason: String)
    }

    public var id: String
    public var question: String
    public var askedAt: Date
    public var steps: [WorkStep]
    public var reply: String
    public var endedAt: Date?
    public var state: State

    public init(id: String = UUID().uuidString, question: String, askedAt: Date) {
        self.id = id
        self.question = question
        self.askedAt = askedAt
        steps = []
        reply = ""
        state = .working
    }

    /// Follows the agent while it answers.
    public mutating func apply(_ event: ChatEvent, at now: Date) {
        switch event {
        case .replyDelta(let text):
            reply += text
        case .replyCompleted(let text):
            if !text.isBlank { reply = text }
        case .commentary(let text):
            think(text, at: now)
        case .toolStarted(let name, let preview, let input):
            // What it said before using a tool was a remark on the way, not the reply.
            think(reply, at: now)
            reply = ""
            steps.append(.call(name, input: input, preview: preview, id: steps.count, at: now))
        case .toolFinished(let name, let failed):
            if let index = steps.firstIndex(where: { $0.isRunning && $0.tool == name }) {
                steps[index].finish(at: now, failed: failed)
            }
        case .runEnded(.completed):
            end(reply.isBlank ? .failed(reason: "") : .finished, at: now)
        case .runEnded(.failed):
            let reason = reply.trimmed
            reply = ""
            end(.failed(reason: reason), at: now)
        case .runEnded(.cancelled):
            end(.stopped, at: now)
        case .failed(let message):
            end(.failed(reason: message), at: now)
        case .runStarted, .approvalRequested, .done:
            break
        }
    }

    /// Ends the turn once. What comes after the first ending changes nothing.
    public mutating func end(_ state: State, at now: Date) {
        guard self.state == .working else { return }
        self.state = state
        endedAt = now
        for index in steps.indices where steps[index].isRunning { steps[index].finish(at: now, failed: true) }
        reply = reply.trimmed
    }

    /// Takes over what only the stored conversation knows: the tools' answers and the model's reasoning.
    public mutating func complete(from stored: ChatTurn) {
        guard stored.question == question else { return }
        if stored.steps.count >= steps.count { steps = stored.steps }
        switch state {
        case .failed, .interrupted:
            guard stored.state == .finished else { return }
            state = .finished
            reply = stored.reply
        case .working, .finished, .stopped:
            break
        }
    }

    private mutating func think(_ text: String, at now: Date) {
        if !text.isBlank { steps.append(.thought(text, id: steps.count, at: now)) }
    }
}

// MARK: - From the stored conversation

/// One row of a stored conversation.
struct StoredMessage: Decodable {
    struct Call: Decodable {
        struct Function: Decodable {
            var name: String
            var arguments: String?
        }

        var id: String?
        var function: Function
    }

    private struct Part: Decodable {
        var text: String?
    }

    var id: Int
    var role: String
    var text: String
    var reasoning: String
    var calls: [Call]
    var answeredCall: String?
    var date: Date
    /// Rows the agent wrote for itself carry the kind of note they are.
    var isNote: Bool

    private enum CodingKeys: String, CodingKey {
        case id, role, content, reasoning, reasoningContent = "reasoning_content", calls = "tool_calls"
        case answeredCall = "tool_call_id", timestamp, displayKind = "display_kind"
    }

    init(from decoder: any Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(Int.self, forKey: .id) ?? 0
        role = try values.decode(String.self, forKey: .role)
        if let parts = try? values.decode([Part].self, forKey: .content) {
            text = parts.compactMap(\.text).joined()
        } else {
            text = try values.decodeIfPresent(String.self, forKey: .content) ?? ""
        }
        reasoning = (try? values.decode(String.self, forKey: .reasoningContent))
            ?? (try? values.decode(String.self, forKey: .reasoning)) ?? ""
        calls = (try? values.decode([Call].self, forKey: .calls)) ?? []
        answeredCall = try values.decodeIfPresent(String.self, forKey: .answeredCall)
        date = Date(timeIntervalSince1970: try values.decodeIfPresent(Double.self, forKey: .timestamp) ?? 0)
        isNote = (try? values.decode(String.self, forKey: .displayKind)) != nil
    }
}

extension ChatTurn {
    /// How the agent stores a turn that was stopped before it said anything.
    private static let stoppedReply = "Operation interrupted"

    static func turns(from messages: [StoredMessage]) -> [ChatTurn] {
        var turns: [ChatTurn] = []
        var openCalls: [String: Int] = [:]
        for message in messages where !message.isNote {
            if message.role == "user" {
                // Asked again after it got no answer: one question to the person.
                if let last = turns.last, last.question == message.text, last.reply.isEmpty, last.steps.isEmpty {
                    turns.removeLast()
                }
                turns.append(ChatTurn(id: "stored-\(message.id)", question: message.text, askedAt: message.date))
                openCalls = [:]
                continue
            }
            guard var turn = turns.popLast() else { continue }
            defer { turns.append(turn) }
            if message.role == "tool" {
                if let index = message.answeredCall.flatMap({ openCalls.removeValue(forKey: $0) }) {
                    turn.steps[index].finish(at: message.date, answer: message.text)
                }
            } else if message.role == "assistant" {
                turn.think(message.reasoning, at: message.date)
                if message.calls.isEmpty {
                    turn.reply = message.text
                    turn.endedAt = message.date
                    continue
                }
                turn.think(message.text, at: message.date)
                for call in message.calls {
                    if let id = call.id { openCalls[id] = turn.steps.count }
                    turn.steps.append(.call(call.function.name, input: call.function.arguments.flatMap(JSONValue.init(text:)),
                                            id: turn.steps.count, at: message.date))
                }
            }
        }
        for index in turns.indices {
            let turn = turns[index]
            let wasStopped = turn.reply.hasPrefix(stoppedReply)
            if wasStopped { turns[index].reply = "" }
            turns[index].end(wasStopped ? .stopped : turn.reply.isBlank ? .interrupted : .finished,
                             at: turn.endedAt ?? turn.askedAt)
        }
        return turns
    }
}
