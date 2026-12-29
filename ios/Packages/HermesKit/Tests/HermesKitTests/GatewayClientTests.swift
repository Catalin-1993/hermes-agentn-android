import Foundation
import Testing
@testable import HermesKit
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Answers from recorded replies and remembers what was asked.
private actor RecordedTransport: GatewayTransport {
    private let status: Int
    private let body: Data
    private(set) var requests: [URLRequest] = []

    init(status: Int = 200, body: Data = Data("{}".utf8)) {
        self.status = status
        self.body = body
    }

    /// `fixture` is an answer recorded from the real chat server.
    init(status: Int = 200, fixture: String) throws {
        let file = try #require(Bundle.module.url(forResource: "Fixtures/" + fixture, withExtension: nil))
        self.init(status: status, body: try Data(contentsOf: file))
    }

    func send(_ request: URLRequest) async throws -> GatewayResponse {
        requests.append(request)
        return GatewayResponse(status: status, body: body)
    }

    func open(_ request: URLRequest) async throws -> GatewayStream {
        requests.append(request)
        let body = body
        return GatewayStream(status: status, chunks: AsyncThrowingStream { continuation in
            for start in stride(from: 0, to: body.count, by: 100) {
                continuation.yield([UInt8](body[start..<min(start + 100, body.count)]))
            }
            continuation.finish()
        })
    }
}

@Suite struct GatewayClientTests {
    private func client(_ transport: RecordedTransport, address: String = "http://127.0.0.1:8642") -> GatewayClient {
        GatewayClient(endpoint: AgentEndpoint(address: address, key: "secret"), transport: transport)
    }

    @Test func aRecordedChatReadsAsStepsThenReply() async throws {
        let transport = try RecordedTransport(fixture: "chat-with-tool.sse")
        var events: [ChatEvent] = []
        for try await event in client(transport).chat(in: "one two", message: "I live in Lisbon") { events.append(event) }

        #expect(events == [
            .runStarted(runID: "run_65efb3d8cde746c39979f05c56c8954e"),
            .toolStarted(name: "memory", preview: "+user: \"Lives in Lisbon\""),
            .toolFinished(name: "memory", failed: false),
            .replyDelta("\n\nSaved "),
            .replyDelta("it. "),
            .replyCompleted("Saved it."),
            .runEnded(.completed),
            .done,
        ])
        let request = try #require(await transport.requests.first)
        #expect(request.url?.absoluteString == "http://127.0.0.1:8642/api/sessions/one%20two/chat/stream")
        #expect(request.value(forHTTPHeaderField: "Authorization") == "Bearer secret")
        #expect(try JSONDecoder().decode([String: String].self, from: request.httpBody ?? Data()) == ["message": "I live in Lisbon"])
    }

    @Test func recordedSessionsAndMessagesAreRead() async throws {
        let sessions = try await client(RecordedTransport(fixture: "sessions.json")).sessions()
        #expect(sessions.map(\.title) == ["Phone"])
        #expect(sessions.first?.preview == "I live in Lisbon")
        #expect(sessions.first?.messageCount == 4)
        #expect(sessions.first?.lastActive != nil)

        // Four rows are stored; the tool call and its result are not something a person reads.
        let messages = try await client(RecordedTransport(fixture: "messages.json")).messages(in: "one")
        #expect(messages == [
            ChatMessage(role: .user, text: "I live in Lisbon"), ChatMessage(role: .assistant, text: "Saved it."),
        ])
    }

    @Test func messagesMadeOfPartsKeepTheirText() async throws {
        let body = #"{"data": [{"role": "user", "content": [{"type": "text", "text": "Look"}, {"type": "image_url"}]}]}"#
        let messages = try await client(RecordedTransport(body: Data(body.utf8))).messages(in: "one")
        #expect(messages == [ChatMessage(role: .user, text: "Look")])
    }

    @Test func aRefusedKeyIsToldApartBeforeAndDuringAChat() async throws {
        await #expect(throws: GatewayError.keyRefused) {
            _ = try await client(RecordedTransport(status: 401, fixture: "refused.json")).sessions()
        }
        await #expect(throws: GatewayError.keyRefused) {
            for try await _ in try client(RecordedTransport(status: 401, fixture: "refused.json")).chat(in: "one", message: "Hi") {}
        }
    }

    @Test(arguments: [
        (404, GatewayError.notFound), (409, .runEnded), (429, .busy),
        (500, .server(status: 500, message: "Out of room")),
    ])
    func failuresSayWhatWentWrong(status: Int, expected: GatewayError) async {
        let transport = RecordedTransport(status: status, body: Data(#"{"error": {"message": "Out of room"}}"#.utf8))
        await #expect(throws: expected) { try await client(transport).stop(runID: "run") }
    }

    @Test func anAddressWithoutAHostIsRefused() async {
        await #expect(throws: GatewayError.invalidAddress("mac")) {
            _ = try await client(RecordedTransport(), address: "mac").sessions()
        }
    }

    @Test func approvalsAlwaysOfferAWayOut() {
        let frame = EventStreamFrame(name: "approval.request", data: #"{"run_id": "r", "command": "rm", "choices": []}"#)
        #expect(ChatEvent(frame: frame) == .approvalRequested(
            ApprovalRequest(runID: "r", command: "rm", summary: "", choices: ["once", "deny"])))
    }
}
