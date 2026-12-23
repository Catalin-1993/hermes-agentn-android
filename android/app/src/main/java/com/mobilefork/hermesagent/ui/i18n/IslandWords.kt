package com.mobilefork.hermesagent.ui.i18n

/** The words of the island under the agent's picture and of its sign in the status bar, in English, Romanian and German. */
class IslandWords(languageTag: String) {
    private val lang = when (languageTag.substringBefore('-').lowercase()) {
        "ro" -> 1
        "de" -> 2
        else -> 0
    }
    val approval = ApprovalWords(languageTag)
    private fun t(en: String, ro: String, de: String) = when (lang) { 1 -> ro; 2 -> de; else -> en }

    val done = t("Done", "Gata", "Fertig")
    val failed = t("Something went wrong", "Ceva n-a mers", "Etwas ging schief")
    val running = t("Running", "Rulează", "Läuft")
    val writing = t("Writing the reply", "Scrie răspunsul", "Schreibt die Antwort")
    val asks = t("Needs your OK", "Are nevoie de acordul tău", "Braucht dein OK")
    val asksAnswer = t("Needs an answer from you", "Așteaptă un răspuns de la tine", "Braucht eine Antwort von dir")
    val asksStep = t("Needs you for one step", "Are nevoie de tine la un pas", "Braucht dich für einen Schritt")
    val browserAsks = t("A step in the browser", "Un pas în browser", "Ein Schritt im Browser")
    val waitsInChat = t("Waiting for you in the chat", "Te așteaptă în chat", "Wartet im Chat auf dich")
    val accept = t("Accept", "Acceptă", "Annehmen")
    val reject = t("Reject", "Respinge", "Ablehnen")
    val stop = t("Stop", "Oprește", "Stoppen")
    val dismiss = t("Dismiss", "Ascunde", "Ausblenden")

    val settingsTitle = t("Activity at the top", "Activitatea, sus", "Aktivität oben")
    val settingsNote = t(
        "Shows under the agent's picture what it is doing. Questions always come in the chat.",
        "Arată sub avatar ce face agentul. Confirmările vin mereu în chat.",
        "Zeigt unter dem Bild des Agenten, was er tut. Fragen kommen immer im Chat.",
    )
    val allowNotifications = t("Allow notifications", "Permite notificările", "Mitteilungen erlauben")
    val channelWork = t("Agents at work", "Agenți la lucru", "Agenten bei der Arbeit")
    val channelAsks = t("Questions from agents", "Întrebări de la agenți", "Fragen von Agenten")
}
