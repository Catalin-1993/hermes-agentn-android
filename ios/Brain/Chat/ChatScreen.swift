import HermesKit
import SwiftUI

/// The conversation on the screen. Everything else opens over it.
struct ChatScreen: View {
    enum Page: Identifiable {
        case conversations, library, models, settings

        var id: Self { self }
    }

    @Environment(ApprovalCenter.self) private var approvals
    @Environment(ConversationStore.self) private var store
    @Environment(ModelStore.self) private var models
    @State private var page: Page?
    @State private var position = ScrollPosition(edge: .bottom)
    @State private var isAtEnd = true

    private var conversation: Conversation { store.current }

    var body: some View {
        NavigationStack {
            content
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color(.canvas))
                .safeAreaInset(edge: .bottom, spacing: 0) { footer }
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { toolbar }
        }
        .sheet(item: $page) { page in
            switch page {
            case .conversations: ConversationsScreen()
            case .library: LibraryScreen()
            case .models:
                NavigationStack {
                    ModelsScreen()
                        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { self.page = nil } } }
                }
            case .settings: SettingsScreen()
            }
        }
    }

    @ViewBuilder private var content: some View {
        if let problem = conversation.problem {
            ContentUnavailableView {
                Label("Could not open this conversation", systemImage: "exclamationmark.bubble")
            } description: {
                Text(verbatim: problem)
            } actions: {
                Button("Try again") { Task { await conversation.load() } }
            }
        } else if conversation.isLoading {
            ProgressView()
        } else if conversation.turns.isEmpty {
            EmptyChat { page = .models }
        } else {
            turns
        }
    }

    private var turns: some View {
        ScrollView {
            turnList.padding(16)
        }
        .id(ObjectIdentifier(conversation))
        .scrollPosition($position)
        .defaultScrollAnchor(.bottom, for: .initialOffset)
        .defaultScrollAnchor(.bottom, for: .sizeChanges)
        .scrollDismissesKeyboard(.interactively)
        .onScrollGeometryChange(for: Bool.self) { geometry in
            // The container is what the bars leave free, so its end is where the last visible line is.
            geometry.contentOffset.y + geometry.contentInsets.top + geometry.containerSize.height
                >= geometry.contentSize.height - 60
        } action: { _, isAtEnd in
            self.isAtEnd = isAtEnd
        }
        .overlay(alignment: .bottom) {
            if !isAtEnd {
                Button("Go to latest message", systemImage: "arrow.down") {
                    withAnimation { position.scrollTo(edge: .bottom) }
                }
                .labelStyle(.iconOnly)
                .buttonStyle(RoundButtonStyle(fill: Color(uiColor: .systemBackground), icon: .primary))
                .shadow(color: .black.opacity(0.12), radius: 6, y: 2)
                .padding(8)
            }
        }
    }

    private var turnList: some View {
        LazyVStack(alignment: .leading, spacing: 24) {
            ForEach(conversation.turns) { turn in
                if startsAnotherTime(turn) { TimeSeparator(date: turn.askedAt) }
                TurnView(turn: turn, retry: retry(for: turn))
            }
        }
    }

    private var footer: some View {
        VStack(spacing: 12) {
            if let waiting = approvals.pending.first {
                ApprovalCard(waiting: waiting, isFromHere: waiting.change.conversation == conversation.sessionID)
                    .id(waiting.id)
            }
            AgentNotice()
            Composer(conversation: conversation, send: send)
        }
        .padding(EdgeInsets(top: 12, leading: 16, bottom: 8, trailing: 16))
        .background {
            LinearGradient(colors: [Color(.canvas).opacity(0), Color(.canvas)], startPoint: .top, endPoint: .center)
                .ignoresSafeArea()
        }
    }

    @ToolbarContentBuilder private var toolbar: some ToolbarContent {
        ToolbarItem(placement: .topBarLeading) {
            Button("Conversations", systemImage: "line.3.horizontal") { page = .conversations }
        }
        ToolbarItem(placement: .principal) {
            Image(.agentLogo)
                .resizable()
                .frame(width: 32, height: 32)
                .clipShape(.rect(cornerRadius: 9))
                .accessibilityHidden(true)
        }
        ToolbarItemGroup(placement: .topBarTrailing) {
            Button("New chat", systemImage: "square.and.pencil", action: store.startNew)
            Menu("More", systemImage: "ellipsis") {
                Button("Library", systemImage: "books.vertical") { page = .library }
                Button("Models", systemImage: "cpu") { page = .models }
                Button("Settings", systemImage: "gearshape") { page = .settings }
            }
        }
    }

    private func send() {
        guard models.choice != nil else {
            page = .models
            return
        }
        conversation.send(conversation.draft)
        conversation.draft = ""
        position.scrollTo(edge: .bottom)
    }

    /// Only the last question can be asked again.
    private func retry(for turn: ChatTurn) -> (() -> Void)? {
        guard turn.id == conversation.turns.last?.id else { return nil }
        return { conversation.retry() }
    }

    /// The first question, and one that comes a while after the answer before it, say when they were asked.
    private func startsAnotherTime(_ turn: ChatTurn) -> Bool {
        guard let index = conversation.turns.firstIndex(where: { $0.id == turn.id }), index > 0 else { return true }
        let before = conversation.turns[index - 1]
        return turn.askedAt.timeIntervalSince(before.endedAt ?? before.askedAt) > 15 * 60
    }
}

private struct TimeSeparator: View {
    let date: Date

    private var format: Date.FormatStyle {
        let time = Date.FormatStyle.dateTime.hour().minute()
        return Calendar.current.isDateInToday(date) ? time : time.day().month()
    }

    var body: some View {
        Text(date, format: format)
            .font(.caption)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity)
    }
}
