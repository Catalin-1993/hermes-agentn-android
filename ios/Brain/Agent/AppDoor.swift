import Foundation
import HermesKit

/// Answers what Python asks the app through `brain_ios.app`.
enum AppDoor {
    /// Runs on Python's own thread, which waits for the answer.
    static func answer(_ request: String, _ payload: String) -> String {
        switch request {
        case "approve": wait { await approve(payload) }
        default: #"{"error": "This app does not know the request."}"#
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
