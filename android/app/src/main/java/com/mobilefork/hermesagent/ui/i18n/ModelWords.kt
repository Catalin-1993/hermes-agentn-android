package com.mobilefork.hermesagent.ui.i18n

/** The words of Settings, Models: plain ones first, and the technical ones only where someone went looking for them. */
class ModelWords(languageTag: String) {
    private val lang = when (languageTag.substringBefore('-').lowercase()) {
        "ro" -> 1
        "de" -> 2
        else -> 0
    }
    private fun t(en: String, ro: String, de: String) = when (lang) { 1 -> ro; 2 -> de; else -> en }

    // Cloud.
    val free = t("Free", "Gratuite", "Kostenlos")
    val ownKey = t("With your own key", "Cu cheia ta", "Mit eigenem Schlüssel")
    val more = t("More providers", "Alți furnizori", "Weitere Anbieter")
    val ownServer = t("Another server", "Alt server", "Anderer Server")
    val ownServerNote = t("Any address that speaks the OpenAI format", "Orice adresă în format OpenAI", "Jede Adresse im OpenAI-Format")
    val inUse = t("In use", "În folosire", "In Verwendung")
    val key = t("Key", "Cheie", "Schlüssel")
    val keySaved = t("Saved. Paste a new one to replace it.", "Salvată. Lipește una nouă ca să o înlocuiești.", "Gespeichert. Zum Ersetzen einen neuen einfügen.")
    val getKey = t("Get a key", "Ia o cheie", "Schlüssel holen")
    val model = t("Model", "Model", "Modell")
    val address = t("Address", "Adresă", "Adresse")
    fun goesTo(url: String) = t("Messages go to $url", "Mesajele merg la $url", "Nachrichten gehen an $url")
    val use = t("Save and use", "Salvează și folosește", "Speichern und verwenden")
    fun suggested(model: String) = t("Use $model", "Folosește $model", "$model verwenden")
    val moreOptions = t("More options", "Mai multe opțiuni", "Weitere Optionen")

    // On this phone.
    fun phoneModel(id: String): String = when (id) {
        "qwen35-08b-q4km-gguf" -> t("Small and quick. A good first one.", "Mic și rapid. Bun pentru început.", "Klein und schnell. Gut für den Anfang.")
        "nanbeige4.2-3b-q4-k-m" -> t("Better answers, slower. Experimental.", "Răspunsuri mai bune, mai lent. Experimental.", "Bessere Antworten, langsamer. Experimentell.")
        "minicpm5-1b-fable5-q4km-gguf" -> t("Thinks before it answers.", "Gândește înainte să răspundă.", "Denkt nach, bevor es antwortet.")
        "minicpm5-1b-web-litert-lm" -> t("Light, made for phones.", "Ușor, făcut pentru telefoane.", "Leicht, für Telefone gemacht.")
        "vibethinker-3b-litert-lm" -> t("Strong at reasoning. Needs a lot of memory.", "Bun la raționament. Cere multă memorie.", "Stark im Denken. Braucht viel Speicher.")
        else -> ""
    }
    val phoneNote = t("Free, private, and works without internet.", "Gratuit, privat și merge fără internet.", "Kostenlos, privat und ohne Internet nutzbar.")
    val download = t("Download and use", "Descarcă și folosește", "Herunterladen und verwenden")
    val downloading = t("Downloading", "Se descarcă", "Wird geladen")
    val waiting = t("Waiting for Wi-Fi", "Așteaptă Wi-Fi", "Wartet auf WLAN")
    val ready = t("Ready", "Gata", "Bereit")
    val failed = t("Did not finish", "Nu s-a terminat", "Nicht fertig geworden")
    val useIt = t("Use this model", "Folosește modelul", "Dieses Modell verwenden")
    val startIt = t("Start it", "Pornește-l", "Starten")
    val moreModels = t("More models", "Mai multe modele", "Weitere Modelle")
    val details = t("Details", "Detalii", "Details")
    val file = t("File", "Fișier", "Datei")
    val size = t("Size", "Mărime", "Größe")
    val kind = t("Kind", "Tip", "Art")
    val source = t("Source", "Sursă", "Quelle")
    val version = t("Version", "Versiune", "Version")
    val check = t("Checksum", "Sumă de control", "Prüfsumme")
    val place = t("Place on the phone", "Locul pe telefon", "Ort auf dem Telefon")
    val options = t("Download options", "Opțiuni de descărcare", "Downloadoptionen")
    val wifiOnly = t("Only on Wi-Fi", "Doar pe Wi-Fi", "Nur über WLAN")
    val wifiOnlyNote = t("Large models wait until you are on Wi-Fi.", "Modelele mari așteaptă până ești pe Wi-Fi.", "Große Modelle warten auf WLAN.")
    val refresh = t("Check the downloads again", "Verifică din nou descărcările", "Downloads erneut prüfen")
    val offline = t("Airplane mode is on in the app, so nothing can be downloaded.", "Modul avion din aplicație e pornit, deci nu se poate descărca nimic.", "Der Flugmodus der App ist an, daher ist kein Download möglich.")

