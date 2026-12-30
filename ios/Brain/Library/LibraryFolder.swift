import Foundation

/// A file or folder in the Library.
struct LibraryItem: Hashable, Identifiable {
    var url: URL
    var isFolder: Bool
    var changedAt: Date

    var id: URL { url }
    var name: String { url.lastPathComponent }
    /// A page drawn as Markdown.
    var isPage: Bool { ["md", "markdown"].contains(url.pathExtension.lowercased()) }
}

/// The files the agent keeps for the person: the app's Documents, which the Files app shows as "Brain".
enum LibraryFolder {
    /// The test scheme names a folder of its own, so that tests never touch the person's.
    static var root: URL {
        URL.documentsDirectory.appending(
            path: ProcessInfo.processInfo.environment["AGENT_FOLDER"] ?? "", directoryHint: .isDirectory)
    }

    /// Folders first, each by name.
    static func items(in folder: URL) throws -> [LibraryItem] {
        let keys: Set<URLResourceKey> = [.isDirectoryKey, .contentModificationDateKey]
        return try FileManager.default
            .contentsOfDirectory(at: folder, includingPropertiesForKeys: Array(keys), options: .skipsHiddenFiles)
            .map { url in
                let values = try url.resourceValues(forKeys: keys)
                return LibraryItem(
                    url: url, isFolder: values.isDirectory ?? false, changedAt: values.contentModificationDate ?? .distantPast)
            }
            .sorted { one, other in
                one.isFolder != other.isFolder
                    ? one.isFolder : one.name.localizedStandardCompare(other.name) == .orderedAscending
            }
    }

    /// nil for a file that is not text.
    static func text(of item: LibraryItem) throws -> String? {
        String(data: try Data(contentsOf: item.url), encoding: .utf8)
    }

    static func save(_ text: String, to item: LibraryItem) throws {
        try Data(text.utf8).write(to: item.url, options: .atomic)
    }

    static func delete(_ item: LibraryItem) throws {
        try FileManager.default.removeItem(at: item.url)
    }
}
