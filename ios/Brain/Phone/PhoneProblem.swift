import Foundation

/// Why the phone could not do what the agent asked. The agent reads it and tells the person in their language.
enum PhoneProblem: LocalizedError {
    case notAllowed(String)
    case nowhereToSave(String)
    case notFound(String)
    case missing(String)
    case repeats
    case endsFirst

    var errorDescription: String? {
        switch self {
        case .notAllowed(let place):
            "The person has not allowed Brain to use \(place). They can allow it in the iPhone's Settings, under Apps, "
                + "Brain, \(place)."
        case .nowhereToSave(let kind): "This iPhone has no \(kind) to save to. The person can add one first."
        case .notFound(let kind): "There is no such \(kind). List them again to find its id."
        case .missing(let field): "\(field) is missing."
        case .repeats:
            "This event repeats. Give scope: this or following with on_date for the day meant, or all for every one."
        case .endsFirst: "The end is before the start."
        }
    }
}

extension String? {
    /// The agent leaves a field out or sends it empty.
    var nonEmpty: String? { self.flatMap { $0.isEmpty ? nil : $0 } }
}

extension String {
    var nonEmpty: String? { isEmpty ? nil : self }
}
