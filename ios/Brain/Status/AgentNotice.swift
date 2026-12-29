import SwiftUI

/// Says why the agent does not answer yet. Shows nothing once it is ready.
struct AgentNotice: View {
    @Environment(AgentRuntime.self) private var agent
    @Environment(ModelStore.self) private var models

    var body: some View {
        switch agent.state {
        case .starting:
            ProgressView { Text("Starting Agent runtime…") }
                .progressViewStyle(.horizontal)
        case .running:
            EmptyView()
        case .failed(let reason):
            VStack(alignment: .leading, spacing: 8) {
                Label("Could not start the Agent background runtime", systemImage: "exclamationmark.triangle.fill")
                    .font(.headline)
                Text(verbatim: reason)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(6)
                    .textSelection(.enabled)
                Button("Retry Agent") { agent.start(using: models.setup) }
                    .buttonStyle(.bordered)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(.background, in: .rect(cornerRadius: 22))
        }
    }
}

/// A small spinner with its words beside it.
struct HorizontalProgressStyle: ProgressViewStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 8) {
            ProgressView().progressViewStyle(.circular).controlSize(.small)
            configuration.label.font(.subheadline).foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }
}

extension ProgressViewStyle where Self == HorizontalProgressStyle {
    static var horizontal: Self { Self() }
}
