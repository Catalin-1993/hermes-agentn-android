package com.mobilefork.hermesagent.data

/** The living characters an agent can be. Their ids are stored, so they never change. */
enum class AvatarPreset(val id: String, val displayName: String) {
    /** A ball of glass with stars inside and a ring around it. */
    Orbi("orbi", "Orbi"),

    /** A plush creature in black fur, with a smooth graphite face. */
    Nox("nox", "Nox"),

    /** A small robot with a face of light. */
    Volt("volt", "Volt"),

    /** A plush bear in cream fur, with a peach face. */
    Puf("puf", "Puf"),
    ;

    val storedValue: String get() = AVATAR_PRESET_PREFIX + id

    companion object {
        /** The drawn characters there were before: an agent that wore one wears its closest successor. */
        private val successors = mapOf(
            "lumi" to Orbi, "nova" to Orbi,
            "miri" to Puf, "pip" to Puf, "teddy" to Puf, "mochi" to Puf,
            "bit" to Volt, "bolt" to Volt,
            "sage" to Nox, "kit" to Nox,
        )

        fun fromId(id: String): AvatarPreset? = entries.firstOrNull { it.id == id } ?: successors[id]
    }
}

/**
 * What an agent's `avatarPath` holds. Only a photo is a file: every other value is a word, and
 * nothing that deletes pictures may ever treat it as a path.
 */
sealed interface AvatarChoice {
    /** A character chosen by the agent's name, or Orbi in the app's colour for the main agent. */
    data object Generated : AvatarChoice
    data class Preset(val preset: AvatarPreset) : AvatarChoice
    data object Initials : AvatarChoice
    data class Photo(val path: String) : AvatarChoice
}

const val AVATAR_PRESET_PREFIX = "preset:"
const val AVATAR_INITIALS = "initials"

fun avatarChoiceOf(stored: String): AvatarChoice {
    val value = stored.trim()
    return when {
        value.isEmpty() -> AvatarChoice.Generated
        value == AVATAR_INITIALS -> AvatarChoice.Initials
        value.startsWith(AVATAR_PRESET_PREFIX) ->
            AvatarPreset.fromId(value.removePrefix(AVATAR_PRESET_PREFIX))?.let(AvatarChoice::Preset) ?: AvatarChoice.Generated
        isAvatarFile(value) -> AvatarChoice.Photo(value)
        else -> AvatarChoice.Generated
    }
}

/** Pictures are saved under the app's own storage, always as an absolute path. */
fun isAvatarFile(stored: String): Boolean = stored.startsWith("/")

/** One or two letters for the initials avatar: "Ana Pop" is AP, "Nova" is N. */
fun avatarInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val letters = when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(1)
        else -> words[0].take(1) + words[1].take(1)
    }
    return letters.uppercase()
}
