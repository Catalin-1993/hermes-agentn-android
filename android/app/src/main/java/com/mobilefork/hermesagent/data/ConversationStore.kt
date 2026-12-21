package com.mobilefork.hermesagent.data

import com.mobilefork.hermesagent.ui.chat.rich.textWithoutRichBlocks
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class StoredConversationMessage(
    val id: String,
    val role: String,
    val content: String,
    val createdAtEpochMs: Long,
    val attachments: List<StoredConversationAttachment> = emptyList(),
    /** Who wrote it, beyond the role: "agent" with the agent's id. Older messages have neither. */
    val senderKind: String = "",
    val senderId: String = "",
    val reaction: String = "",
)

data class StoredConversationAttachment(
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long = 0L,
)

data class StoredConversation(
    val sessionId: String,
    val title: String,
    val updatedAtEpochMs: Long,
    val messages: List<StoredConversationMessage>,
    val titleSource: ConversationTitleSource = ConversationTitleSource.AUTOMATIC,
    /** The agents in this conversation. Empty, as in every older one, means the main agent. */
    val agentIds: List<String> = emptyList(),
    /** A group keeps one lasting conversation, unlike a chat with a single agent. */
    val isGroup: Boolean = false,
    val groupAvatarPath: String = "",
    /** A member wrote @user and is waiting for the person. */
    val needsUser: Boolean = false,
    /** Kept at the top of the side menu. */
    val pinned: Boolean = false,
    /**
     * The id the agent's own transcript of this conversation has, once it is no longer [sessionId]: what the
     * person edited, regenerated or branched must not be answered from the transcript as it was before.
     */
    val transcriptId: String = "",
    /** True until the agent answered once under [transcriptId]; until then it needs the messages sent along. */
    val transcriptIsNew: Boolean = false,
) {
    val agentSessionId: String
        get() = transcriptId.ifBlank { sessionId }

    val primaryAgentId: String
        get() = agentIds.firstOrNull() ?: AgentProfile.MAIN_ID

    val isDefaultTitle: Boolean
        get() = titleSource == ConversationTitleSource.AUTOMATIC && title == ConversationTitles.DEFAULT
}

data class ConversationSummary(
    val sessionId: String,
    val title: String,
    val preview: String,
    val updatedAtEpochMs: Long,
    val messageCount: Int,
    val isDefaultTitle: Boolean = false,
    val primaryAgentId: String = AgentProfile.MAIN_ID,
    val isGroup: Boolean = false,
    val agentIds: List<String> = emptyList(),
    val groupAvatarPath: String = "",
    val needsUser: Boolean = false,
    val pinned: Boolean = false,
)

class ConversationStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    @Volatile
    private var cachedConversations: List<StoredConversation>? = null

    @Synchronized
    fun currentSessionId(): String = ensureCurrentConversation().sessionId

    @Synchronized
    fun currentConversation(): StoredConversation = ensureCurrentConversation()

    @Synchronized
    fun currentConversationMessages(): List<StoredConversationMessage> = ensureCurrentConversation().messages

    @Synchronized
    fun listConversationSummaries(): List<ConversationSummary> {
        return readConversations()
            .map { conversation ->
                ConversationSummary(
                    sessionId = conversation.sessionId,
                    title = conversation.title,
                    preview = conversation.messages.lastOrNull()?.content.orEmpty().let { last ->
                        // A drawn block is no use as a line of text in a list.
                        textWithoutRichBlocks(last).ifBlank { if (last.isBlank()) "" else "▦" }
                    },
                    updatedAtEpochMs = conversation.updatedAtEpochMs,
                    messageCount = conversation.messages.size,
                    isDefaultTitle = conversation.isDefaultTitle,
                    primaryAgentId = conversation.primaryAgentId,
                    isGroup = conversation.isGroup,
                    agentIds = conversation.agentIds,
                    groupAvatarPath = conversation.groupAvatarPath,
                    needsUser = conversation.needsUser,
                    pinned = conversation.pinned,
                )
            }
            .sortedByDescending { it.updatedAtEpochMs }
    }

    @Synchronized
    fun loadConversation(sessionId: String): StoredConversation? {
        return readConversations().firstOrNull { it.sessionId == sessionId }
    }

    @Synchronized
    fun switchConversation(sessionId: String): StoredConversation? {
        val conversation = loadConversation(sessionId) ?: return null
        preferences.edit().putString(KEY_SESSION_ID, sessionId).apply()
        return conversation
    }

    @Synchronized
    fun latestConversationForAgent(agentId: String): StoredConversation? =
        readConversations().filter { !it.isGroup && it.primaryAgentId == agentId }.maxByOrNull { it.updatedAtEpochMs }

    @Synchronized
    fun createGroupConversation(name: String, agentIds: List<String>, avatarPath: String = ""): StoredConversation {
        val conversation = StoredConversation(
            sessionId = UUID.randomUUID().toString(),
            title = ConversationTitles.normalize(name).ifBlank { DEFAULT_TITLE },
            updatedAtEpochMs = System.currentTimeMillis(),
            messages = emptyList(),
            titleSource = ConversationTitleSource.MANUAL,
            agentIds = agentIds,
            isGroup = true,
            groupAvatarPath = avatarPath,
        )
        writeConversations((readConversations() + conversation).sortedByDescending { it.updatedAtEpochMs })
        preferences.edit().putString(KEY_SESSION_ID, conversation.sessionId).apply()
        return conversation
    }

    @Synchronized
    fun updateGroupConversation(sessionId: String, name: String, agentIds: List<String>, avatarPath: String): Boolean {
        val conversation = loadConversation(sessionId)?.takeIf { it.isGroup } ?: return false
        replaceConversation(
            conversation.copy(
                title = ConversationTitles.normalize(name).ifBlank { conversation.title },
                titleSource = ConversationTitleSource.MANUAL,
                agentIds = agentIds,
                groupAvatarPath = avatarPath,
            ),
        )
        return true
    }

    @Synchronized
    fun setNeedsUser(sessionId: String, needsUser: Boolean) {
        val conversation = loadConversation(sessionId) ?: return
        if (conversation.needsUser != needsUser) replaceConversation(conversation.copy(needsUser = needsUser))
    }

    /** Takes out one message: a member's placeholder that ended in silence or failure. */
    @Synchronized
    fun removeMessage(sessionId: String, messageId: String) {
        val conversation = loadConversation(sessionId) ?: return
        replaceConversation(conversation.copy(messages = conversation.messages.filterNot { it.id == messageId }))
    }

    /** Empties a group's conversation. The group itself stays. */
    @Synchronized
    fun clearGroupMessages(sessionId: String): StoredConversation? {
        val conversation = loadConversation(sessionId)?.takeIf { it.isGroup } ?: return null
        val cleared = conversation.copy(messages = emptyList(), needsUser = false)
        replaceConversation(cleared)
        return cleared
    }

    @Synchronized
    fun setPinned(sessionId: String, pinned: Boolean) {
        loadConversation(sessionId)?.let { replaceConversation(it.copy(pinned = pinned)) }
    }

    /** From here on the agent reads this conversation as it is now, not as it remembers it. */
    @Synchronized
    fun startNewTranscript(sessionId: String) {
        loadConversation(sessionId)?.let {
            replaceConversation(it.copy(transcriptId = UUID.randomUUID().toString(), transcriptIsNew = true))
        }
    }

    @Synchronized
    fun markTranscriptKnown(sessionId: String) {
        loadConversation(sessionId)?.takeIf { it.transcriptIsNew }?.let { replaceConversation(it.copy(transcriptIsNew = false)) }
    }

    /** Takes out [messageId] and everything after it. Returns what the conversation was before. */
    @Synchronized
    fun truncateFrom(sessionId: String, messageId: String): StoredConversation? {
        val conversation = loadConversation(sessionId) ?: return null
        val index = conversation.messages.indexOfFirst { it.id == messageId }
        if (index < 0) return null
        replaceConversation(conversation.copy(messages = conversation.messages.take(index)))
        return conversation
    }

    @Synchronized
    fun restore(conversation: StoredConversation) = replaceConversation(conversation)

    /**
     * A new conversation with the same agent and the messages of [sessionId] up to [lastMessageId], or all of
     * them when it is null. It becomes the current one; the original stays as it is.
     */
    @Synchronized
    fun branchConversation(sessionId: String, lastMessageId: String?, title: String): StoredConversation? {
        val source = loadConversation(sessionId)?.takeUnless { it.isGroup } ?: return null
        val end = if (lastMessageId == null) source.messages.size else source.messages.indexOfFirst { it.id == lastMessageId } + 1
        if (end <= 0) return null
        val branch = createNewConversation(title, source.agentIds)
        val filled = branch.copy(
            messages = source.messages.take(end).map { it.copy(id = UUID.randomUUID().toString()) },
            transcriptIsNew = true,
        )
        replaceConversation(filled)
        return filled
    }

    @Synchronized
    fun createNewConversation(
        title: String = DEFAULT_TITLE,
        agentIds: List<String> = emptyList(),
    ): StoredConversation {
        val now = System.currentTimeMillis()
        val conversation = StoredConversation(
            sessionId = UUID.randomUUID().toString(),
            title = ConversationTitles.normalize(title).ifBlank { DEFAULT_TITLE },
            updatedAtEpochMs = now,
            messages = emptyList(),
            titleSource = if (title.isBlank() || title == DEFAULT_TITLE) ConversationTitleSource.AUTOMATIC
                else ConversationTitleSource.MANUAL,
            agentIds = agentIds.filterNot { it == AgentProfile.MAIN_ID && agentIds.size == 1 },
        )
        val updated = (readConversations() + conversation).sortedByDescending { it.updatedAtEpochMs }
        writeConversations(updated)
        preferences.edit().putString(KEY_SESSION_ID, conversation.sessionId).apply()
        return conversation
    }

    /**
     * A routine's result, written into its own conversation: made on the first result (without switching the chat
     * to it), and continued by every later one when the routine keeps the same conversation.
     */
    @Synchronized
    fun receiveAutomationResult(sessionId: String, title: String, agentId: String, messages: List<StoredConversationMessage>) {
        if (readConversations().none { it.sessionId == sessionId }) {
            val now = System.currentTimeMillis()
            val conversation = StoredConversation(
                sessionId = sessionId,
                title = ConversationTitles.normalize(title).ifBlank { DEFAULT_TITLE },
                updatedAtEpochMs = now,
                messages = emptyList(),
                titleSource = ConversationTitleSource.MANUAL,
                agentIds = if (agentId == AgentProfile.MAIN_ID) emptyList() else listOf(agentId),
            )
            writeConversations((readConversations() + conversation).sortedByDescending { it.updatedAtEpochMs })
        }
        upsertMessages(sessionId, messages)
    }

    @Synchronized
    fun upsertMessage(sessionId: String, message: StoredConversationMessage) {
        upsertMessages(sessionId, listOf(message))
    }

    /** Persist one logical message batch with one read-modify-write and one serialization. */
    @Synchronized
    fun upsertMessages(sessionId: String, messages: List<StoredConversationMessage>) {
        if (messages.isEmpty()) return
        val conversations = readConversations().toMutableList()
        val index = conversations.indexOfFirst { it.sessionId == sessionId }
        // Only creation/switch actions own session selection. Late callbacks cannot recreate a deleted chat.
        if (index < 0) return
        val base = conversations[index]
        val updatedMessages = base.messages.toMutableList()
        messages.forEach { message ->
            val existingIndex = updatedMessages.indexOfFirst { it.id == message.id }
            if (existingIndex >= 0) {
                updatedMessages[existingIndex] = message
            } else {
                updatedMessages += message
            }
        }
        val updatedConversation = base.copy(
            title = deriveTitle(base, updatedMessages),
            updatedAtEpochMs = maxOf(
                base.updatedAtEpochMs,
                messages.maxOf { message -> message.createdAtEpochMs },
                System.currentTimeMillis(),
            ),
            messages = updatedMessages,
        )
        conversations[index] = updatedConversation
        writeConversations(conversations.sortedByDescending { it.updatedAtEpochMs })
    }

    @Synchronized
    fun insertMessageBefore(sessionId: String, beforeMessageId: String, message: StoredConversationMessage) {
        val conversation = loadConversation(sessionId) ?: return
        if (conversation.messages.any { it.id == message.id }) return
        val beforeIndex = conversation.messages.indexOfFirst { it.id == beforeMessageId }
        val updatedMessages = conversation.messages.toMutableList().apply {
            if (beforeIndex >= 0) add(beforeIndex, message) else add(message)
        }
        replaceConversation(
            conversation.copy(
                title = deriveTitle(conversation, updatedMessages),
                updatedAtEpochMs = System.currentTimeMillis(),
                messages = updatedMessages,
            ),
        )
    }

    @Synchronized
    fun setReaction(sessionId: String, messageId: String, emoji: String) {
        val conversation = loadConversation(sessionId) ?: return
        replaceConversation(
            conversation.copy(
                messages = conversation.messages.map { if (it.id == messageId) it.copy(reaction = emoji) else it },
            ),
        )
    }

    @Synchronized
    fun updateMessageContent(sessionId: String, messageId: String, newContent: String) {
        val conversation = loadConversation(sessionId) ?: return
        val updatedMessages = conversation.messages.map { message ->
            if (message.id == messageId) message.copy(content = newContent) else message
        }
        replaceConversation(
            conversation.copy(
                title = deriveTitle(conversation, updatedMessages),
                updatedAtEpochMs = System.currentTimeMillis(),
                messages = updatedMessages,
            )
        )
    }

    /**
     * Finalize an in-flight assistant placeholder without overwriting a reply which won a race
     * with Stop or failure handling.
     */
    @Synchronized
    fun updateBlankMessageContent(
        sessionId: String,
        messageId: String,
        newContent: String,
    ): Boolean {
        require(newContent.isNotBlank()) { "Terminal placeholder content must not be blank" }
        val conversation = loadConversation(sessionId) ?: return false
        val targetIndex = conversation.messages.indexOfFirst { it.id == messageId }
        if (targetIndex < 0 || conversation.messages[targetIndex].content.isNotBlank()) return false
        val updatedMessages = conversation.messages.toMutableList().apply {
            this[targetIndex] = this[targetIndex].copy(content = newContent)
        }
        replaceConversation(
            conversation.copy(
                title = deriveTitle(conversation, updatedMessages),
                updatedAtEpochMs = System.currentTimeMillis(),
                messages = updatedMessages,
            ),
        )
        return true
    }

    @Synchronized
    fun clearCurrentConversation(): StoredConversation {
        val currentId = preferences.getString(KEY_SESSION_ID, null)
        if (currentId.isNullOrBlank()) {
            return createNewConversation()
        }
        return clearConversation(currentId)
    }

    @Synchronized
    fun clearConversation(sessionId: String): StoredConversation {
        val currentId = preferences.getString(KEY_SESSION_ID, null)
        val all = readConversations()
        val removed = all.firstOrNull { it.sessionId == sessionId }
        // A deleted group has no single agent to stay with, so the main agent takes over.
        val removedAgentIds = removed?.takeUnless { it.isGroup }?.agentIds.orEmpty()
        val removedAgentId = removedAgentIds.firstOrNull() ?: AgentProfile.MAIN_ID
        removed?.groupAvatarPath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
        val remaining = all.filterNot { it.sessionId == sessionId }
        writeConversations(remaining)
        // Never land in another agent's conversation: the next message would go to that agent.
        val next = (remaining.firstOrNull { it.sessionId == currentId }
            ?: remaining.firstOrNull { !it.isGroup && it.primaryAgentId == removedAgentId })?.let {
            preferences.edit().putString(KEY_SESSION_ID, it.sessionId).apply()
            it
        } ?: createNewConversation(agentIds = removedAgentIds)
        return next
    }

    @Synchronized
    fun renameConversation(sessionId: String, title: String): Boolean {
        val normalized = ConversationTitles.normalize(title)
        if (normalized.isBlank()) return false
        val conversation = loadConversation(sessionId) ?: return false
        replaceConversation(conversation.copy(title = normalized, titleSource = ConversationTitleSource.MANUAL))
        return true
    }

    @Synchronized
    fun regenerateConversationTitle(sessionId: String): Boolean {
        val conversation = loadConversation(sessionId) ?: return false
        replaceConversation(conversation.copy(
            title = ConversationTitles.regenerate(conversation.messages),
            titleSource = if (conversation.messages.none { it.role == "user" && it.content.isNotBlank() })
                ConversationTitleSource.AUTOMATIC else ConversationTitleSource.LOCAL_REGENERATED,
        ))
        return true
    }

    @Synchronized
    fun clearAll() {
        cachedConversations = null
        preferences.edit().remove(KEY_CONVERSATIONS).remove(KEY_SESSION_ID).apply()
    }

    @Synchronized
    fun clearSession() {
        preferences.edit().remove(KEY_SESSION_ID).apply()
    }

    /** In-memory content update for streaming; disk flush is caller's responsibility (throttled). */
    @Synchronized
    fun updateMessageContentInMemory(sessionId: String, messageId: String, newContent: String) {
        val conversations = readConversations().toMutableList()
        val index = conversations.indexOfFirst { it.sessionId == sessionId }
        if (index < 0) return
        val conversation = conversations[index]
        val updatedMessages = conversation.messages.map { message ->
            if (message.id == messageId) message.copy(content = newContent) else message
        }
        conversations[index] = conversation.copy(
            title = deriveTitle(conversation, updatedMessages),
            updatedAtEpochMs = System.currentTimeMillis(),
            messages = updatedMessages,
        )
        cachedConversations = conversations.sortedByDescending { it.updatedAtEpochMs }
    }

    @Synchronized
    fun flushCacheToDisk() {
        val snapshot = cachedConversations ?: return
        writeConversations(snapshot)
    }

    private fun ensureCurrentConversation(): StoredConversation {
        val conversations = readConversations()
        val currentId = preferences.getString(KEY_SESSION_ID, null)
        val current = conversations.firstOrNull { it.sessionId == currentId }
        if (current != null) {
            return current
        }
        if (conversations.isNotEmpty()) {
            val latest = conversations.maxByOrNull { it.updatedAtEpochMs } ?: conversations.first()
            preferences.edit().putString(KEY_SESSION_ID, latest.sessionId).apply()
            return latest
        }
        return createNewConversation()
    }

    private fun replaceConversation(updatedConversation: StoredConversation) {
        val conversations = readConversations().toMutableList()
        val index = conversations.indexOfFirst { it.sessionId == updatedConversation.sessionId }
        if (index < 0) return
        conversations[index] = updatedConversation
        writeConversations(conversations.sortedByDescending { it.updatedAtEpochMs })
    }

    private fun readConversations(): List<StoredConversation> {
        cachedConversations?.let { return it }
        val raw = preferences.getString(KEY_CONVERSATIONS, null).orEmpty()
        if (raw.isBlank()) {
            cachedConversations = emptyList()
            return emptyList()
        }
        val parsed = runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(item.toConversation())
                }
            }
        }.getOrDefault(emptyList())
        cachedConversations = parsed
        return parsed
    }

    private fun writeConversations(conversations: List<StoredConversation>) {
        cachedConversations = conversations
        val array = JSONArray()
        conversations.forEach { array.put(it.toJson()) }
        preferences.edit().putString(KEY_CONVERSATIONS, array.toString()).apply()
    }

    private fun deriveTitle(conversation: StoredConversation, messages: List<StoredConversationMessage>): String =
        if (conversation.titleSource == ConversationTitleSource.AUTOMATIC)
            ConversationTitles.automatic(conversation.title, messages) else conversation.title

    private fun StoredConversation.toJson(): JSONObject {
        return JSONObject().apply {
            put("sessionId", sessionId)
            put("title", title)
            put("titleSource", titleSource.persistedValue)
            put("updatedAtEpochMs", updatedAtEpochMs)
            if (agentIds.isNotEmpty()) put("agentIds", JSONArray(agentIds))
            if (isGroup) put("isGroup", true)
            if (groupAvatarPath.isNotBlank()) put("groupAvatarPath", groupAvatarPath)
            if (needsUser) put("needsUser", true)
            if (pinned) put("pinned", true)
            if (transcriptId.isNotBlank()) put("transcriptId", transcriptId)
            if (transcriptIsNew) put("transcriptIsNew", true)
            put(
                "messages",
                JSONArray().apply {
                    messages.forEach { message -> put(message.toJson()) }
                },
            )
        }
    }

    private fun JSONObject.toConversation(): StoredConversation {
        val messages = optJSONArray("messages")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(item.toMessage())
                }
            }
        }.orEmpty()
        return StoredConversation(
            sessionId = optString("sessionId", UUID.randomUUID().toString()),
            title = optString("title", DEFAULT_TITLE),
            updatedAtEpochMs = optLong("updatedAtEpochMs", System.currentTimeMillis()),
            messages = messages,
            titleSource = ConversationTitleSource.fromPersistedValue(optString("titleSource")),
            agentIds = optJSONArray("agentIds")?.let { array ->
                List(array.length()) { index -> array.optString(index) }.filter { it.isNotBlank() }
            }.orEmpty(),
            isGroup = optBoolean("isGroup", false),
            groupAvatarPath = optString("groupAvatarPath"),
            needsUser = optBoolean("needsUser", false),
            pinned = optBoolean("pinned", false),
            transcriptId = optString("transcriptId"),
            transcriptIsNew = optBoolean("transcriptIsNew", false),
        )
    }

    private fun StoredConversationMessage.toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("role", role)
            put("content", content)
            put("createdAtEpochMs", createdAtEpochMs)
            if (senderKind.isNotBlank()) put("senderKind", senderKind)
            if (senderId.isNotBlank()) put("senderId", senderId)
            if (reaction.isNotBlank()) put("reaction", reaction)
            put(
                "attachments",
                JSONArray().apply {
                    attachments.forEach { attachment ->
                        put(
                            JSONObject().apply {
                                put("uri", attachment.uri)
                                put("displayName", attachment.displayName)
                                put("mimeType", attachment.mimeType)
                                put("sizeBytes", attachment.sizeBytes)
                            }
                        )
                    }
                },
            )
        }
    }

    private fun JSONObject.toMessage(): StoredConversationMessage {
        val attachments = optJSONArray("attachments")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val uri = item.optString("uri")
                    if (uri.isBlank()) continue
                    add(
                        StoredConversationAttachment(
                            uri = uri,
                            displayName = item.optString("displayName", "attachment"),
                            mimeType = item.optString("mimeType", "application/octet-stream"),
                            sizeBytes = item.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                        )
                    )
                }
            }
        }.orEmpty()
        return StoredConversationMessage(
            id = optString("id", UUID.randomUUID().toString()),
            role = optString("role", "assistant"),
            content = optString("content", ""),
            createdAtEpochMs = optLong("createdAtEpochMs", System.currentTimeMillis()),
            attachments = attachments,
            senderKind = optString("senderKind"),
            senderId = optString("senderId"),
            reaction = optString("reaction"),
        )
    }

    companion object {
        private const val PREFS_NAME = "hermes_android_conversation"
        private const val KEY_CONVERSATIONS = "conversations_json"
        private const val KEY_SESSION_ID = "session_id"
        private const val DEFAULT_TITLE = "New chat"
    }
}
