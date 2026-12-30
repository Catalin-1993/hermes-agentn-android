import Foundation
import HermesKit

/// Answers what Python asks the app through `brain_ios.app`.
enum AppDoor {
    /// Runs on Python's own thread, which waits for the answer.
    static func answer(_ request: String, _ payload: String) -> String {
        switch request {
        case "approve": wait { await approve(payload) }
        case "calendar": wait { await answer(payload, with: PhoneCalendar.shared.answer) }
        case "reminders": wait { await answer(payload, with: PhoneReminders.shared.answer) }
        default: #"{"error": "This app does not know the request."}"#
        }
    }

    /// The agent reads `{"error": ...}` as a tool that did not work.
    private static func answer<Request: Decodable & Sendable, Answer: Encodable & Sendable>(
        _ payload: String, with work: @Sendable (Request) async throws -> Answer
    ) async -> String {
        let decoder = JSONDecoder(), encoder = JSONEncoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        encoder.keyEncodingStrategy = .convertToSnakeCase
        do {
            let answer = try await work(try decoder.decode(Request.self, from: Data(payload.utf8)))
            return String(decoding: try encoder.encode(answer), as: UTF8.self)
        } catch {
            let reason = error is DecodingError ? String(describing: error) : error.localizedDescription
            // Text always encodes.
            return String(decoding: try! encoder.encode(["error": reason]), as: UTF8.self)
        }
    }

    private static func approve(_ payload: String) async -> String {
        let answer: ChangeAnswer
        do {
            let change = try JSONDecoder().decode(ChangeRequest.self, from: Data(payload.utf8))
            answer = await ApprovalCenter.shared.ask(change)
        } catch {
            answer = .reject(reason: "the app could not show it")
        }
        // An answer holds only text, so it always encodes.
        return String(decoding: try! JSONEncoder().encode(answer), as: UTF8.self)
    }

    private static func wait(for work: @escaping @Sendable () async -> String) -> String {
        /// Written once before the signal and read after it.
        final class Answer: @unchecked Sendable { var text = "" }
        let answer = Answer()
        let done = DispatchSemaphore(value: 0)
        Task {
            answer.text = await work()
            done.signal()
        }
        done.wait()
        return answer.text
    }
}
