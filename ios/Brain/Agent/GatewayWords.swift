import Foundation
import HermesKit

/// What went wrong between the app and its agent, for the person to read.
extension GatewayError: @retroactive LocalizedError {
    public var errorDescription: String? {
        switch self {
        case .server(_, let message) where !message.isEmpty: message
        case .notFound: String(localized: "This conversation is no longer there.")
        case .busy: String(localized: "The agent is busy. Try again in a moment.")
        default: String(localized: "The agent did not answer.")
        }
    }
}
