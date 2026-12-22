package com.mobilefork.hermesagent.ui.i18n

import com.mobilefork.hermesagent.freemodels.FreeService

/** The words of the free models: setting them up, what they have left, and what went wrong. */
class FreeWords(languageTag: String) {
    private val lang = when (languageTag.substringBefore('-').lowercase()) {
        "ro" -> 1
        "de" -> 2
        else -> 0
    }
    private fun t(en: String, ro: String, de: String) = when (lang) { 1 -> ro; 2 -> de; else -> en }

    // The step of the setup guide.
    val chooseBody = t("Choose how it thinks. You can change this anytime.", "Alege cu ce gândește. Poți schimba oricând.", "Wähle, womit er denkt. Du kannst es jederzeit ändern.")
    val free = t("Free", "Gratuit", "Kostenlos")
    val freeSub = t("Free cloud models on your own account. No card needed.", "Modele gratuite din cloud, pe contul tău. Fără card.", "Kostenlose Cloud-Modelle über dein eigenes Konto. Ohne Karte.")
    val ownKey = t("I have a key", "Am deja o cheie", "Ich habe einen Schlüssel")
    val ownKeySub = t("Claude, OpenAI, DeepSeek and others", "Claude, OpenAI, DeepSeek și altele", "Claude, OpenAI, DeepSeek und andere")
    val onPhone = t("On this phone", "Pe telefon", "Auf diesem Telefon")
    val onPhoneSub = t("Free, private and offline, but less capable", "Gratuit, privat și fără internet, dar mai puțin capabil", "Kostenlos, privat und offline, aber weniger leistungsfähig")
    val onPhoneNext = t(
        "Finish the setup, then open Settings, Models and download one. The app shows which ones suit your phone.",
        "Termină configurarea, apoi deschide Setări, Modele și descarcă unul. Aplicația îți arată care se potrivesc telefonului.",
        "Schließe die Einrichtung ab, öffne dann Einstellungen, Modelle und lade eines herunter. Die App zeigt, welche zu deinem Telefon passen.",
    )
    val recommended = t("Recommended", "Recomandat", "Empfohlen")

    // The services.
    val title = t("Free models", "Modele gratuite", "Kostenlose Modelle")
    val intro = t(
        "Connect one or more. When one reaches its limit, the next one answers. Paid models are never used.",
        "Conectează unul sau mai multe. Când unul își atinge limita, răspunde următorul. Modelele cu plată nu sunt folosite niciodată.",
        "Verbinde einen oder mehrere. Ist einer am Limit, antwortet der nächste. Kostenpflichtige Modelle werden nie verwendet.",
    )
    fun about(service: FreeService) = when (service) {
        FreeService.OpenRouter -> t("Start here: sign in, no key to copy", "Începe de aici: te conectezi, fără chei de copiat", "Hier beginnen: anmelden, kein Schlüssel nötig")
        FreeService.Gemini -> t("A good second one, also understands pictures", "O rezervă bună, înțelege și imagini", "Gute Reserve, versteht auch Bilder")
        FreeService.Groq -> t("Very fast, only for agents without tools", "Foarte rapid, doar pentru agenții fără unelte", "Sehr schnell, nur für Agenten ohne Werkzeuge")
    }
    fun steps(service: FreeService): List<String> = when (service) {
        FreeService.OpenRouter -> listOf(
            t("Tap Connect and sign in or create an account.", "Apasă Conectează și intră în cont sau creează unul.", "Tippe auf Verbinden und melde dich an oder erstelle ein Konto."),
            t("Allow access. You come back here by yourself.", "Permite accesul. Revii aici automat.", "Erlaube den Zugriff. Du kommst automatisch hierher zurück."),
            t("You get about 50 requests a day, or 1,000 if you ever top up \$10.", "Primești cam 50 de cereri pe zi, sau 1.000 dacă încarci vreodată 10 \$.", "Du erhältst etwa 50 Anfragen am Tag oder 1.000, wenn du einmal 10 \$ auflädst."),
        )
        FreeService.Gemini -> listOf(
            t("Open the key page and sign in with Google.", "Deschide pagina cheii și intră cu contul Google.", "Öffne die Schlüsselseite und melde dich mit Google an."),
            t("Create an API key and copy it. Do not turn on billing: with it, Google may charge you.", "Creează o cheie API și copiaz-o. Nu activa facturarea: cu ea, Google te poate taxa.", "Erstelle einen API-Schlüssel und kopiere ihn. Aktiviere keine Abrechnung: Damit kann Google Kosten berechnen."),
            t("Paste it below.", "Lipește-o mai jos.", "Füge ihn unten ein."),
        )
        FreeService.Groq -> listOf(
            t("Open the key page and create a free account.", "Deschide pagina cheii și fă-ți un cont gratuit.", "Öffne die Schlüsselseite und erstelle ein kostenloses Konto."),
            t("Create an API key and copy it.", "Creează o cheie API și copiaz-o.", "Erstelle einen API-Schlüssel und kopiere ihn."),
            t("Paste it below.", "Lipește-o mai jos.", "Füge ihn unten ein."),
        )
    }
    val connect = t("Connect", "Conectează", "Verbinden")
    val getKey = t("Open the key page", "Deschide pagina cheii", "Schlüsselseite öffnen")
    val pasteKey = t("Paste the key", "Lipește cheia", "Schlüssel einfügen")
    val checkKey = t("Check and connect", "Verifică și conectează", "Prüfen und verbinden")
    val checking = t("Checking…", "Verific…", "Wird geprüft…")
    val disconnect = t("Disconnect", "Deconectează", "Trennen")
    val askSooner = t("Ask it sooner", "Întreabă-l mai devreme", "Früher fragen")
    val use = t("Use the free models", "Folosește modelele gratuite", "Kostenlose Modelle verwenden")
    val inUse = t("In use", "În folosire", "In Verwendung")
    val now = t("Models available now", "Modele disponibile acum", "Jetzt verfügbare Modelle")
    val seesImages = t("understands pictures", "înțelege imagini", "versteht Bilder")
    val privacy = t(
        "Free services may keep your messages and use them to improve their products. Do not send passwords or private documents.",
        "Serviciile gratuite pot păstra mesajele și le pot folosi ca să-și îmbunătățească produsele. Nu trimite parole sau documente private.",
        "Kostenlose Dienste können deine Nachrichten speichern und zur Verbesserung ihrer Produkte nutzen. Sende keine Passwörter oder privaten Dokumente.",
    )
    fun used(count: Int, limit: Int) = when {
        limit > 0 -> t("Today: $count of about $limit requests", "Azi: $count din aproximativ $limit${de(limit)} cereri", "Heute: $count von etwa $limit Anfragen")
        else -> t("Today: ${if (count == 1) "1 request" else "$count requests"}", "Azi: ${if (count == 1) "o cerere" else "$count${de(count)} cereri"}", "Heute: ${if (count == 1) "1 Anfrage" else "$count Anfragen"}")
    }
    fun resting(until: String) = t("At its limit until $until", "La limită până la $until", "Am Limit bis $until")
    fun last(model: String) = t("Last answer: $model", "Ultimul răspuns: $model", "Letzte Antwort: $model")
    fun automatic(model: String?) = if (model == null) t("Picks a free one by itself", "Alege singur unul gratuit", "Wählt selbst ein kostenloses") else last(model)

