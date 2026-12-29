import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// The network under `GatewayClient`. Tests use one that answers from memory.
public protocol GatewayTransport: Sendable {
    func send(_ request: URLRequest) async throws -> GatewayResponse
    /// Opens a stream. The status arrives first, so a refusal can be read before any event.
    func open(_ request: URLRequest) async throws -> GatewayStream
}

public struct GatewayResponse: Sendable {
    public var status: Int
    public var body: Data

    public init(status: Int, body: Data) {
        self.status = status
        self.body = body
    }
}

public struct GatewayStream: Sendable {
    public var status: Int
    /// The body as it arrives, cut anywhere.
    public var chunks: AsyncThrowingStream<[UInt8], any Error>

    public init(status: Int, chunks: AsyncThrowingStream<[UInt8], any Error>) {
        self.status = status
        self.chunks = chunks
    }
}

#if !canImport(FoundationNetworking)
/// The real network. `URLSession` streams bytes only on Apple systems.
public struct URLSessionTransport: GatewayTransport {
    private let session: URLSession

    public init() {
        let configuration = URLSessionConfiguration.ephemeral
        // A turn can think for minutes. Only silence ends it: the agent sends keep-alives in between.
        configuration.timeoutIntervalForRequest = 120
        configuration.timeoutIntervalForResource = 24 * 60 * 60
        session = URLSession(configuration: configuration)
    }

    public func send(_ request: URLRequest) async throws -> GatewayResponse {
        let (body, response) = try await session.data(for: request)
        return GatewayResponse(status: Self.status(of: response), body: body)
    }

    public func open(_ request: URLRequest) async throws -> GatewayStream {
        let (bytes, response) = try await session.bytes(for: request)
        let chunks = AsyncThrowingStream<[UInt8], any Error> { continuation in
            let reading = Task {
                do {
                    var line: [UInt8] = []
                    for try await byte in bytes {
                        line.append(byte)
                        guard byte == UInt8(ascii: "\n") else { continue }
                        continuation.yield(line)
                        line.removeAll(keepingCapacity: true)
                    }
                    continuation.yield(line)
                    continuation.finish()
                } catch {
                    continuation.finish(throwing: error)
                }
            }
            continuation.onTermination = { _ in reading.cancel() }
        }
        return GatewayStream(status: Self.status(of: response), chunks: chunks)
    }

    private static func status(of response: URLResponse) -> Int {
        (response as? HTTPURLResponse)?.statusCode ?? 0
    }
}
#endif
