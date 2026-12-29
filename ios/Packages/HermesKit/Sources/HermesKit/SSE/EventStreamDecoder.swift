/// One server-sent event: the `event:` name and the joined `data:` lines.
public struct EventStreamFrame: Equatable, Sendable {
    public var name: String
    public var data: String

    public init(name: String, data: String) {
        self.name = name
        self.data = data
    }
}

/// Turns the bytes of a server-sent event stream into frames.
///
/// It works on bytes because `URLSession.AsyncBytes.lines` drops empty lines, and an empty line is what ends
/// a frame. A character split across two network reads stays intact for the same reason.
public struct EventStreamDecoder: Sendable {
    private static let defaultName = "message"

    private var line: [UInt8] = []
    private var name = EventStreamDecoder.defaultName
    private var data: [String] = []
    private var lastByteWasCarriageReturn = false

    public init() {}

    /// Returns the frames that `bytes` completes.
    public mutating func append(_ bytes: some Sequence<UInt8>) -> [EventStreamFrame] {
        bytes.compactMap { append($0) }
    }

    private mutating func append(_ byte: UInt8) -> EventStreamFrame? {
        let endsCarriageReturn = lastByteWasCarriageReturn
        lastByteWasCarriageReturn = byte == UInt8(ascii: "\r")
        switch byte {
        case UInt8(ascii: "\n") where endsCarriageReturn:
            return nil
        case UInt8(ascii: "\n"), UInt8(ascii: "\r"):
            defer { line.removeAll(keepingCapacity: true) }
            return take(line: String(decoding: line, as: UTF8.self))
        default:
            line.append(byte)
            return nil
        }
    }

    private mutating func take(line: String) -> EventStreamFrame? {
        if line.isEmpty {
            defer { name = Self.defaultName; data.removeAll() }
            return data.isEmpty ? nil : EventStreamFrame(name: name, data: data.joined(separator: "\n"))
        }
        if let value = Self.value(of: "event", in: line) {
            name = value
        } else if let value = Self.value(of: "data", in: line) {
            data.append(value)
        }
        return nil
    }

    private static func value(of field: String, in line: String) -> String? {
        guard line.hasPrefix(field + ":") else { return nil }
        let value = line.dropFirst(field.count + 1)
        return String(value.first == " " ? value.dropFirst() : value)
    }
}
