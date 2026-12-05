package com.mobilefork.hermesagent.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.mobilefork.hermesagent.backend.BackendKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * One agent in the contact list. The main agent is the app's existing agent: it has no stored
 * record, uses the app's settings as they are, and always exists.
 */
data class AgentProfile(
    val id: String,
    val name: String,
    val title: String = "",
    val description: String = "",
    val persona: String = "",
    /** A direct provider this agent always uses; blank means the same route as the main agent. */
    val provider: String = "",
    val model: String = "",
    /** The app's tools (Library, Calendar, files, skills, the phone): on unless the person switches them off. */
    val toolsEnabled: Boolean = true,
    val avatarPath: String = "",
    val createdAtEpochMs: Long = 0L,
) {
    val isMain: Boolean get() = id == MAIN_ID

    /**
     * Whether this agent may reach device tools. A pinned provider answers over its plain chat
     * transport, which has no tools, so the switch only ever applies to the main route.
     */
    val usesDeviceTools: Boolean get() = isMain || (toolsEnabled && provider.isBlank())

    companion object {
        const val MAIN_ID = "main"
        const val MAX_NAME_CHARS = 40
        const val MAX_TITLE_CHARS = 60
        const val MAX_DESCRIPTION_CHARS = 200
        // The prompt reaching the model is cut at 900 characters, name and role included.
        const val MAX_PERSONA_CHARS = 500
        /** Words a group chat already gives a meaning after @, so they cannot be names. */
        val RESERVED_MENTIONS = setOf("everyone", "all", "toți", "toti", "toate", "alle", "user")

        val Main = AgentProfile(id = MAIN_ID, name = "Brain", toolsEnabled = true)
    }
}

/** The settings a request made for this agent runs with. The main agent's are unchanged. */
fun AgentProfile.effectiveSettings(global: AppSettings): AppSettings {
    if (isMain) {
        // The main agent keeps the app's settings as they are; only a role or description the person
        // wrote (or a new name) is added in front of its instructions.
        val identity = mainIdentityPrompt()
        if (identity.isBlank()) return global
        return global.copy(
            customSystemPrompt = AppSettings.normalizeCustomSystemPrompt(
                listOf(identity, global.customSystemPrompt).filter { it.isNotBlank() }.joinToString("\n\n"),
            ),
        )
    }
    val withPersona = global.copy(customSystemPrompt = AppSettings.normalizeCustomSystemPrompt(identityPrompt()))
    if (provider.isBlank()) return withPersona
    return withPersona.copy(
        provider = provider,
        baseUrl = "",
        model = model,
        onDeviceBackend = BackendKind.NONE.persistedValue,
    )
}

private fun AgentProfile.mainIdentityPrompt(): String = buildString {
    if (name.isNotBlank() && name.trim() != AgentProfile.Main.name) append("You are ").append(name.trim()).append('.')
    if (title.isNotBlank()) append(" Your role: ").append(title.trim()).append('.')
    if (description.isNotBlank()) append(' ').append(description.trim())
}.trim()

private fun AgentProfile.identityPrompt(): String = buildString {
    append("You are ").append(name.trim()).append('.')
    if (title.isNotBlank()) append(" Your role: ").append(title.trim()).append('.')
    if (description.isNotBlank()) append(' ').append(description.trim())
    if (persona.isNotBlank()) append("\n\n").append(persona.trim())
}

class AgentStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun list(): List<AgentProfile> = listOf(main()) + readCustom().sortedBy { it.createdAtEpochMs }

    /** The main agent has no record; only its look is kept here, beside the other agents. */
    @Synchronized
    fun main(): AgentProfile = AgentProfile.Main.copy(
        name = preferences.getString(KEY_MAIN_NAME, null)?.takeIf { it.isNotBlank() } ?: AgentProfile.Main.name,
        title = preferences.getString(KEY_MAIN_TITLE, "").orEmpty(),
        description = preferences.getString(KEY_MAIN_DESCRIPTION, "").orEmpty(),
        avatarPath = preferences.getString(KEY_MAIN_AVATAR, "").orEmpty(),
    )

    /** Renames the main agent, under the same rule as every other name: unique and not a reserved mention. */
    @Synchronized
    fun saveMainName(name: String) {
        val cleaned = name.trim().take(AgentProfile.MAX_NAME_CHARS)
        if (cleaned.isBlank() || cleaned == main().name) return
        require(isNameAvailable(cleaned, AgentProfile.MAIN_ID)) { "Another agent already has this name" }
        check(preferences.edit().putString(KEY_MAIN_NAME, cleaned).commit()) { "Unable to save the name" }
        revisionFlow.update { it + 1 }
    }

    /** The main agent's role and description, kept beside its name, like every other agent's. */
    @Synchronized
    fun saveMainProfileText(title: String, description: String) {
        val saved = preferences.edit()
            .putString(KEY_MAIN_TITLE, title.trim().take(AgentProfile.MAX_TITLE_CHARS))
            .putString(KEY_MAIN_DESCRIPTION, description.trim().take(AgentProfile.MAX_DESCRIPTION_CHARS))
            .commit()
        check(saved) { "Unable to save the profile" }
        revisionFlow.update { it + 1 }
    }

    @Synchronized
    fun saveMainAvatar(avatar: String) {
        check(preferences.edit().putString(KEY_MAIN_AVATAR, avatar).commit()) { "Unable to save the avatar" }
        revisionFlow.update { it + 1 }
    }

    /** An agent removed after a conversation began hands that conversation to the main agent. */
    @Synchronized
    fun get(id: String?): AgentProfile =
        if (id.isNullOrBlank() || id == AgentProfile.MAIN_ID) main()
        else readCustom().firstOrNull { it.id == id } ?: main()

    /** The agents still present among these ids, in the same order. */
    @Synchronized
    fun existing(ids: List<String>): List<AgentProfile> {
        val agents = list().associateBy { it.id }
        return ids.distinct().mapNotNull { agents[it] }
    }

    /** Mentions address agents by name, so a name can belong to only one of them. */
    @Synchronized
    fun isNameAvailable(name: String, excludingId: String? = null): Boolean {
        val wanted = name.trim().lowercase()
        return wanted.isNotBlank() && wanted !in AgentProfile.RESERVED_MENTIONS && list().none { it.id != excludingId && it.name.trim().lowercase() == wanted }
    }

    @Synchronized
    fun save(agent: AgentProfile): AgentProfile {
        require(!agent.isMain) { "The main agent is configured through the app settings" }
        val normalized = agent.copy(
            id = agent.id.ifBlank { UUID.randomUUID().toString() },
            name = agent.name.trim().take(AgentProfile.MAX_NAME_CHARS),
            title = agent.title.trim().take(AgentProfile.MAX_TITLE_CHARS),
            description = agent.description.trim().take(AgentProfile.MAX_DESCRIPTION_CHARS),
            persona = AppSettings.normalizeCustomSystemPrompt(agent.persona).take(AgentProfile.MAX_PERSONA_CHARS),
            provider = agent.provider.trim().lowercase(),
            model = if (agent.provider.isBlank()) "" else agent.model.trim(),
            toolsEnabled = agent.toolsEnabled && agent.provider.isBlank(),
            createdAtEpochMs = agent.createdAtEpochMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
        )
        require(normalized.name.isNotBlank()) { "An agent needs a name" }
        require(isNameAvailable(normalized.name, normalized.id)) { "Another agent already has this name" }
        write(readCustom().filterNot { it.id == normalized.id } + normalized)
        return normalized
    }

    @Synchronized
    fun delete(id: String) {
        val agent = readCustom().firstOrNull { it.id == id } ?: return
        write(readCustom().filterNot { it.id == id })
        if (isAvatarFile(agent.avatarPath)) runCatching { File(agent.avatarPath).delete() }
    }

    /** Copies a picked image into app storage as a small square, so it outlives the picker's grant. */
    fun importAvatar(agentId: String, source: Uri): String {
        val resolver = appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(source).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unable to read this image" }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= AVATAR_SIZE_PX) sample *= 2
        val decoded = resolver.openInputStream(source).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Unable to read this image")
        val upright = runCatching {
            val degrees = resolver.openInputStream(source).use { stream ->
                if (stream == null) {
                    0
                } else {
                    when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270
                        else -> 0
                    }
                }
            }
            if (degrees == 0) {
                decoded
            } else {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
            }
        }.getOrDefault(decoded)
        val side = minOf(upright.width, upright.height)
        val square = Bitmap.createBitmap(upright, (upright.width - side) / 2, (upright.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, AVATAR_SIZE_PX, AVATAR_SIZE_PX, true)
        val directory = File(appContext.filesDir, AVATAR_DIRECTORY).apply { mkdirs() }
        // A fresh name each time, so a screen showing the previous picture reloads the new one.
        val file = File(directory, "$agentId-${System.currentTimeMillis()}.jpg")
        try {
            file.outputStream().use { output ->
                require(scaled.compress(Bitmap.CompressFormat.JPEG, 90, output)) { "Unable to save this image" }
            }
        } catch (error: Exception) {
            file.delete()
            throw error
        }
        return file.absolutePath
    }

    private fun readCustom(): List<AgentProfile> {
        val raw = preferences.getString(KEY_AGENTS, null)
        val array = raw?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (array == null) {
            markToolsDefaultApplied()
            return emptyList()
        }
        val agents = parseAgents(array)
        if (preferences.getBoolean(KEY_TOOLS_DEFAULT_ON, false)) return agents
        // Agents made before the tools were on by default had them off only because that was the
        // default; without them an agent answers that it cannot reach the Library or the Calendar. They
        // are switched on once; any choice made after this is kept.
        val upgraded = agents.map { if (it.provider.isBlank()) it.copy(toolsEnabled = true) else it }
        if (upgraded != agents) write(upgraded)
        markToolsDefaultApplied()
        return upgraded
    }

    private fun markToolsDefaultApplied() {
        if (!preferences.getBoolean(KEY_TOOLS_DEFAULT_ON, false)) {
            preferences.edit().putBoolean(KEY_TOOLS_DEFAULT_ON, true).commit()
        }
    }

    private fun parseAgents(array: JSONArray): List<AgentProfile> {
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                val name = item.optString("name")
                if (id.isBlank() || name.isBlank() || id == AgentProfile.MAIN_ID) continue
                add(
                    AgentProfile(
                        id = id,
                        name = name,
                        title = item.optString("title"),
                        description = item.optString("description"),
                        persona = item.optString("persona"),
                        provider = item.optString("provider"),
                        model = item.optString("model"),
                        toolsEnabled = item.optBoolean("toolsEnabled", true),
                        avatarPath = item.optString("avatarPath"),
                        createdAtEpochMs = item.optLong("createdAtEpochMs"),
                    ),
                )
            }
        }
    }

    private fun write(agents: List<AgentProfile>) {
        val array = JSONArray()
        agents.forEach { agent ->
            array.put(
                JSONObject()
                    .put("id", agent.id)
                    .put("name", agent.name)
                    .put("title", agent.title)
                    .put("description", agent.description)
                    .put("persona", agent.persona)
                    .put("provider", agent.provider)
                    .put("model", agent.model)
                    .put("toolsEnabled", agent.toolsEnabled)
                    .put("avatarPath", agent.avatarPath)
                    .put("createdAtEpochMs", agent.createdAtEpochMs),
            )
        }
        check(preferences.edit().putString(KEY_AGENTS, array.toString()).commit()) { "Unable to save the agent" }
        revisionFlow.update { it + 1 }
    }

    companion object {
        private const val PREFS_NAME = "hermes_android_agents"
        private const val KEY_AGENTS = "agents"
        /** Set once the agents saved before the tools were on by default have been switched on. */
        private const val KEY_TOOLS_DEFAULT_ON = "tools_default_on_v1"
        private const val KEY_MAIN_AVATAR = "main_avatar"
        private const val KEY_MAIN_NAME = "main_name"
        private const val KEY_MAIN_TITLE = "main_title"
        private const val KEY_MAIN_DESCRIPTION = "main_description"
        private const val AVATAR_DIRECTORY = "agent-avatars"
        private const val AVATAR_SIZE_PX = 256
        private val revisionFlow = MutableStateFlow(0L)

        /** Changes whenever an agent is saved or removed, for screens showing agent details. */
        val revision: StateFlow<Long> = revisionFlow.asStateFlow()
    }
}
