import HermesKit
import SwiftUI

/// Every conversation the agent keeps, the pinned ones first.
struct ConversationsScreen: View {
    @Environment(ConversationStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    @State private var isLoading = true
    @State private var problem: String?
    /// The one being renamed or deleted.
    @State private var chosen: ChatSession?
    @State private var isRenaming = false
    @State private var isDeleting = false
    @State private var title = ""

    var body: some View {
        NavigationStack {
            List(store.sessions) { session in
                Button {
                    store.open(session)
                    dismiss()
                } label: {
                    ConversationRow(session: session, isWorking: store.isWorking(session))
                }
                .contextMenu { actions(for: session) }
                .swipeActions {
                    Button("Delete", systemImage: "trash") { ask(about: session, $isDeleting) }.tint(Color(.danger))
                    pinButton(for: session)
                }
            }
            .overlay { if store.sessions.isEmpty { emptyList } }
            .navigationTitle("Conversations")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } }
                ToolbarItem(placement: .primaryAction) {
                    Button("New chat", systemImage: "square.and.pencil") {
                        store.startNew()
                        dismiss()
                    }
                }
            }
            .refreshable { await attempt(store.refresh) }
        }
        .task {
            await attempt(store.refresh)
            isLoading = false
        }
        .alert("Rename", isPresented: $isRenaming, presenting: chosen) { session in
            TextField("Title", text: $title)
            Button("Cancel", role: .cancel) {}
            Button("Save") { Task { await attempt { try await store.rename(session, to: title) } } }
        }
        .confirmationDialog(
            "Delete this conversation? This cannot be undone.", isPresented: $isDeleting, titleVisibility: .visible,
            presenting: chosen
        ) { session in
            Button("Delete", role: .destructive) { Task { await attempt { try await store.delete(session) } } }
        }
    }

    @ViewBuilder private var emptyList: some View {
        if let problem {
            ContentUnavailableView {
                Label("Could not load the conversations", systemImage: "exclamationmark.bubble")
            } description: {
                Text(verbatim: problem)
            } actions: {
                Button("Try again") { Task { await attempt(store.refresh) } }
            }
        } else if isLoading {
            ProgressView()
        } else {
            ContentUnavailableView("No conversations yet.", systemImage: "bubble.left.and.bubble.right")
        }
    }

    @ViewBuilder private func actions(for session: ChatSession) -> some View {
        pinButton(for: session)
        Button("Rename", systemImage: "pencil") {
            title = session.title
            ask(about: session, $isRenaming)
        }
        Button("Delete", systemImage: "trash", role: .destructive) { ask(about: session, $isDeleting) }
    }

    private func pinButton(for session: ChatSession) -> some View {
        Button(session.pinned ? "Unpin" : "Pin", systemImage: session.pinned ? "pin.slash" : "pin") {
            Task { await attempt { try await store.setPinned(!session.pinned, session) } }
        }
    }

    private func ask(about session: ChatSession, _ question: Binding<Bool>) {
        chosen = session
        question.wrappedValue = true
    }

    private func attempt(_ work: () async throws -> Void) async {
        do {
            try await work()
            problem = nil
        } catch {
            problem = error.localizedDescription
        }
    }
}

private struct ConversationRow: View {
    let session: ChatSession
    let isWorking: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 8) {
                Text(verbatim: session.title.isEmpty ? session.preview : session.title)
                    .lineLimit(2)
                Spacer()
                if isWorking { ProgressView().controlSize(.small) }
                if session.pinned {
                    Image(systemName: "pin.fill").font(.caption).foregroundStyle(.secondary).accessibilityLabel("Pinned")
                }
            }
            if !session.title.isEmpty, !session.preview.isEmpty {
                Text(verbatim: session.preview).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
            }
            HStack(spacing: 4) {
                if let seconds = session.lastActive {
                    Text(Date(timeIntervalSince1970: seconds), format: .relative(presentation: .named))
                    Text(verbatim: "·")
                }
                Text("\(session.messageCount) messages")
            }
            .font(.caption)
            .foregroundStyle(.secondary)
        }
        .foregroundStyle(.primary)
        .frame(minHeight: 44)
    }
}
