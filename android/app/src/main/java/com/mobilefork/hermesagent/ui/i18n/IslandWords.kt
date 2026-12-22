package com.mobilefork.hermesagent.ui.i18n

/** The words of the live bar above the tab bar and of its sign in the status bar, in English, Romanian and German. */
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
    val review = t("Review", "Vezi", "Ansehen")
    val inHand = t("In progress", "În lucru", "In Arbeit")
    val accepted = t("Accepted", "Acceptat", "Angenommen")
    val rejected = t("Rejected", "Respins", "Abgelehnt")
    val answer = t("Answer", "Răspunde", "Antworten")
    val stop = t("Stop", "Oprește", "Stoppen")
    val dismiss = t("Dismiss", "Ascunde", "Ausblenden")
    val open = t("Show everything in progress", "Arată tot ce e în lucru", "Alles in Arbeit zeigen")
    val fold = t("Hide the list", "Ascunde lista", "Liste ausblenden")

    val settingsTitle = t("Live bar", "Bara de activitate", "Aktivitätsleiste")
    val settingsNote = t(
        "Shows above the bottom bar what your agents are doing. In another app you see it in the status bar.",
        "Arată deasupra barei de jos ce fac agenții tăi. Când ești în altă aplicație, o vezi în bara de stare.",
        "Zeigt über der unteren Leiste, was deine Agenten tun. In einer anderen App siehst du es in der Statusleiste.",
    )
    val allowNotifications = t("Allow notifications", "Permite notificările", "Mitteilungen erlauben")
    val channelWork = t("Agents at work", "Agenți la lucru", "Agenten bei der Arbeit")
    val channelAsks = t("Questions from agents", "Întrebări de la agenți", "Fragen von Agenten")
}
