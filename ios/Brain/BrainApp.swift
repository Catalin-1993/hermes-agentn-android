import SwiftUI

@main
struct BrainApp: App {
    private let agent = AgentRuntime.shared

    var body: some Scene {
        WindowGroup {
            AgentStatusView(state: agent.state) { Task { await agent.start() } }
                .task { await agent.start() }
        }
    }
}
