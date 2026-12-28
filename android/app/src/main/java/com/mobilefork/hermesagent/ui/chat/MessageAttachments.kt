package com.mobilefork.hermesagent.ui.chat

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.mobilefork.hermesagent.library.PageMarkdown
import com.mobilefork.hermesagent.library.fileNameOf
import com.mobilefork.hermesagent.library.isNote
import com.mobilefork.hermesagent.library.pageBlocks
import com.mobilefork.hermesagent.ui.i18n.ChatStrings
import java.io.File

/** What is switched on for the next message, as the message box names it. */
internal fun optionBadges(options: ChatOptions, words: ChatStrings): List<String> = buildList {
    if (options.research) add(words.researchTitle)
    if (options.thinkingLevel > 0) add("${words.thinkingTitle}: ${words.thinkingLevels.getOrElse(options.thinkingLevel) { "" }}")
}

/** What came of a picked file: what goes with the message, or why nothing does. */
internal class PickedFile(val attachments: List<ChatAttachment>, val problem: String = "")

internal fun List<ChatAttachment>.withPicked(picked: List<ChatAttachment>) = this + picked.filter { new -> none { it.uri == new.uri } }

internal fun pickedImage(context: Context, uriString: String): ChatAttachment {
    val details = attachmentDetails(context, Uri.parse(uriString))
    return ChatAttachment(uriString, details.displayName, details.mimeType, details.sizeBytes)
}

/** A file the person picked: images go as pictures, readable text goes into the message, a PDF as its first pages. */
internal fun pickedFile(context: Application, uriString: String, words: ChatStrings): PickedFile {
    val uri = Uri.parse(uriString)
    val details = attachmentDetails(context, uri)
    val name = details.displayName
    return when {
        isImageAttachment(details.mimeType, name) -> PickedFile(listOf(pickedImage(context, uriString)))
        details.sizeBytes > MAX_TEXT_ATTACHMENT_BYTES -> PickedFile(emptyList(), words.fileTooBig)
        isReadableTextAttachment(details.mimeType, name) ->
            PickedFile(listOf(ChatAttachment(uriString, name, details.mimeType.ifBlank { "text/plain" }, details.sizeBytes)))
        isPdfAttachment(details.mimeType, name) -> {
            // A PDF is shown to the model as its first pages, drawn as pictures.
            val pages = renderPdfPages(context, uri).map { pickedImage(context, Uri.fromFile(it).toString()) }
            PickedFile(pages, if (pages.isEmpty()) words.fileUnsupported else "")
        }
        else -> PickedFile(emptyList(), words.fileUnsupported)
    }
}

private data class AttachmentDetails(
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
)

private fun attachmentDetails(context: Context, uri: Uri): AttachmentDetails {
    var displayName = uri.lastPathSegment ?: "image"
    var sizeBytes = 0L
    if (uri.scheme == "file") {
        uri.path?.let(::File)?.let { file ->
            displayName = file.name.ifBlank { displayName }
            sizeBytes = file.length().coerceAtLeast(0L)
        }
    }
    runCatching { context.contentResolver.query(uri, null, null, null, null) }.getOrNull()?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
            if (nameIndex >= 0) {
                displayName = cursor.getString(nameIndex) ?: displayName
            }
            if (sizeIndex >= 0) {
                sizeBytes = cursor.getLong(sizeIndex).coerceAtLeast(0L)
            }
        }
    }
    val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().ifBlank {
        when (displayName.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/*"
        }
    }
    return AttachmentDetails(displayName = displayName, mimeType = mimeType, sizeBytes = sizeBytes)
}

/** A picture as a model takes it: its bytes, inside the message. */
internal fun attachmentDataUrl(context: Context, attachment: ChatAttachment): String {
    val uri = Uri.parse(attachment.uri)
    val mimeType = attachment.mimeType.ifBlank {
        context.contentResolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
    }
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IllegalArgumentException("Unable to read ${attachment.displayName}")
    require(bytes.isNotEmpty()) { "Selected image ${attachment.displayName} is empty" }
    return "data:$mimeType;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
}

/** What the library offers to attach to a message. */
internal fun libraryPicksFor(context: Context): List<LibraryPick> = runCatching {
    com.mobilefork.hermesagent.ui.brain.BrainDataStore.library(context).mapNotNull { item ->
        val title = item.title.ifBlank { item.originalFileName }.ifBlank { return@mapNotNull null }
        // A page of the library has a text file too, but it is attached as the page it is.
        val file = item.filePath.takeIf { it.isNotBlank() && !item.isNote }
        when {
            file != null && isImageAttachment(item.mimeType, file) -> LibraryPick(item.id, title, LibraryPickKind.Image)
            file != null -> LibraryPick(item.id, title, LibraryPickKind.Document)
            item.fullContent.isNotBlank() || item.blocks.isNotEmpty() -> LibraryPick(item.id, title, LibraryPickKind.Note)
            else -> null
        }
    }
}.getOrDefault(emptyList())

/** The address to attach for a library item: a note becomes a small text file, a file is used as it is. */
internal fun attachLibraryPick(context: Context, pick: LibraryPick): String? = runCatching {
    val item = com.mobilefork.hermesagent.ui.brain.BrainDataStore.library(context).firstOrNull { it.id == pick.id } ?: return@runCatching null
    val path = item.filePath.takeIf { it.isNotBlank() && !item.isNote }
    if (path != null) {
        Uri.fromFile(File(path)).toString()
    } else {
        val directory = File(context.cacheDir, "hermes-library").apply { mkdirs() }
        val file = File(directory, fileNameOf(item.title) + ".md")
        file.writeText("# ${item.title}\n\n${PageMarkdown.write(item.pageBlocks())}")
        Uri.fromFile(file).toString()
    }
}.getOrNull()
