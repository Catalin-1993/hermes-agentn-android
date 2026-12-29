import HermesKit
import SwiftUI

/// One question, the work done for it and the reply.
struct TurnView: View {
    let turn: ChatTurn
    /// Asks again. Only the last turn has it.
    let retry: (() -> Void)?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(verbatim: turn.question)
                .padding(.horizontal, 16)
                .padding(.vertical, 11)
                .background(Color(.bubble), in: .rect(cornerRadius: 22))
                .contextMenu {
                    Button("Copy", systemImage: "doc.on.doc") { UIPasteboard.general.string = turn.question }
                }
                .padding(.leading, 56)
                .frame(maxWidth: .infinity, alignment: .trailing)
            WorkLine(turn: turn)
            if !turn.reply.isEmpty { ReplyText(text: turn.reply) }
            ending
        }
    }

    @ViewBuilder private var ending: some View {
        switch turn.state {
        case .working:
            EmptyView()
        case .finished:
            HStack(spacing: 4) {
                Button("Copy", systemImage: "doc.on.doc") { UIPasteboard.general.string = turn.reply }
                    .frame(width: 44, height: 44)
                ShareLink(item: turn.reply) { Label("Share", systemImage: "square.and.arrow.up") }
                    .frame(width: 44, height: 44)
            }
            .labelStyle(.iconOnly)
            .font(.subheadline)
            .foregroundStyle(.secondary)
            .padding(.leading, -12)
        case .stopped:
            note("You stopped this reply.")
        case .interrupted:
            note("This reply was interrupted because the app was closed.")
            retryButton
        case .failed(let reason):
            Label("The agent could not finish this reply.", systemImage: "exclamationmark.circle")
                .foregroundStyle(Color(.danger))
            if !reason.isEmpty {
                Text(verbatim: reason)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .textSelection(.enabled)
            }
            retryButton
        }
    }

    private func note(_ words: LocalizedStringKey) -> some View {
        Text(words).font(.subheadline).foregroundStyle(.secondary)
    }

    @ViewBuilder private var retryButton: some View {
        if let retry { Button("Try again", systemImage: "arrow.clockwise", action: retry).buttonStyle(.bordered) }
    }
}
