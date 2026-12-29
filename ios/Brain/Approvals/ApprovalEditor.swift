import HermesKit
import SwiftUI

/// A change in full. What the person may correct can be edited before it is accepted.
struct ApprovalEditor: View {
    let change: ChangeRequest
    @Environment(ApprovalCenter.self) private var approvals
    @Environment(\.dismiss) private var dismiss
    @State private var texts: [String: String]

    init(change: ChangeRequest) {
        self.change = change
        texts = Dictionary(uniqueKeysWithValues: change.fields.map { ($0.name, $0.value) })
    }

    private var edits: [String: String] {
        Dictionary(uniqueKeysWithValues: change.fields.filter { change.canEdit($0) && texts[$0.name] != $0.value }
            .map { ($0.name, texts[$0.name] ?? $0.value) })
    }

    var body: some View {
        NavigationStack {
            Form {
                ForEach(change.shownFields) { field in
                    Section(change.label(of: field)) {
                        if change.canEdit(field) {
                            TextField(change.label(of: field), text: text(of: field), axis: .vertical)
                        } else {
                            Text(verbatim: change.text(of: field)).textSelection(.enabled)
                        }
                    }
                }
            }
            .navigationTitle(change.heading)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(edits.isEmpty ? (change.isDeletion ? "Delete" : "Accept") : "Save and accept") {
                        approvals.accept(change.id, edits: edits)
                        dismiss()
                    }
                }
            }
        }
    }

    private func text(of field: ChangeRequest.Field) -> Binding<String> {
        Binding { texts[field.name] ?? "" } set: { texts[field.name] = $0 }
    }
}
