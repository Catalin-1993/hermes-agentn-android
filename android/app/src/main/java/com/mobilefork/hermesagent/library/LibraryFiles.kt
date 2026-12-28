package com.mobilefork.hermesagent.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.data.model.LibraryItem
import java.io.File
import java.util.Locale

/** The files of the library: how they come in, are shown to other apps, and leave. */
internal object LibraryFiles {
    /** Copies a file into the app, so it stays in the library when the first one is gone. */
    fun bringIn(context: Context, uri: Uri, now: Long = System.currentTimeMillis()): LibraryItem? = runCatching {
        val name = nameOf(context, uri)
        val mime = mimeOf(context, uri, name)
        val extension = name.substringAfterLast('.', "").lowercase().ifBlank { MimeTypeMap.getSingleton().getExtensionFromMimeType(mime).orEmpty() }
        val file = freeName(File(context.filesDir, "library_imports").apply { mkdirs() }, fileNameOf(name.substringBeforeLast('.')), extension)
        if (!copy(context, uri, file)) return null
        val shelf = when {
            mime.startsWith("image/") -> Shelf.Images
            mime.startsWith("video/") -> Shelf.Videos
            else -> Shelf.Documents
        }
        LibraryItem(
            id = newItemId(), title = name.substringBeforeLast('.').ifBlank { name }, category = shelf.category, dateAdded = now, lastModified = now, isRecent = true, section = "Privat", iconEmoji = "",
            filePath = file.absolutePath, originalFileName = name, fileExtension = extension, mimeType = mime, fileSize = file.length(),
            // The words are kept with the file, so that a search finds it by what stands in it.
            fullContent = if (shelf == Shelf.Documents) DocumentText.of(file, mime).take(MAX_WORDS) else "",
        )
    }.getOrNull()

    /** Copies a picture for use inside a page, and answers with its address. */
    fun keepPicture(context: Context, uri: Uri): String? = runCatching {
        val name = nameOf(context, uri)
        val extension = name.substringAfterLast('.', "").lowercase().ifBlank { MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeOf(context, uri, name)) ?: "jpg" }
        val file = freeName(File(context.filesDir, "library_imports/pages").apply { mkdirs() }, fileNameOf(name.substringBeforeLast('.')), extension)
        file.absolutePath.takeIf { copy(context, uri, file) }
    }.getOrNull()

    private fun copy(context: Context, uri: Uri, file: File): Boolean {
        val input = if (uri.scheme == "file") File(uri.path!!).inputStream() else context.contentResolver.openInputStream(uri)
        input?.use { from -> file.outputStream().use { from.copyTo(it) } } ?: return false
        return true
    }

    private fun nameOf(context: Context, uri: Uri): String {
        val told = if (uri.scheme == "content") runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() else null
        return told?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "file"
    }

    private fun mimeOf(context: Context, uri: Uri, name: String): String {
        val told = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
        return told ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
    }

    /** An address other apps may read the file from. */
    fun address(context: Context, file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)

    private fun mimeFor(item: LibraryItem, file: File): String =
        item.mimeType.ifBlank { MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*" }

    /** Opens the file in the app the phone has for it; false when there is none. */
    fun openElsewhere(context: Context, item: LibraryItem): Boolean = runCatching {
        val file = item.file() ?: return false
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(address(context, file), mimeFor(item, file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    fun share(context: Context, item: LibraryItem): Boolean = runCatching {
        val file = item.file() ?: return false
        send(context, file, mimeFor(item, file))
    }.getOrDefault(false)

    /** The page as a Markdown file named after it. */
    fun sharePage(context: Context, page: LibraryItem): Boolean = runCatching {
        val file = File(File(context.cacheDir, "shared").apply { mkdirs() }, fileNameOf(page.title) + ".md")
        file.writeText("# ${page.title}\n\n${PageMarkdown.write(page.pageBlocks())}\n")
        send(context, file, "text/markdown")
    }.getOrDefault(false)

    fun shareWords(context: Context, page: LibraryItem): Boolean = runCatching {
        val words = "${page.title}\n\n${PageMarkdown.plain(page.pageBlocks())}"
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    private fun send(context: Context, file: File, mime: String): Boolean {
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, address(context, file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    fun size(bytes: Long): String = when {
        bytes >= 1_000_000_000 -> String.format(Locale.ENGLISH, "%.1f GB", bytes / 1e9)
        bytes >= 1_000_000 -> String.format(Locale.ENGLISH, "%.1f MB", bytes / 1e6)
        bytes >= 1_000 -> "${(bytes + 500) / 1000} KB"
        else -> "$bytes B"
    }

    private const val MAX_WORDS = 200_000
}
