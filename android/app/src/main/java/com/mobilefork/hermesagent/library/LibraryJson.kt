package com.mobilefork.hermesagent.library

import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType
import org.json.JSONArray
import org.json.JSONObject

/** A page or file of the library as it is kept on the phone. What is empty is left out. */
internal object LibraryJson {
    fun write(item: LibraryItem): JSONObject = JSONObject().put("id", item.id).put("title", item.title).put("category", item.category).put("created", item.dateAdded).apply {
        text("text", item.fullContent)
        text("snippet", item.snippet)
        text("icon", item.iconEmoji)
        text("cover", item.customCoverUri)
        text("address", item.mediaUrl)
        text("parent", item.parentId)
        text("section", item.section)
        text("file", item.filePath)
        text("file_name", item.originalFileName)
        text("extension", item.fileExtension)
        text("mime", item.mimeType)
        text("summary", item.summary)
        if (item.fileSize > 0) put("size", item.fileSize)
        if (item.lastModified > 0) put("edited", item.lastModified)
        if (item.coverGradientIndex > 0) put("cover_color", item.coverGradientIndex)
        if (item.isFavorite) put("favorite", true)
        if (item.tags.isNotEmpty()) put("tags", JSONArray(item.tags))
        if (item.blocks.isNotEmpty()) put("blocks", JSONArray(item.blocks.map(::write)))
    }

    fun readItem(json: JSONObject): LibraryItem? {
        val id = json.optString("id").ifBlank { return null }
        return LibraryItem(
            id = id,
            title = json.optString("title"),
            category = json.optString("category").ifBlank { Shelf.Notes.category },
            fullContent = json.optString("text"),
            snippet = json.optString("snippet"),
            dateAdded = json.optLong("created"),
            lastModified = json.optLong("edited"),
            iconEmoji = json.optString("icon"),
            customCoverUri = json.optString("cover").ifBlank { null },
            coverGradientIndex = json.optInt("cover_color"),
            mediaUrl = json.optString("address").ifBlank { null },
            parentId = json.optString("parent").ifBlank { null },
            section = json.optString("section").ifBlank { "Privat" },
            isFavorite = json.optBoolean("favorite"),
            isRecent = true,
            filePath = json.optString("file"),
            originalFileName = json.optString("file_name"),
            fileExtension = json.optString("extension"),
            mimeType = json.optString("mime"),
            fileSize = json.optLong("size"),
            summary = json.optString("summary"),
            tags = json.optJSONArray("tags").texts(),
            blocks = blocks(json.optJSONArray("blocks")),
        )
    }

    private fun write(block: NotionBlock): JSONObject = JSONObject().put("id", block.id).put("type", block.type.settled.name).apply {
        text("text", block.content)
        text("page", block.subPageId)
        text("address", block.mediaUrl)
        text("kind", block.language)
        text("code", block.codeLanguage)
        if (block.type == NotionBlockType.CALLOUT) text("sign", block.calloutEmoji)
        if (block.isChecked) put("done", true)
        if (block.type == NotionBlockType.TOGGLE) put("open", block.isExpanded)
        if (block.coverGradientIndex > 0) put("level", block.coverGradientIndex)
        if (block.tableRows.isNotEmpty()) put("rows", JSONArray(block.tableRows.map { JSONArray(it) }))
        if (block.subPageBlocks.isNotEmpty()) put("inside", JSONArray(block.subPageBlocks.map(::write)))
    }

    private fun blocks(list: JSONArray?): List<NotionBlock> = (0 until (list?.length() ?: 0)).mapNotNull { index ->
        val json = list!!.optJSONObject(index) ?: return@mapNotNull null
        // A kind this version does not know still shows its words.
        val type = runCatching { NotionBlockType.valueOf(json.optString("type")) }.getOrDefault(NotionBlockType.PARAGRAPH)
        val bare = NotionBlock(type = type)
        NotionBlock(
            id = json.optString("id"),
            type = type,
            content = json.optString("text"),
            isChecked = json.optBoolean("done"),
            isExpanded = json.optBoolean("open", bare.isExpanded),
            language = json.optString("kind").ifBlank { null },
            codeLanguage = json.optString("code").ifBlank { null },
            calloutEmoji = json.optString("sign").ifBlank { bare.calloutEmoji },
            mediaUrl = json.optString("address").ifBlank { null },
            coverGradientIndex = json.optInt("level"),
            subPageId = json.optString("page").ifBlank { null },
            subPageBlocks = blocks(json.optJSONArray("inside")),
            tableRows = json.optJSONArray("rows").let { rows -> (0 until (rows?.length() ?: 0)).map { rows!!.optJSONArray(it).texts() } },
        )
    }

    private fun JSONObject.text(name: String, value: String?) {
        if (!value.isNullOrEmpty()) put(name, value)
    }

    private fun JSONArray?.texts(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }
}
