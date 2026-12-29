import Foundation

/// JSON whose shape is not known ahead, such as a tool's input.
public enum JSONValue: Equatable, Sendable, Decodable {
    case null
    case bool(Bool)
    case number(Double)
    case string(String)
    case array([JSONValue])
    case object([String: JSONValue])

    public init(from decoder: any Decoder) throws {
        let value = try decoder.singleValueContainer()
        if value.decodeNil() {
            self = .null
        } else if let bool = try? value.decode(Bool.self) {
            self = .bool(bool)
        } else if let number = try? value.decode(Double.self) {
            self = .number(number)
        } else if let string = try? value.decode(String.self) {
            self = .string(string)
        } else if let array = try? value.decode([JSONValue].self) {
            self = .array(array)
        } else {
            self = .object(try value.decode([String: JSONValue].self))
        }
    }

    init?(text: String) {
        guard let value = try? JSONDecoder().decode(JSONValue.self, from: Data(text.utf8)) else { return nil }
        self = value
    }

    subscript(_ key: String) -> JSONValue? {
        if case .object(let fields) = self { fields[key] } else { nil }
    }

    var string: String? {
        if case .string(let string) = self { string } else { nil }
    }

    var array: [JSONValue]? {
        if case .array(let array) = self { array } else { nil }
    }

    /// For a person to read: an object becomes "name: value" lines, those that say the most first.
    var text: String {
        switch self {
        case .null: ""
        case .bool(let bool): String(bool)
        case .number(let number): Int(exactly: number).map(String.init) ?? String(number)
        case .string(let string): string
        case .array(let values): values.map(\.text).joined(separator: "\n")
        case .object(let fields):
            fields.filter { $0.value != .null }
                .sorted { (Self.rank($0.key), $0.key) < (Self.rank($1.key), $1.key) }
                .map { "\($0.key): \($0.value.text)" }.joined(separator: "\n")
        }
    }

    /// The fields that tell best what a call is about, in the order to look for them.
    static let telling = [
        "title", "query", "q", "url", "path", "command", "file", "name", "task", "date", "content", "text",
    ]

    private static func rank(_ field: String) -> Int { telling.firstIndex(of: field) ?? telling.count }
}
