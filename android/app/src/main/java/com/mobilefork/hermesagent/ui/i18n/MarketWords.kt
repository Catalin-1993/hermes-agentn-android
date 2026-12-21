package com.mobilefork.hermesagent.ui.i18n

/** What the Marketplace says about connectors and about skills from outside, in English, Romanian and German. */
class MarketWords(languageTag: String) {
    private val lang = when (languageTag.substringBefore('-').lowercase()) {
        "ro" -> 1
        "de" -> 2
        else -> 0
    }
    private fun t(en: String, ro: String, de: String) = when (lang) { 1 -> ro; 2 -> de; else -> en }

    val connectors = t("Connectors", "Conectori", "Konnektoren")
    val withAccount = t("Connector · uses your account", "Conector · folosește contul tău", "Konnektor · nutzt dein Konto")
    val withoutAccount = t("Connector · no account needed", "Conector · fără cont", "Konnektor · ohne Konto")
    val connect = t("Connect", "Conectează", "Verbinden")
    val add = t("Turn on", "Pornește", "Einschalten")
    val connectAgain = t("Sign in again", "Conectează din nou", "Erneut anmelden")
    val disconnect = t("Disconnect", "Deconectează", "Trennen")
    val cancel = t("Cancel", "Anulează", "Abbrechen")
    val openAgain = t("Open the browser again", "Deschide din nou browserul", "Browser erneut öffnen")
    val preparing = t("Preparing the sign-in…", "Pregătesc conectarea…", "Anmeldung wird vorbereitet…")
    val inBrowser = t("Finish signing in in the browser, then come back here.", "Termină conectarea în browser, apoi revino aici.", "Schließe die Anmeldung im Browser ab und komm dann zurück.")
    val finishing = t("Connecting…", "Se conectează…", "Verbinde…")
    val connected = t("Connected", "Conectat", "Verbunden")
    val back = t("Back to Hermes", "Înapoi în Hermes", "Zurück zu Hermes")
    val askFirst = t(
        "Hermes asks you before it changes anything there.", "Hermes îți cere acordul înainte să schimbe ceva acolo.",
        "Hermes fragt dich, bevor dort etwas geändert wird.",
    )
    val nextChat = t("Available from your next conversation.", "Disponibil de la următoarea conversație.", "Verfügbar ab deiner nächsten Unterhaltung.")
    fun tools(count: Int) = t(if (count == 1) "1 tool" else "$count tools", if (count == 1) "o unealtă" else "$count${de(count)} unelte", if (count == 1) "1 Werkzeug" else "$count Werkzeuge")

    val community = t("Skills from the community", "Abilități din comunitate", "Skills aus der Community")
    val communityHint = t(
        "Type what you need in the search below to find more skills from the community.",
        "Scrie mai jos ce îți trebuie ca să găsești și abilități din comunitate.",
        "Gib unten ein, was du brauchst, um weitere Skills aus der Community zu finden.",
    )
    val trusted = t("Trusted source", "Sursă de încredere", "Vertrauenswürdige Quelle")
    fun installs(count: Int): String {
        val shown = when {
            count >= 1_000_000 -> "${count / 1_000_000}M"
            count >= 1_000 -> "${count / 1_000}K"
            else -> "$count"
        }
        return t(if (count == 1) "1 install" else "$shown installs", if (count == 1) "o instalare" else "$shown${de(count)} instalări", if (count == 1) "1 Installation" else "$shown Installationen")
    }
    val check = t("Check and install", "Verifică și instalează", "Prüfen und installieren")
    val checking = t("Fetching and checking the files…", "Descarc și verific fișierele…", "Dateien werden geladen und geprüft…")
    val install = t("Install", "Instalează", "Installieren")
    val installAnyway = t("Install anyway", "Instalează oricum", "Trotzdem installieren")
    val remove = t("Remove", "Dezinstalează", "Entfernen")
    val clean = t("The check found nothing suspicious", "Verificarea nu a găsit nimic suspect", "Die Prüfung fand nichts Verdächtiges")
    val warn = t("The check found things to look at", "Verificarea a găsit lucruri de văzut", "Die Prüfung fand Auffälliges")
    val blocked = t("Not safe: it cannot be installed", "Nesigur: nu poate fi instalat", "Unsicher: kann nicht installiert werden")
    val source = t("See the files on GitHub", "Vezi fișierele pe GitHub", "Dateien auf GitHub ansehen")
    fun contents(files: Int, scripts: Int) = when {
        scripts == 0 -> t("Instructions only, no programs", "Doar instrucțiuni, fără programe", "Nur Anweisungen, keine Programme")
        else -> t("$files files, $scripts with program code", "$files${de(files)} fișiere, $scripts cu cod de program", "$files Dateien, $scripts mit Programmcode")
    }

