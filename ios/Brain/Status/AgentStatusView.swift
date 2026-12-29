import HermesKit
import SwiftUI

/// Says whether the agent inside the app is starting, ready or could not start.
struct AgentStatusView: View {
    let state: AgentRuntime.State
    let retry: () -> Void

    var body: some View {
        VStack(spacing: 24) {
            Image(.agentLogo)
                .resizable()
                .frame(width: 88, height: 88)
                .accessibilityHidden(true)
            status
        }
        .multilineTextAlignment(.center)
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color(.canvas))
    }

    @ViewBuilder private var status: some View {
        switch state {
        case .starting:
            ProgressView("Starting Agent runtime…")
        case .running:
            Label("Agent is ready", systemImage: "checkmark.circle.fill")
                .font(.headline)
        case .failed(let reason):
            VStack(spacing: 8) {
                Text("Could not start the Agent background runtime")
                    .font(.headline)
                Text(verbatim: reason)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .textSelection(.enabled)
            }
            Button("Retry Agent", action: retry)
                .buttonStyle(.borderedProminent)
        }
    }
}

#Preview("Starting") { AgentStatusView(state: .starting) {} }
#Preview("Ready") { AgentStatusView(state: .running(AgentEndpoint(address: "", key: ""))) {} }
#Preview("Failed") { AgentStatusView(state: .failed(reason: "No module named 'agent'")) {} }