    fun problem(key: String) = when (key) {
        "" -> ""
        "key" -> t("The key was not accepted. Create a new one.", "Cheia nu a fost acceptată. Creează una nouă.", "Der Schlüssel wurde nicht akzeptiert. Erstelle einen neuen.")
        "privacy" -> t(
            "Your OpenRouter account does not allow free models yet. Turn them on in its privacy settings.",
            "Contul OpenRouter nu permite încă modelele gratuite. Pornește-le din setările lui de confidențialitate.",
            "Dein OpenRouter-Konto erlaubt noch keine kostenlosen Modelle. Aktiviere sie dort in den Datenschutzeinstellungen.",
        )
        "network" -> t("The service could not be reached. Check your internet connection.", "Nu am putut ajunge la serviciu. Verifică internetul.", "Der Dienst ist nicht erreichbar. Prüfe deine Internetverbindung.")
        "no_browser" -> t("The page could not be opened.", "Pagina nu a putut fi deschisă.", "Die Seite konnte nicht geöffnet werden.")
        else -> t("Something went wrong. Try again.", "Ceva n-a mers. Încearcă din nou.", "Etwas ging schief. Versuche es erneut.")
    }
    val openPrivacy = t("Open privacy settings", "Deschide setările de confidențialitate", "Datenschutzeinstellungen öffnen")

    // Said in the chat.
    fun switched(from: String, to: String) = t("$from is at its limit. $to answers now.", "$from și-a atins limita. Acum răspunde $to.", "$from ist am Limit. Jetzt antwortet $to.")
    fun allResting(until: String) = t(
        "The free services are at their limit until $until. Connect another one in Settings, Models, or use a model on this phone.",
        "Serviciile gratuite și-au atins limita până la $until. Conectează încă unul din Setări, Modele, sau folosește un model de pe telefon.",
        "Die kostenlosen Dienste sind bis $until am Limit. Verbinde einen weiteren unter Einstellungen, Modelle oder nutze ein Modell auf diesem Telefon.",
    )
    val noneConnected = t(
        "No free service is connected. Connect one in Settings, Models.", "Niciun serviciu gratuit nu este conectat. Conectează unul din Setări, Modele.",
        "Kein kostenloser Dienst ist verbunden. Verbinde einen unter Einstellungen, Modelle.",
    )
    val noneAnswered = t(
        "No free service answered. Check your internet connection and try again.", "Niciun serviciu gratuit nu a răspuns. Verifică internetul și încearcă din nou.",
        "Kein kostenloser Dienst hat geantwortet. Prüfe deine Internetverbindung und versuche es erneut.",
    )
    val tooLarge = t(
        "This conversation is too long for the connected free services. Connect OpenRouter or Gemini in Settings, Models.",
        "Conversația este prea lungă pentru serviciile gratuite conectate. Conectează OpenRouter sau Gemini din Setări, Modele.",
        "Diese Unterhaltung ist zu lang für die verbundenen kostenlosen Dienste. Verbinde OpenRouter oder Gemini unter Einstellungen, Modelle.",
    )
    val notAllowed = t(
        "The free services need your consent and an internet connection. Send the message again from the chat.",
        "Serviciile gratuite au nevoie de acordul tău și de internet. Trimite din nou mesajul din chat.",
        "Die kostenlosen Dienste brauchen deine Zustimmung und eine Internetverbindung. Sende die Nachricht erneut im Chat.",
    )

    private fun de(count: Int) = if (count == 0 || count % 100 in 1..19) "" else " de"
}