    fun problem(key: String) = when (key) {
        "" -> ""
        "cancelled" -> t("Sign-in cancelled.", "Conectare anulată.", "Anmeldung abgebrochen.")
        "denied" -> t("Access was not granted in the browser.", "Accesul nu a fost acordat în browser.", "Der Zugriff wurde im Browser nicht erlaubt.")
        "not_admitted" -> t("This service does not accept sign-ins from Hermes yet.", "Serviciul nu acceptă încă conectări din Hermes.", "Dieser Dienst nimmt noch keine Anmeldungen von Hermes an.")
        "network" -> t("The service could not be reached. Check your internet connection.", "Nu am putut ajunge la serviciu. Verifică internetul.", "Der Dienst ist nicht erreichbar. Prüfe deine Internetverbindung.")
        "timeout" -> t("It took too long. Try again.", "A durat prea mult. Încearcă din nou.", "Das hat zu lange gedauert. Versuche es erneut.")
        "sign_in" -> t("The sign-in has expired.", "Conectarea a expirat.", "Die Anmeldung ist abgelaufen.")
        "too_many_tools" -> t("Too many tools at once. Turn off another connector.", "Prea multe unelte deodată. Oprește alt conector.", "Zu viele Werkzeuge auf einmal. Schalte einen anderen Konnektor aus.")
        "not_ready" -> t("The agent is still starting. Try again in a moment.", "Agentul încă pornește. Încearcă din nou imediat.", "Der Agent startet noch. Versuche es gleich erneut.")
        "not_found" -> t("This skill is no longer at its source.", "Abilitatea nu mai există la sursă.", "Dieser Skill ist an der Quelle nicht mehr vorhanden.")
        "unusable" -> t("It relies on files outside its own folder, so it cannot be installed here.", "Depinde de fișiere din afara dosarului ei, deci nu poate fi instalată aici.", "Er braucht Dateien außerhalb seines Ordners und kann hier nicht installiert werden.")
        "busy" -> t("GitHub allows no more downloads for now. Try again in an hour.", "GitHub nu mai permite descărcări acum. Încearcă din nou peste o oră.", "GitHub erlaubt gerade keine weiteren Downloads. Versuche es in einer Stunde erneut.")
        "too_large" -> t("It is too large for the phone.", "Este prea mare pentru telefon.", "Er ist zu groß für das Telefon.")
        "name_taken" -> t("You already have a skill with this name.", "Ai deja o abilitate cu acest nume.", "Du hast bereits einen Skill mit diesem Namen.")
        "blocked" -> blocked
        "no_browser" -> t("No browser was found on the phone.", "Nu am găsit niciun browser pe telefon.", "Auf dem Telefon wurde kein Browser gefunden.")
        else -> t("Something went wrong. Try again.", "Ceva n-a mers. Încearcă din nou.", "Etwas ging schief. Versuche es erneut.")
    }

    /** "20 de unelte", but "19 unelte". */
    private fun de(count: Int) = if (count % 100 in 1..19) "" else " de"
}
