import Foundation
import HermesKit

/// The agent names its changes in English; the person reads them in their own language.
extension ChangeRequest {
    private static let headings: [String: LocalizedStringResource] = [
        "memory.add": "Remember something",
        "memory.replace": "Change something remembered",
        "memory.delete": "Forget something",
        "skill_manage.update": "Change a skill",
        "skill_manage.delete": "Delete a skill",
        "write_file.write": "Write a file",
        "patch.update": "Change a file",
        "brain_calendar.create": "Add to Calendar",
        "brain_calendar.update": "Change an event",
        "brain_calendar.delete": "Delete an event",
        "brain_reminders.create": "Add a reminder",
        "brain_reminders.update": "Change a reminder",
        "brain_reminders.delete": "Delete a reminder",
    ]
    private static let labels: [String: LocalizedStringResource] = [
        "name": "Name",
        "title": "Title",
        "content": "Content",
        "file_content": "Content",
        "file_path": "File",
        "category": "Category",
        "old_string": "Replaces",
        "old_text": "Replaces",
        "new_string": "With",
        "new_text": "With",
        "target": "Where",
        "path": "File",
        "replace_all": "Everywhere",
        "now": "Now",
        "date": "Date",
        "time": "Time",
        "start_time": "Starts",
        "end_time": "Ends",
        "end_date": "Last day",
        "all_day": "All day",
        "location": "Location",
        "description": "Details",
        "details": "Details",
        "done": "Done",
        "repeat": "Repeats",
        "repeat_every": "Every how many",
        "repeat_until": "Repeats until",
        "reminders": "Reminders",
        "on_date": "Day",
        "scope": "Which ones",
    ]
    /// Values that are words of the tool, by "field.value".
    private static let values: [String: LocalizedStringResource] = [
        "target.user": "What I know about you",
        "target.memory": "My notes",
        "scope.this": "Only this day",
        "scope.following": "This day and the later ones",
        "scope.all": "Every one",
        "repeat.none": "Never",
        "repeat.daily": "Every day",
        "repeat.weekdays": "Monday to Friday",
        "repeat.weekly": "Every week",
        "repeat.monthly": "Every month",
        "repeat.yearly": "Every year",
    ]
    /// What a value says in any other field.
    private static let commonValues: [String: LocalizedStringResource] = [
        "none": "None",
        "true": "Yes",
        "false": "No",
    ]
    private static let days: Set<String> = ["date", "end_date", "on_date", "repeat_until"]
    private static let notes: [String: LocalizedStringResource] = [
        "This replaces the file that is there now.": "This replaces the file that is there now.",
    ]
    /// These only steer the tool, and the heading already says what they do.
    private static let hidden: Set<String> = ["action", "id", "mode"]

    var heading: String {
        let action = fields.first { $0.name == "action" }?.value
        if tool == "skill_manage", action == "create" { return String(localized: "Create a skill") }
        return Self.headings["\(tool).\(kind)"].map { String(localized: $0) } ?? title
    }

    var isDeletion: Bool { kind == "delete" }

    var shownFields: [Field] { fields.filter { !Self.hidden.contains($0.name) && !$0.value.isEmpty } }

    /// A shortened text cannot be edited: saving it would lose the rest.
    func canEdit(_ field: Field) -> Bool { editable.contains(field.name) && !truncated.contains(field.name) }

    func label(of field: Field) -> String {
        Self.labels[field.name].map { String(localized: $0) } ?? field.name.replacing("_", with: " ").capitalized
    }

    func text(of field: Field) -> String {
        if field.name == "reminders" { return reminders(in: field.value) }
        if Self.days.contains(field.name), let day = try? DayAndTime().day(field.value) {
            return day.formatted(.dateTime.weekday().day().month().year())
        }
        let word = Self.values["\(field.name).\(field.value)"]
            // Only a field that cannot be typed in has words of its own; "None" may be a title.
            ?? (editable.contains(field.name) ? nil : Self.commonValues[field.value.lowercased()])
        return word.map { String(localized: $0) } ?? field.value
    }

    var noteText: String { Self.notes[note].map { String(localized: $0) } ?? note }

    /// "[10, 60]" are minutes before the start.
    private func reminders(in value: String) -> String {
        guard let minutes = try? JSONDecoder().decode([Int].self, from: Data(value.utf8)), !minutes.isEmpty else {
            return String(localized: "None")
        }
        return minutes.map { minutes in
            guard minutes > 0 else { return String(localized: "when it starts") }
            let units: Set<Duration.UnitsFormatStyle.Unit> = [.days, .hours, .minutes]
            return String(localized: "\(Duration.seconds(minutes * 60).formatted(.units(allowed: units, width: .wide))) before")
        }.formatted(.list(type: .and))
    }
}