    // Voice.
    val speaks = t("Reads answers aloud", "Citește răspunsurile", "Liest Antworten vor")
    val phoneVoice = t("The phone's voice", "Vocea telefonului", "Stimme des Telefons")
    val phoneVoiceNote = t("Works right away", "Merge imediat", "Sofort nutzbar")
    fun speaksLanguages(names: List<String>) = when {
        names.size <= 2 -> names.joinToString(", ") { it.replaceFirstChar(Char::uppercase) }
        else -> t("${names.size} languages", if (names.size < 20) "${names.size} limbi" else "${names.size} de limbi", "${names.size} Sprachen")
    }
    val elevenNote = t("The most natural, online, with a key", "Cea mai naturală, online, cu o cheie", "Am natürlichsten, online, mit Schlüssel")
    val useVoice = t("Use this voice", "Folosește vocea", "Diese Stimme verwenden")
    val useForMic = t("Use it for the microphone", "Folosește la microfon", "Für das Mikrofon verwenden")
    val speed = t("Speed", "Viteză", "Tempo")
    val listens = t("Understands what you say", "Înțelege ce spui", "Versteht, was du sagst")
    val spokenLanguage = t("Language you speak", "Limba în care vorbești", "Sprache, die du sprichst")
    val automatic = t("Automatic", "Automat", "Automatisch")
    val automaticNote = t("Notices which language you are speaking", "Observă în ce limbă vorbești", "Merkt, welche Sprache du sprichst")
    val hearing = t("Understand you offline", "Te înțelege fără internet", "Versteht dich offline")
    val hearingNote = t("Private, in 25 languages", "Privat, în 25 de limbi", "Privat, in 25 Sprachen")
    val noticing = t("Notice when you start and stop", "Observă când începi și când te oprești", "Merken, wann du beginnst und aufhörst")
    val noticingNote = t("For talking hands-free", "Pentru vorbit fără mâini", "Für freihändiges Sprechen")
    val getIt = t("Download", "Descarcă", "Herunterladen")
    val remove = t("Remove from this phone", "Șterge de pe telefon", "Vom Telefon entfernen")
    val stopDownload = t("Stop the download", "Oprește descărcarea", "Download stoppen")
    val unpacking = t("Almost ready", "Aproape gata", "Fast fertig")
    val listen = t("Listen", "Ascultă", "Anhören")
    val stop = t("Stop", "Oprește", "Stopp")
    val voiceId = t("Voice ID", "ID-ul vocii", "Stimmen-ID")
    val save = t("Save", "Salvează", "Speichern")
    val speaker = t("Speaker", "Vorbitor", "Sprecher")

    // Advanced.
    val answers = t("Answers", "Răspunsuri", "Antworten")
    val answerStyle = t("How it answers", "Cum răspunde", "Wie es antwortet")
    val answerStyleNote = t("Length, creativity, instructions", "Lungime, creativitate, instrucțiuni", "Länge, Kreativität, Anweisungen")
    val engine = t("On this phone", "Pe telefon", "Auf diesem Telefon")
    val speedEngine = t("Speed and engine", "Viteză și motor", "Tempo und Engine")
    val speedEngineNote = t("What runs the models on this phone", "Ce rulează modelele de pe telefon", "Was die Modelle auf dem Telefon ausführt")
    val expert = t("Expert settings", "Setări pentru experți", "Experteneinstellungen")
    val expertNote = t("Only if you know llama.cpp", "Doar dacă știi llama.cpp", "Nur, wenn du llama.cpp kennst")
    val connections = t("Connections", "Conexiuni", "Verbindungen")
    val computer = t("Your computer", "Calculatorul tău", "Dein Computer")
    val computerNote = t("Continue its conversations here", "Continuă aici conversațiile de pe el", "Seine Unterhaltungen hier fortsetzen")
    val share = t("Share with other apps", "Folosește-l din alte aplicații", "Mit anderen Apps teilen")
    val shareNote = t("They can use this agent too", "Pot folosi și ele acest agent", "Sie können diesen Agenten auch nutzen")
    val help = t("Help", "Ajutor", "Hilfe")
    val report = t("Save a problem report", "Salvează un raport de probleme", "Problembericht speichern")
    val reportNote = t("A file you can send when something fails", "Un fișier pe care îl trimiți când ceva nu merge", "Eine Datei, die du bei Problemen senden kannst")
    val creativity = t("Creativity", "Creativitate", "Kreativität")
    val creativityNote = t("Low is exact, high is inventive", "Jos e exact, sus e inventiv", "Niedrig ist genau, hoch ist einfallsreich")
    val alsoCloud = t("Also for cloud models", "Și pentru modelele din cloud", "Auch für Cloud-Modelle")
    val alsoCloudNote = t("Off, each service uses its own.", "Oprit, fiecare serviciu le folosește pe ale lui.", "Aus: Jeder Dienst nutzt seine eigenen.")
    val cloudOnly = t("Cloud only", "Doar cloud", "Nur Cloud")
    val shareStart = t("Get the address", "Arată adresa", "Adresse anzeigen")
    val shareOff = t("Get an address and a key, then paste them in the other app.", "Primești o adresă și o cheie, apoi le lipești în cealaltă aplicație.", "Du erhältst Adresse und Schlüssel und fügst sie in der anderen App ein.")
    val length = t("Longest answer", "Cel mai lung răspuns", "Längste Antwort")
    val memory = t("How much of the chat it keeps in mind", "Cât din conversație ține minte", "Wie viel vom Chat es sich merkt")
    val instructions = t("Instructions", "Instrucțiuni", "Anweisungen")
    val fineTuning = t("Fine tuning", "Reglaje fine", "Feinabstimmung")
}
