package com.mobilefork.hermesagent.ui.i18n

/** The words of the island around the camera and of its sign in the status bar, in English, Romanian and German. */
class IslandWords(languageTag: String) {
    private val lang = when (languageTag.substringBefore('-').lowercase()) {
        "ro" -> 1
        "de" -> 2
        else -> 0
    }
    private fun t(en: String, ro: String, de: String) = when (lang) { 1 -> ro; 2 -> de; else -> en }

    val done = t("Done", "A terminat", "Fertig")
    val failed = t("Something went wrong", "Ceva n-a mers", "Etwas ging schief")
    val running = t("Running", "Rulează", "Läuft")
    val writing = t("Writing the reply", "Scrie răspunsul", "Schreibt die Antwort")
    val asks = t("Needs your OK", "Are nevoie de acordul tău", "Braucht dein OK")
    val asksAnswer = t("Needs an answer from you", "Așteaptă un răspuns de la tine", "Braucht eine Antwort von dir")
    val accept = t("Accept", "Acceptă", "Annehmen")
    val reject = t("Reject", "Respinge", "Ablehnen")
    val details = t("Details", "Detalii", "Details")
    val accepted = t("Accepted", "Acceptat", "Angenommen")
    val rejected = t("Rejected", "Respins", "Abgelehnt")
    val answer = t("Answer", "Răspunde", "Antworten")
    val stop = t("Stop", "Oprește", "Stoppen")
    val dismiss = t("Dismiss", "Ascunde", "Ausblenden")
    val open = t("Open the island", "Deschide insula", "Insel öffnen")
    val fold = t("Fold the island", "Strânge insula", "Insel einklappen")
    fun more(count: Int) = t("$count more", if (count == 1) "încă una" else "încă $count", "$count weitere")

    val settingsTitle = t("Island around the camera", "Insula din jurul camerei", "Insel um die Kamera")
    val settingsNote = t(
        "Shows at the top what your agents are doing, and lets you answer them there. In another app you see it in the status bar.",
        "Arată sus ce fac agenții tăi și îți permite să le răspunzi de acolo. Când ești în altă aplicație, o vezi în bara de stare.",
        "Zeigt oben, was deine Agenten tun, und lässt dich dort antworten. In einer anderen App siehst du sie in der Statusleiste.",
    )
    val allowNotifications = t("Allow notifications", "Permite notificările", "Mitteilungen erlauben")
    val channelWork = t("Agents at work", "Agenți la lucru", "Agenten bei der Arbeit")
    val channelAsks = t("Questions from agents", "Întrebări de la agenți", "Fragen von Agenten")
}
