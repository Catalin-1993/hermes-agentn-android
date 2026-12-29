import HermesKit
import SwiftUI

extension WorkStep.Kind {
    var icon: String {
        switch self {
        case .thinking: "sparkles"
        case .terminal: "terminal"
        case .webSearch: "magnifyingglass"
        case .browse: "globe"
        case .readFile: "doc.text"
        case .writeFile: "square.and.pencil"
        case .memory: "brain"
        case .skill: "wand.and.stars"
        case .delegate: "person.2"
        case .schedule: "clock"
        case .plan: "checklist"
        case .library: "books.vertical"
        case .calendar: "calendar"
        case .tool: "wrench.adjustable"
        }
    }

    /// nil when only the tool's own name says what it does.
    fileprivate var words: LocalizedStringResource? {
        switch self {
        case .thinking: "Thinking"
        case .terminal: "Running a command"
        case .webSearch: "Searching the web"
        case .browse: "Reading a web page"
        case .readFile: "Reading files"
        case .writeFile: "Writing a file"
        case .memory: "Checking memory"
        case .skill: "Using a skill"
        case .delegate: "Asking a helper"
        case .schedule: "Scheduling"
        case .plan: "Updating the plan"
        case .library: "Using the Library"
        case .calendar: "Using the calendar"
        case .tool: nil
        }
    }
}

extension WorkStep {
    var title: String {
        kind.words.map { String(localized: $0) } ?? tool.replacing("_", with: " ").capitalized
    }
}

extension TimeInterval {
    /// "840 ms", "2.4 s" or "1 min 5 s", as the person's language writes them.
    var asDuration: String {
        let duration = Duration.milliseconds(Int(self * 1000))
        return switch self {
        case ..<1: duration.formatted(.units(allowed: [.milliseconds], width: .narrow))
        case ..<60: duration.formatted(.units(allowed: [.seconds], width: .narrow, fractionalPart: .show(length: 1)))
        default: duration.formatted(.units(allowed: [.hours, .minutes, .seconds], width: .narrow))
        }
    }
}
