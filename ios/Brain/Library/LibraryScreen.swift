import QuickLook
import SwiftUI

/// The files the agent and the person share.
struct LibraryScreen: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            LibraryFolderList(folder: LibraryFolder.root)
                .navigationTitle("Library")
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
                .navigationDestination(for: LibraryItem.self) { item in
                    if item.isFolder {
                        LibraryFolderList(folder: item.url).navigationTitle(item.name)
                    } else {
                        PageScreen(item: item)
                    }
                }
        }
    }
}

private struct LibraryFolderList: View {
    let folder: URL
    @State private var items: [LibraryItem] = []
    @State private var problem: String?
    @State private var toDelete: LibraryItem?
    @State private var isDeleting = false

    var body: some View {
        List(items) { item in
            NavigationLink(value: item) { LibraryRow(item: item) }
                .swipeActions {
                    Button("Delete", systemImage: "trash") {
                        toDelete = item
                        isDeleting = true
                    }
                    .tint(Color(.danger))
                }
        }
        .overlay { if items.isEmpty { emptyList } }
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { load() }
        .onAppear(perform: load)
        .confirmationDialog(
            "Delete this from the Library? This cannot be undone.", isPresented: $isDeleting, titleVisibility: .visible,
            presenting: toDelete
        ) { item in
            Button("Delete", role: .destructive) {
                attempt { try LibraryFolder.delete(item) }
            }
        } message: { item in
            Text(verbatim: item.name)
        }
    }

    @ViewBuilder private var emptyList: some View {
        if let problem {
            ContentUnavailableView {
                Label("Could not open this folder", systemImage: "exclamationmark.triangle")
            } description: {
                Text(verbatim: problem)
            }
        } else {
            ContentUnavailableView {
                Label("Nothing here yet", systemImage: "books.vertical")
            } description: {
                Text("Ask the agent to write something down, or put files in the Brain folder of the Files app.")
            }
        }
    }

    private func load() { attempt {} }

    private func attempt(_ change: () throws -> Void) {
        do {
            try change()
            items = try LibraryFolder.items(in: folder)
            problem = nil
        } catch {
            problem = error.localizedDescription
        }
    }
}

private struct LibraryRow: View {
    let item: LibraryItem

    var body: some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: item.isPage ? item.url.deletingPathExtension().lastPathComponent : item.name)
                    .lineLimit(2)
                if !item.isFolder {
                    Text(item.changedAt, format: .relative(presentation: .named))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
        } icon: {
            Image(systemName: item.isFolder ? "folder" : item.isPage ? "doc.text" : "doc")
        }
        .frame(minHeight: 44)
    }
}

/// A page to read, change and share. A file that is not text opens in the system's own viewer.
struct PageScreen: View {
    let item: LibraryItem
    @State private var text: String?
    @State private var draft = ""
    @State private var isEditing = false
    @State private var problem: String?
    @State private var viewed: URL?

    var body: some View {
        content
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .navigationTitle(item.isPage ? item.url.deletingPathExtension().lastPathComponent : item.name)
            .navigationBarTitleDisplayMode(.inline)
            .navigationBarBackButtonHidden(isEditing)
            .toolbar { toolbar }
            .quickLookPreview($viewed)
            .onAppear(perform: load)
    }

    @ViewBuilder private var content: some View {
        if let problem {
            ContentUnavailableView {
                Label("This did not work", systemImage: "exclamationmark.triangle")
            } description: {
                Text(verbatim: problem)
            } actions: {
                Button("Try again") { isEditing ? save() : load() }
            }
        } else if isEditing {
            TextEditor(text: $draft).font(.body.monospaced()).padding(.horizontal, 12)
        } else if let text {
            ScrollView {
                Group {
                    if item.isPage { ReplyText(text: text) } else { Text(verbatim: text).textSelection(.enabled) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(20)
            }
        } else {
            Button("Open", systemImage: "eye") { viewed = item.url }.buttonStyle(.bordered)
        }
    }

    @ToolbarContentBuilder private var toolbar: some ToolbarContent {
        if isEditing {
            ToolbarItem(placement: .cancellationAction) {
                Button("Cancel") {
                    isEditing = false
                    problem = nil
                }
            }
            ToolbarItem(placement: .confirmationAction) { Button("Save", action: save) }
        } else {
            ToolbarItemGroup(placement: .topBarTrailing) {
                ShareLink(item: item.url)
                if let text {
                    Button("Edit") {
                        draft = text
                        isEditing = true
                    }
                }
            }
        }
    }

    private func load() {
        guard !isEditing else { return }
        attempt { text = try LibraryFolder.text(of: item) }
    }

    private func save() {
        attempt {
            try LibraryFolder.save(draft, to: item)
            text = draft
            isEditing = false
        }
    }

    private func attempt(_ work: () throws -> Void) {
        do {
            try work()
            problem = nil
        } catch {
            problem = error.localizedDescription
        }
    }
}
