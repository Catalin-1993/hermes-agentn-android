import HermesKit
import SwiftUI

/// One line on what the agent does now, or did. A tap shows every step.
struct WorkLine: View {
    let turn: ChatTurn
    @State private var showsSteps = false

    private var isBusy: Bool { turn.state == .working && turn.reply.isEmpty }

    var body: some View {
        if isBusy || !turn.steps.isEmpty {
            Button { showsSteps = true } label: {
                HStack(spacing: 8) {
                    if isBusy {
                        ProgressView().controlSize(.small)
                        HeldText(text: now)
                    } else {
                        Image(systemName: "checklist")
                        Text("\(turn.steps.count) steps")
                        if let spent { Text(verbatim: "· \(spent.asDuration)") }
                    }
                    if !turn.steps.isEmpty { Image(systemName: "chevron.right").font(.caption2.weight(.semibold)) }
                }
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .frame(minHeight: 32)
                .contentShape(.rect)
            }
            .buttonStyle(.plain)
            .disabled(turn.steps.isEmpty)
            .accessibilityHint("Shows the steps")
            .sheet(isPresented: $showsSteps) { StepsScreen(turn: turn) }
        }
    }

    private var now: String {
        guard let step = turn.steps.last(where: \.isRunning) else { return String(localized: "Thinking") }
        return step.detail.isEmpty ? step.title : "\(step.title) · \(step.detail)"
    }

    private var spent: TimeInterval? { turn.endedAt.map { $0.timeIntervalSince(turn.askedAt) } }
}

/// Text that stays long enough to be read, however fast it changes.
private struct HeldText: View {
    let text: String
    @State private var shown: String?
    @State private var shownAt = Date.distantPast

    var body: some View {
        Text(verbatim: shown ?? text)
            .lineLimit(1)
            .task(id: text) {
                let left = 0.7 - Date.now.timeIntervalSince(shownAt)
                if left > 0 { try? await Task.sleep(for: .seconds(left)) }
                guard !Task.isCancelled else { return }
                shown = text
                shownAt = .now
            }
    }
}
