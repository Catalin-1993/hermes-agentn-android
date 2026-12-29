import Foundation

extension ChatEvent {
    /// Reads one frame of the agent's stream. Frames a person has no use for, and unknown ones, give nil.
    public init?(frame: EventStreamFrame) {
        guard let body = try? JSONDecoder().decode(FrameBody.self, from: Data(frame.data.utf8)) else { return nil }
        switch frame.name {
        case "run.started":
            self = .runStarted(runID: body.runID ?? "")
        case "assistant.delta":
            guard let delta = body.delta, !delta.isEmpty else { return nil }
            self = .replyDelta(delta)
        case "assistant.commentary":
            guard let text = body.text, !text.isBlank else { return nil }
            self = .commentary(text)
        case "tool.started":
            self = .toolStarted(name: body.toolName ?? "", preview: body.preview ?? "")
        case "tool.completed", "tool.failed":
            self = .toolFinished(name: body.toolName ?? "", failed: frame.name == "tool.failed")
        case "approval.request":
            let choices = (body.choices ?? []).filter { !$0.isBlank }
            self = .approvalRequested(ApprovalRequest(
                runID: body.runID ?? "", command: body.command ?? "", summary: body.description ?? "",
                choices: choices.isEmpty ? ["once", "deny"] : choices))
        case "assistant.completed":
            self = .replyCompleted(body.content ?? "")
        case "run.completed", "run.failed", "run.cancelled":
            guard let outcome = Outcome(rawValue: String(frame.name.dropFirst("run.".count))) else { return nil }
            self = .runEnded(outcome)
        case "error":
            self = .failed(message: body.message ?? "")
        case "done":
            self = .done
        default:
            return nil
        }
    }
}

/// Every field any frame carries. A field of an unexpected type reads as missing instead of losing the frame:
/// `message`, for one, is text in an `error` frame and an object in `message.started`.
private struct FrameBody: Decodable {
    var runID, delta, text, toolName, preview, command, description, content, message: String?
    var choices: [String]?

    private enum CodingKeys: String, CodingKey {
        case runID = "run_id", toolName = "tool_name"
        case delta, text, preview, command, description, content, message, choices
    }

    init(from decoder: any Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        func string(_ key: CodingKeys) -> String? { try? values.decode(String.self, forKey: key) }
        runID = string(.runID)
        delta = string(.delta)
        text = string(.text)
        toolName = string(.toolName)
        preview = string(.preview)
        command = string(.command)
        description = string(.description)
        content = string(.content)
        message = string(.message)
        choices = try? values.decode([String].self, forKey: .choices)
    }
}

extension String {
    var isBlank: Bool { allSatisfy(\.isWhitespace) }
}
