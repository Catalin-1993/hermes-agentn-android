import Foundation

/// One thing the agent did on the way to its reply: a thought or a tool it used.
public struct WorkStep: Equatable, Identifiable, Sendable {
    public enum Kind: Sendable, CaseIterable {
        case thinking, terminal, webSearch, browse, readFile, writeFile, memory, skill, delegate, schedule, plan
        case library, calendar, tool
    }

    /// Its place in the turn.
    public var id: Int
    /// The tool's name, empty for a thought.
    public var tool: String
    /// One line on what it was about.
    public var detail: String
    /// What the tool was given, for a person to read.
    public var input: String
    /// What the tool answered, or the thought itself.
    public var result: String
    /// The agent's to-do list as this step left it.
    public var plan: [PlanItem]
    public var startedAt: Date
    public var endedAt: Date?
    public var failed: Bool

    public var kind: Kind { Kind(tool: tool) }
    public var isRunning: Bool { endedAt == nil }
    public var duration: TimeInterval? { endedAt.map { max(0, $0.timeIntervalSince(startedAt)) } }

    static func thought(_ text: String, id: Int, at date: Date) -> WorkStep {
        WorkStep(id: id, tool: "", detail: firstLine(of: text), input: "", result: text.trimmed, plan: [],
                 startedAt: date, endedAt: date, failed: false)
    }

    static func call(_ tool: String, input: JSONValue?, preview: String = "", id: Int, at date: Date) -> WorkStep {
        let telling = JSONValue.telling.lazy.compactMap { input?[$0]?.string }.first { !$0.isBlank }
        return WorkStep(id: id, tool: tool, detail: firstLine(of: telling ?? preview), input: input?.text ?? "",
                        result: "", plan: PlanItem.list(in: input), startedAt: date, endedAt: nil, failed: false)
    }

    /// `answer` is missing while the turn is live: the stream only says whether the tool worked.
    mutating func finish(at date: Date, failed: Bool = false, answer: String = "") {
        endedAt = date
        let read = JSONValue(text: answer)
        result = Self.output(of: read) ?? answer.trimmed
        self.failed = failed || Self.saysItFailed(read)
        let list = PlanItem.list(in: read)
        if !list.isEmpty { plan = list }
    }

    /// A command's answer is mostly what it printed, so that comes alone.
    private static func output(of answer: JSONValue?) -> String? {
        guard case .object = answer else { return nil }
        let printed = answer?["output"]?.string ?? ""
        guard !printed.isBlank else { return answer?.text }
        return [printed.trimmed, answer?["error"]?.string?.trimmed ?? ""].filter { !$0.isEmpty }.joined(separator: "\n\n")
    }

    private static func saysItFailed(_ answer: JSONValue?) -> Bool {
        if answer?["success"] == .bool(false) || answer?["ok"] == .bool(false) { return true }
        if case .number(let code) = answer?["exit_code"], code != 0 { return true }
        return answer?["error"].map { ![.null, .bool(false), .string("")].contains($0) } ?? false
    }

    private static func firstLine(of text: String) -> String {
        String((text.trimmed.split(whereSeparator: \.isNewline).first ?? "").prefix(140))
    }
}

extension WorkStep.Kind {
    /// The first start of a name that matches decides.
    private static let starts: [(String, Self)] = [
        ("todo", .plan), ("terminal", .terminal), ("shell", .terminal), ("process", .terminal),
        ("write_file", .writeFile), ("patch", .writeFile), ("read_file", .readFile), ("search_files", .readFile),
        ("web_search", .webSearch), ("web_", .browse), ("browser", .browse), ("brain_library", .library),
        ("brain_calendar", .calendar), ("brain_reminders", .calendar), ("memory", .memory),
        ("session_search", .memory), ("skill", .skill), ("delegate", .delegate), ("cron", .schedule),
    ]

    init(tool: String) {
        self = tool.isEmpty ? .thinking : Self.starts.first { tool.hasPrefix($0.0) }?.1 ?? .tool
    }
}

/// One line of the agent's to-do list.
public struct PlanItem: Equatable, Sendable {
    public enum Status: String, Sendable {
        case pending, inProgress = "in_progress", completed, cancelled
    }

    public var text: String
    public var status: Status

    static func list(in value: JSONValue?) -> [PlanItem] {
        (value?["todos"]?.array ?? []).compactMap { item in
            guard let text = item["content"]?.string, !text.isBlank else { return nil }
            return PlanItem(text: text, status: item["status"]?.string.flatMap(Status.init) ?? .pending)
        }
    }
}
