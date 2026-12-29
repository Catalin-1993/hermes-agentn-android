import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Talks to an agent over the Hermes chat API. The same calls serve the agent inside the app and a linked Mac.
public struct GatewayClient: Sendable {
    private let endpoint: AgentEndpoint
    private let transport: any GatewayTransport

    public init(endpoint: AgentEndpoint, transport: any GatewayTransport) {
        self.endpoint = endpoint
        self.transport = transport
    }

    public func sessions(limit: Int = 50) async throws -> [ChatSession] {
        let page: Page<SessionRow> = try await get("/api/sessions?limit=\(limit)")
        return page.data.map(\.session)
    }

    /// Starts a conversation and returns its id.
    public func createSession(title: String = "") async throws -> String {
        let answer: CreatedSession = try await post("/api/sessions", title.isBlank ? [:] : ["title": title])
        return answer.session.id
    }

    public func messages(in sessionID: String) async throws -> [ChatMessage] {
        let page: Page<MessageRow> = try await get("/api/sessions/\(Self.encode(sessionID))/messages")
        return page.data.compactMap(\.message)
    }

    /// Sends one message and reports what the agent does until it is done. Ending the loop drops the stream,
    /// which also stops the agent.
    public func chat(in sessionID: String, message: String) -> AsyncThrowingStream<ChatEvent, any Error> {
        AsyncThrowingStream { continuation in
            let turn = Task {
                do {
                    var request = try request("/api/sessions/\(Self.encode(sessionID))/chat/stream", body: ["message": message])
                    request.setValue("text/event-stream", forHTTPHeaderField: "Accept")
                    let stream = try await transport.open(request)
                    guard stream.status == 200 else {
                        var body = Data()
                        for try await chunk in stream.chunks { body.append(contentsOf: chunk) }
                        throw Self.error(status: stream.status, body: body)
                    }
                    var decoder = EventStreamDecoder()
                    for try await chunk in stream.chunks {
                        for event in decoder.append(chunk).compactMap(ChatEvent.init(frame:)) {
                            continuation.yield(event)
                        }
                    }
                    continuation.finish()
                } catch {
                    continuation.finish(throwing: error)
                }
            }
            continuation.onTermination = { _ in turn.cancel() }
        }
    }

    public func answerApproval(runID: String, choice: String) async throws {
        try await send(request("/v1/runs/\(Self.encode(runID))/approval", body: ["choice": choice]))
    }

    public func stop(runID: String) async throws {
        try await send(request("/v1/runs/\(Self.encode(runID))/stop", body: [:]))
    }

    // MARK: - Requests

    private func get<Answer: Decodable>(_ path: String) async throws -> Answer {
        try await decode(send(request(path)))
    }

    private func post<Answer: Decodable>(_ path: String, _ body: [String: String]) async throws -> Answer {
        try await decode(send(request(path, body: body)))
    }

    private func request(_ path: String, body: [String: String]? = nil) throws -> URLRequest {
        let address = endpoint.address.hasSuffix("/") ? String(endpoint.address.dropLast()) : endpoint.address
        guard let url = URL(string: address + path), url.host() != nil else {
            throw GatewayError.invalidAddress(endpoint.address)
        }
        var request = URLRequest(url: url)
        request.setValue("Bearer \(endpoint.key)", forHTTPHeaderField: "Authorization")
        if let body {
            request.httpMethod = "POST"
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONEncoder().encode(body)
        }
        return request
    }

    @discardableResult
    private func send(_ request: URLRequest) async throws -> Data {
        let response = try await transport.send(request)
        guard (200..<300).contains(response.status) else {
            throw Self.error(status: response.status, body: response.body)
        }
        return response.body
    }

    private func decode<Answer: Decodable>(_ body: Data) throws -> Answer {
        do {
            return try JSONDecoder().decode(Answer.self, from: body)
        } catch {
            throw GatewayError.unreadableAnswer
        }
    }

    private static func error(status: Int, body: Data) -> GatewayError {
        switch status {
        case 401, 403: return .keyRefused
        case 404: return .notFound
        case 409: return .runEnded
        case 429: return .busy
        default:
            let failure = try? JSONDecoder().decode(Failure.self, from: body)
            return .server(status: status, message: failure?.error.message ?? "")
        }
    }

    private static func encode(_ segment: String) -> String {
        segment.addingPercentEncoding(withAllowedCharacters: .alphanumerics.union(CharacterSet(charactersIn: "-_."))) ?? segment
    }
}

// MARK: - Answers

private struct Page<Row: Decodable>: Decodable {
    var data: [Row]
}

private struct CreatedSession: Decodable {
    struct Row: Decodable {
        var id: String
    }

    var session: Row
}

private struct Failure: Decodable {
    struct Detail: Decodable {
        var message: String
    }

    var error: Detail
}

private struct SessionRow: Decodable {
    var session: ChatSession

    private enum CodingKeys: String, CodingKey {
        case id, title, preview, lastActive = "last_active", messageCount = "message_count"
    }

    init(from decoder: any Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        session = ChatSession(
            id: try values.decode(String.self, forKey: .id),
            title: try values.decodeIfPresent(String.self, forKey: .title) ?? "",
            preview: try values.decodeIfPresent(String.self, forKey: .preview) ?? "",
            lastActive: try values.decodeIfPresent(Double.self, forKey: .lastActive),
            messageCount: try values.decodeIfPresent(Int.self, forKey: .messageCount) ?? 0)
    }
}

private struct MessageRow: Decodable {
    /// nil for tool results, system notes and empty messages.
    var message: ChatMessage?

    private struct Part: Decodable {
        var text: String?
    }

    private enum CodingKeys: String, CodingKey {
        case role, content
    }

    init(from decoder: any Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        guard let role = ChatMessage.Role(rawValue: try values.decode(String.self, forKey: .role)) else { return }
        let text: String
        if let parts = try? values.decode([Part].self, forKey: .content) {
            text = parts.compactMap(\.text).joined()
        } else {
            text = try values.decodeIfPresent(String.self, forKey: .content) ?? ""
        }
        if !text.isBlank { message = ChatMessage(role: role, text: text) }
    }
}
