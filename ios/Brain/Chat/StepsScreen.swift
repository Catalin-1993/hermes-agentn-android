import HermesKit
import SwiftUI

/// Everything the agent did for one reply, in order.
struct StepsScreen: View {
    let turn: ChatTurn
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let trail = WorkTrail(turn.steps)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if !trail.plan.isEmpty { PlanList(items: trail.plan).padding(.bottom, 24) }
                    ForEach(trail.groups) { group in
                        StepRow(group: group, isLast: group.id == trail.groups.last?.id)
                    }
                }
                .padding(16)
            }
            .background(Color(.canvas))
            .navigationTitle("Steps")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }
}

private struct PlanList: View {
    let items: [PlanItem]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Plan").font(.headline)
                Spacer()
                Text("\(items.count { $0.status == .completed }) of \(items.count)")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                HStack(alignment: .firstTextBaseline, spacing: 10) {
                    Image(systemName: Self.icon(of: item.status))
                        .foregroundStyle(item.status == .pending ? Color.secondary : .accentColor)
                    Text(verbatim: item.text)
                        .strikethrough(item.status == .cancelled)
                        .foregroundStyle(item.status == .cancelled ? .secondary : .primary)
                }
                .font(.subheadline)
            }
        }
        .padding(16)
        .background(.background, in: .rect(cornerRadius: 22))
    }

    private static func icon(of status: PlanItem.Status) -> String {
        switch status {
        case .pending: "circle"
        case .inProgress: "circle.dotted.circle"
        case .completed: "checkmark.circle.fill"
        case .cancelled: "xmark.circle"
        }
    }
}

private struct StepRow: View {
    let group: WorkTrail.Group
    let isLast: Bool
    @State private var isOpen = false

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(spacing: 4) {
                Image(systemName: group.kind.icon)
                    .font(.footnote)
                    .foregroundStyle(group.failed ? Color(.danger) : .accentColor)
                    .frame(width: 32, height: 32)
                    .background(.background, in: .circle)
                if !isLast { Rectangle().fill(.quaternary).frame(width: 1) }
            }
            .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 12) {
                Button { withAnimation { isOpen.toggle() } } label: { summary }
                    .buttonStyle(.plain)
                if isOpen { ForEach(group.steps) { StepDetail(step: $0) } }
            }
            .padding(.top, 6)
            .padding(.bottom, 20)
        }
    }

    private var summary: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 8) {
                Text(verbatim: group.steps[0].title).font(.subheadline.weight(.medium))
                if group.steps.count > 1 {
                    Text(verbatim: "\(group.steps.count)")
                        .font(.caption)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 2)
                        .background(Color(.quiet), in: .capsule)
                }
                Spacer()
                Group {
                    if group.isRunning {
                        Text("Running")
                    } else if group.failed {
                        Text("Failed").foregroundStyle(Color(.danger))
                    } else if let duration = group.duration, duration > 0 {
                        Text(verbatim: duration.asDuration)
                    }
                    Image(systemName: isOpen ? "chevron.up" : "chevron.down")
                }
                .font(.caption)
                .foregroundStyle(.secondary)
            }
            if let detail = group.steps.last?.detail, !detail.isEmpty {
                Text(verbatim: detail).font(.footnote).foregroundStyle(.secondary).lineLimit(isOpen ? nil : 2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(.rect)
    }
}

private struct StepDetail: View {
    let step: WorkStep

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if !step.input.isEmpty { LongText(heading: "Input", text: step.input) }
            if step.kind == .thinking {
                LongText(heading: nil, text: step.result)
            } else if step.result.isEmpty {
                if !step.isRunning { Text("No output").font(.footnote).foregroundStyle(.secondary) }
            } else {
                LongText(heading: "Result", text: step.result)
            }
        }
    }
}

/// Text from a tool. A long one shows its start until the person asks for all of it.
private struct LongText: View {
    let heading: LocalizedStringKey?
    let text: String
    @State private var showsAll = false

    private static let limit = 1_600

    var body: some View {
        let isCut = !showsAll && text.count > Self.limit
        VStack(alignment: .leading, spacing: 4) {
            if let heading { Text(heading).font(.caption).foregroundStyle(.secondary) }
            VStack(alignment: .leading, spacing: 8) {
                Text(verbatim: isCut ? String(text.prefix(Self.limit)) + "…" : text)
                    .font(heading == nil ? .footnote : .footnote.monospaced())
                    .textSelection(.enabled)
                if isCut { Button("Show all") { showsAll = true }.font(.footnote) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .background(.background, in: .rect(cornerRadius: 12))
        }
    }
}
