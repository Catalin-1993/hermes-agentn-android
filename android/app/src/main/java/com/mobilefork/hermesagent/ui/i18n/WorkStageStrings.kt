package com.mobilefork.hermesagent.ui.i18n

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Names of the newer work steps (the app's own Library and Calendar, the plan), as the work line and
 * the steps sheet show them. Kept apart from [ShellStrings] and its extras, which are at the JVM's
 * limit of constructor parameters.
 */
data class WorkStageStrings(
    val libraryRead: String = "Reading the Library",
    val libraryCreate: String = "Creating a page in the Library",
    val libraryUpdate: String = "Updating a Library page",
    val libraryDelete: String = "Deleting from the Library",
    val calendarRead: String = "Checking the calendar",
    val calendarCreate: String = "Adding a calendar event",
    val calendarUpdate: String = "Changing a calendar event",
    val calendarDelete: String = "Deleting a calendar event",
    val goalsRead: String = "Looking at your goals",
    val goalsChange: String = "Updating your goals",
    val browsing: String = "Using the browser",
    val planning: String = "Updating the plan",
    val pastChats: String = "Searching past conversations",
    val askingYou: String = "Asking you",
    val readingScreen: String = "Reading the screen",
)

private val englishWorkStages = WorkStageStrings()

private val romanianWorkStages = WorkStageStrings(
    libraryRead = "Citește Librăria",
    libraryCreate = "Creează o pagină în Librărie",
    libraryUpdate = "Actualizează o pagină din Librărie",
    libraryDelete = "Șterge din Librărie",
    calendarRead = "Verifică calendarul",
    calendarCreate = "Adaugă un eveniment în calendar",
    calendarUpdate = "Modifică un eveniment din calendar",
    calendarDelete = "Șterge un eveniment din calendar",
    goalsRead = "Se uită la obiectivele tale",
    goalsChange = "Îți actualizează obiectivele",
    browsing = "Folosește browserul",
    planning = "Își actualizează planul",
    pastChats = "Caută în conversațiile anterioare",
    askingYou = "Te întreabă ceva",
    readingScreen = "Citește ecranul",
)

private val germanWorkStages = WorkStageStrings(
    libraryRead = "Liest die Bibliothek",
    libraryCreate = "Erstellt eine Seite in der Bibliothek",
    libraryUpdate = "Aktualisiert eine Bibliotheksseite",
    libraryDelete = "Löscht aus der Bibliothek",
    calendarRead = "Prüft den Kalender",
    calendarCreate = "Trägt einen Termin ein",
    calendarUpdate = "Ändert einen Termin",
    calendarDelete = "Löscht einen Termin",
    goalsRead = "Sieht sich deine Ziele an",
    goalsChange = "Aktualisiert deine Ziele",
    browsing = "Benutzt den Browser",
    planning = "Aktualisiert den Plan",
    pastChats = "Durchsucht frühere Gespräche",
    askingYou = "Fragt dich",
    readingScreen = "Liest den Bildschirm",
)

fun workStageStringsFor(languageTag: String?): WorkStageStrings = when (normalizeUiLanguageTag(languageTag)) {
    UiLanguage.ROMANIAN.tag -> romanianWorkStages
    UiLanguage.GERMAN.tag -> germanWorkStages
    else -> englishWorkStages
}

val LocalWorkStageStrings = staticCompositionLocalOf { englishWorkStages }
