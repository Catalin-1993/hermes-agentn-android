import HermesKit
import SwiftUI

/// Asks the person before the agent saves, changes or deletes something.
struct ApprovalCard: View {
    let waiting: ApprovalCenter.Pending
    /// Whether the conversation on the screen asks.
    let isFromHere: Bool
    @Environment(ApprovalCenter.self) private var approvals
    @State private var isEditing = false

    private var change: ChangeRequest { waiting.change }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 2) {
                Text(isFromHere ? "Needs your OK" : "Needs your OK, in another conversation")
                    .font(.footnote)
                    .foregroundStyle(Color(.caution))
                Text(verbatim: change.heading).font(.title3.bold())
            }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
            ForEach(change.shownFields) { field in
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: change.label(of: field)).font(.caption).foregroundStyle(.secondary)
                    Text(verbatim: change.text(of: field)).lineLimit(5)
                }
            }
            if !change.note.isEmpty { Text(verbatim: change.noteText).font(.footnote).foregroundStyle(.secondary) }
            TimeLeft(end: waiting.expiresAt)
            HStack(spacing: 8) {
                Button("Reject") { approvals.reject(change.id) }
                    .buttonStyle(ApprovalButtonStyle(fill: Color(.quiet), words: .primary))
                Button(change.shownFields.contains(where: change.canEdit) ? "Edit" : "Show all") { isEditing = true }
                    .buttonStyle(ApprovalButtonStyle(fill: Color(.quiet), words: .primary))
                Button(change.isDeletion ? "Delete" : "Accept") { approvals.accept(change.id) }
                    .buttonStyle(ApprovalButtonStyle(fill: change.isDeletion ? Color(.danger) : .accentColor, words: .white))
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(20)
        .background(.background, in: .rect(cornerRadius: 28))
        .shadow(color: .black.opacity(0.08), radius: 12, y: 4)
        .sheet(isPresented: $isEditing) { ApprovalEditor(change: change) }
    }
}

private struct TimeLeft: View {
    let end: Date

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let left = end.timeIntervalSince(context.date)
            if left > 0, left < 120 {
                Text("Cancelled by itself in \(Duration.seconds(left).formatted(.time(pattern: .minuteSecond)))")
                    .font(.footnote)
                    .foregroundStyle(Color(.caution))
            }
        }
    }
}

private struct ApprovalButtonStyle: ButtonStyle {
    let fill: Color
    let words: Color

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.medium))
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .foregroundStyle(words)
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(fill, in: .rect(cornerRadius: 24))
            .opacity(configuration.isPressed ? 0.7 : 1)
            .contentShape(.rect)
    }
}
