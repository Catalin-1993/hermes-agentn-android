import SwiftUI

@main
struct BrainApp: App {
    @Environment(\.scenePhase) private var phase

    init() {
        AgentRuntime.shared.start(using: ModelStore.shared.setup)
    }

    var body: some Scene {
        WindowGroup {
            ChatScreen()
                .environment(AgentRuntime.shared)
                .environment(ApprovalCenter.shared)
                .environment(ConversationStore.shared)
                .environment(ModelStore.shared)
        }
        .onChange(of: phase) { before, now in
            if before == .background, now != .background { Task { await ConversationStore.shared.resume() } }
        }
    }
}
