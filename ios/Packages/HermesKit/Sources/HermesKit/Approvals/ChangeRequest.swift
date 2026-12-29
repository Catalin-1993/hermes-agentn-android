import Foundation

/// Something the agent wants to save, change or delete. It waits until the person answers.
public struct ChangeRequest: Decodable, Equatable, Identifiable, Sendable {
    public struct Field: Equatable, Identifiable, Sendable {
        public var name: String
        public var value: String

        public var id: String { name }
    }

    public let id = UUID()
    /// The conversation it was asked in.
    public var conversation: String
    public var tool: String
    /// What happens to the target: "create", "update", "delete" and others the tools name.
    public var kind: String
    /// The agent's own English words for it.
    public var title: String
    public var target: String
    public var note: String
    /// What will be saved, in the agent's order.
    public var fields: [Field]
    /// The fields the person may change before accepting.
    public var editable: Set<String>
    /// Fields shown shortened. Their full text is what runs.
    public var truncated: Set<String>

    private enum CodingKeys: String, CodingKey {
        case conversation, change
    }

    private enum ChangeKeys: String, CodingKey {
        case tool, kind, title, target, note, fields, editable, truncated
    }

    public init(from decoder: any Decoder) throws {
        let request = try decoder.container(keyedBy: CodingKeys.self)
        conversation = try request.decode(String.self, forKey: .conversation)
        let change = try request.nestedContainer(keyedBy: ChangeKeys.self, forKey: .change)
        tool = try change.decode(String.self, forKey: .tool)
        kind = try change.decode(String.self, forKey: .kind)
        title = try change.decode(String.self, forKey: .title)
        target = try change.decode(String.self, forKey: .target)
        note = try change.decodeIfPresent(String.self, forKey: .note) ?? ""
        fields = try change.decode([[String]].self, forKey: .fields).map { Field(name: $0[0], value: $0[1]) }
        editable = try change.decode(Set<String>.self, forKey: .editable)
        truncated = try change.decode(Set<String>.self, forKey: .truncated)
    }
}

public enum ChangeAnswer: Equatable, Sendable, Encodable {
    /// `edits` holds only the fields the person changed.
    case accept(edits: [String: String] = [:])
    case reject(reason: String = "")

    private enum CodingKeys: String, CodingKey {
        case decision, arguments, reason
    }

    public func encode(to encoder: any Encoder) throws {
        var values = encoder.container(keyedBy: CodingKeys.self)
        switch self {
        case .accept(let edits):
            try values.encode("accept", forKey: .decision)
            if !edits.isEmpty { try values.encode(edits, forKey: .arguments) }
        case .reject(let reason):
            try values.encode("reject", forKey: .decision)
            try values.encode(reason, forKey: .reason)
        }
    }
}
