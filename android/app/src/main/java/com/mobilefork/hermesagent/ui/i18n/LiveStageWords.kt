package com.mobilefork.hermesagent.ui.i18n

/** The words of the agent's picture in a live conversation, in English, Romanian and German. */
class LiveStageWords(languageTag: String) {
    private val lang = when (languageTag.substringBefore('-').lowercase()) {
        "ro" -> 1
        "de" -> 2
        else -> 0
    }
    private fun t(en: String, ro: String, de: String) = when (lang) { 1 -> ro; 2 -> de; else -> en }

    val larger = t("Make the picture larger", "Mărește avatarul", "Bild vergrößern")
    val smaller = t("Make the picture smaller", "Micșorează avatarul", "Bild verkleinern")
    val handle = t("Drag to change the size of the picture", "Trage ca să schimbi mărimea avatarului", "Ziehen, um die Bildgröße zu ändern")
    val captionsOn = t("Show captions", "Arată subtitrarea", "Untertitel anzeigen")
    val captionsOff = t("Hide captions", "Ascunde subtitrarea", "Untertitel ausblenden")
    val wave = t("Wave", "Salută", "Winken")
    val listening = t("Listening", "Te ascultă", "Hört zu")
    val speaking = t("Speaking", "Vorbește", "Spricht")
    val thinking = t("Thinking", "Se gândește", "Denkt nach")
    val muted = t("Microphone off", "Microfon oprit", "Mikrofon aus")
}
