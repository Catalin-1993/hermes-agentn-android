package com.mobilefork.hermesagent.data

/** The living characters. */
enum class AvatarBody(val displayName: String) {
    /** A plush bear, every hair of it. */
    Puf("Puf"),

    /** A small robot that hovers, with a face of light. */
    Volt("Volt"),

    /** A cat with a striped coat and a knitted scarf. */
    Miri("Miri"),

    /** A fox with a big brush of a tail and a neckerchief. */
    Kit("Kit"),

    /** An owl with round glasses and a bow tie. */
    Sage("Sage"),

    /** A shaggy highland calf with a fringe, small horns and a bell. */
    Bo("Bo"),
}

/** What an agent can wear: each character in a light and a dark finish. Their ids are stored, so they never change. */
enum class AvatarPreset(val id: String, val body: AvatarBody, val dark: Boolean) {
    /** Volt in graphite. */
    Orbi("orbi", AvatarBody.Volt, dark = true),

    /** Puf in charcoal fur. */
    Nox("nox", AvatarBody.Puf, dark = true),

    /** Volt in white porcelain. */
    Volt("volt", AvatarBody.Volt, dark = false),

    /** Puf in cream fur. */
    Puf("puf", AvatarBody.Puf, dark = false),

    /** Miri in silver with grey stripes, and in smoke. */
    Miri("miri", AvatarBody.Miri, dark = false),
    Smoke("smoke", AvatarBody.Miri, dark = true),

    /** Kit in red, and as an arctic fox in its blue coat. */
    Kit("kit", AvatarBody.Kit, dark = false),
    Slate("slate", AvatarBody.Kit, dark = true),

    /** Sage in tawny feathers, and in those of the night. */
    Sage("sage", AvatarBody.Sage, dark = false),
    Dusk("dusk", AvatarBody.Sage, dark = true),

    /** Bo in ginger, and in dark peat. */
    Bo("bo", AvatarBody.Bo, dark = false),
    Peat("peat", AvatarBody.Bo, dark = true),
    ;

    val storedValue: String get() = AVATAR_PRESET_PREFIX + id

    companion object {
        /** The drawn characters there were before: an agent that wore one wears its closest successor. */
        private val successors = mapOf(
            "lumi" to Orbi, "nova" to Orbi,
            "pip" to Puf, "teddy" to Puf, "mochi" to Puf,
            "bit" to Volt, "bolt" to Volt,
        )

        fun of(body: AvatarBody, dark: Boolean): AvatarPreset = entries.first { it.body == body && it.dark == dark }

        fun fromId(id: String): AvatarPreset? = entries.firstOrNull { it.id == id } ?: successors[id]
    }
}

/**
 * What an agent's `avatarPath` holds. Only a photo is a file: every other value is a word, and
 * nothing that deletes pictures may ever treat it as a path.
 */
sealed interface AvatarChoice {
    /** A character chosen by the agent's name, or graphite Volt with light in the app's colour for the main agent. */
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
