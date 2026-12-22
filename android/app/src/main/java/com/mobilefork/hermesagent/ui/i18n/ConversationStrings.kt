package com.mobilefork.hermesagent.ui.i18n

import androidx.compose.runtime.staticCompositionLocalOf

/** Words of the menu on a message and of the menu on a conversation. */
data class ConversationStrings(
    val edit: String = "Edit",
    val editReplyTitle: String = "Edit reply",
    val editReplyNote: String = "The agent goes on from the text as you leave it.",
    val regenerate: String = "Regenerate",
    val branch: String = "Branch in a new chat",
    val branchTitle: (String) -> String = { title -> "$title (branch)" },
    val sources: String = "Sources",
    val sourcesNone: String = "No pages, files or app data were used. The agent answered from what it knows and from this conversation.",
    val sourcesUsed: String = "Used for this reply",
    val saveToLibrary: String = "Save to Library",
    val savedToLibrary: String = "Saved to the Library",
    val share: String = "Share",
    val you: String = "You",
    val pin: String = "Pin",
    val unpin: String = "Unpin",
    val pinned: String = "Pinned",
    val newTitle: String = "Suggest a title",
    val duplicate: String = "Duplicate",
    val duplicateTitle: (String) -> String = { title -> "$title (copy)" },
    val sourceLibrary: String = "Library",
    val sourceCalendar: String = "Calendar",
    val sourceGoals: String = "Goals",
    val sourceFile: String = "File",
    val sourceSearch: String = "Web search",
    val search: String = "Search conversations",
    val searchNothing: String = "No conversation matches your search.",
    val sort: String = "Sort",
    val sortByName: String = "A to Z",
    val libraryPagesShow: String = "Show the latest pages",
    val libraryPagesHide: String = "Hide the latest pages",
)

private val english = ConversationStrings()

private val romanian = ConversationStrings(
    edit = "Editează",
    editReplyTitle = "Editează răspunsul",
    editReplyNote = "Agentul continuă de la textul așa cum îl lași tu.",
    regenerate = "Regenerează răspunsul",
    branch = "Continuă în chat nou",
    branchTitle = { title -> "$title (ramură)" },
    sources = "Surse",
    sourcesNone = "Nu s-au folosit pagini, fișiere sau date din aplicație. Agentul a răspuns din ce știe și din această conversație.",
    sourcesUsed = "Folosite pentru acest răspuns",
    saveToLibrary = "Salvează în Librărie",
    savedToLibrary = "Salvat în Librărie",
    share = "Distribuie",
    you = "Tu",
    pin = "Fixează sus",
    unpin = "Anulează fixarea",
    pinned = "Fixată",
    newTitle = "Propune un titlu",
    duplicate = "Duplică",
    duplicateTitle = { title -> "$title (copie)" },
    sourceLibrary = "Librărie",
    sourceCalendar = "Calendar",
    sourceGoals = "Obiective",
    sourceFile = "Fișier",
    sourceSearch = "Căutare web",
    search = "Caută în conversații",
    searchNothing = "Nicio conversație nu se potrivește.",
    sort = "Sortează",
    sortByName = "De la A la Z",
    libraryPagesShow = "Arată ultimele pagini",
    libraryPagesHide = "Ascunde ultimele pagini",
)

private val german = ConversationStrings(
    edit = "Bearbeiten",
    editReplyTitle = "Antwort bearbeiten",
    editReplyNote = "Der Agent macht mit dem Text weiter, wie du ihn lässt.",
    regenerate = "Neu erzeugen",
    branch = "In neuem Chat fortsetzen",
    branchTitle = { title -> "$title (Zweig)" },
    sources = "Quellen",
    sourcesNone = "Es wurden keine Seiten, Dateien oder App-Daten verwendet. Der Agent hat aus seinem Wissen und diesem Gespräch geantwortet.",
    sourcesUsed = "Für diese Antwort verwendet",
    saveToLibrary = "In der Bibliothek speichern",
    savedToLibrary = "In der Bibliothek gespeichert",
    share = "Teilen",
    you = "Du",
    pin = "Anheften",
    unpin = "Lösen",
    pinned = "Angeheftet",
    newTitle = "Titel vorschlagen",
    duplicate = "Duplizieren",
    duplicateTitle = { title -> "$title (Kopie)" },
    sourceLibrary = "Bibliothek",
    sourceCalendar = "Kalender",
    sourceGoals = "Ziele",
    sourceFile = "Datei",
    sourceSearch = "Websuche",
    search = "Unterhaltungen durchsuchen",
    searchNothing = "Keine Unterhaltung passt zu deiner Suche.",
    sort = "Sortieren",
    sortByName = "A bis Z",
    libraryPagesShow = "Neueste Seiten zeigen",
    libraryPagesHide = "Neueste Seiten ausblenden",
)

fun conversationStringsFor(languageTag: String?): ConversationStrings = when (normalizeUiLanguageTag(languageTag)) {
    UiLanguage.ROMANIAN.tag -> romanian
    UiLanguage.GERMAN.tag -> german
    else -> english
}

val LocalConversationStrings = staticCompositionLocalOf { english }
