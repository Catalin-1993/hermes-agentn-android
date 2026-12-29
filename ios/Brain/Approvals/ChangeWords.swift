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
    ]
    private static let memoryPlaces: [String: LocalizedStringResource] = [
        "user": "What I know about you",
        "memory": "My notes",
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
        if tool == "memory", field.name == "target", let place = Self.memoryPlaces[field.value] {
            return String(localized: place)
        }
        return field.value
    }
}
