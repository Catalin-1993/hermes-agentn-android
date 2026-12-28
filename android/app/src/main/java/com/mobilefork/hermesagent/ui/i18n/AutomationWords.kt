package com.mobilefork.hermesagent.ui.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.teach.TeachAct
import com.mobilefork.hermesagent.teach.TeachStep
import com.mobilefork.hermesagent.teach.shownAddress

/**
 * The words of Automations (routines and workflows), the same ones Brain uses on the Mac, in English,
 * Romanian and German. Each line holds its three languages, so none of them can be forgotten.
 */
class AutomationWords(languageTag: String) {
    private val lang = when (languageTag.substringBefore('-').lowercase()) {
        "ro" -> 1
        "de" -> 2
        else -> 0
    }
    private fun t(en: String, ro: String, de: String) = when (lang) { 1 -> ro; 2 -> de; else -> en }

    val locale: java.util.Locale = when (lang) { 1 -> java.util.Locale("ro", "RO"); 2 -> java.util.Locale.GERMANY; else -> java.util.Locale.US }

    // The page
    val title = t("Automations", "Automatizări", "Automatisierungen")
    val newAutomation = t("New automation", "Automatizare nouă", "Neue Automatisierung")
    val showIt = t("Show it in the browser", "Arată în browser", "Im Browser zeigen")
    val showItHint = t("Do the task once; the agent learns the steps.", "Fă sarcina o dată; agentul învață pașii.", "Erledige die Aufgabe einmal; der Agent lernt die Schritte.")
    val whenToRun = t("When should it run?", "Când să ruleze?", "Wann soll es laufen?")
    val onSchedule = t("On a schedule", "După un program", "Nach Zeitplan")
    val onScheduleHint = t("Pick the days and the time. It joins your automations.", "Alegi zilele și ora. Apare la automatizările tale.", "Wähle Tage und Uhrzeit. Es kommt zu deinen Automatisierungen.")
    val whenAsked = t("Only when I ask", "Doar când cer eu", "Nur wenn ich darum bitte")
    val whenAskedHint = t("The agent keeps it as a skill you can ask for in chat.", "Agentul o păstrează ca abilitate, pe care o ceri în chat.", "Der Agent behält es als Skill, den du im Chat abrufen kannst.")

    // Showing it in the browser
    val teachHint = t("Press Record, then do the task as you normally would.", "Apasă Înregistrează, apoi fă sarcina ca de obicei.", "Tippe auf Aufnehmen und erledige die Aufgabe wie gewohnt.")
    val teachSearch = t("Search or type an address", "Caută sau scrie o adresă", "Suchen oder Adresse eingeben")
    val teachRecord = t("Record", "Înregistrează", "Aufnehmen")
    val teachRecording = t("Recording · Stop", "Înregistrez · Stop", "Aufnahme · Stopp")
    val teachUndo = t("Remove the last step", "Scoate ultimul pas", "Letzten Schritt entfernen")
    val teachFinish = t("Teach the agent", "Învață agentul", "Dem Agenten beibringen")
    val planning = t("Making the plan…", "Fac planul…", "Ich mache den Plan…")
    fun planningHint(steps: Int) = when (lang) {
        1 -> "Agentul citește ${if (steps == 1) "pasul arătat" else "cei $steps pași arătați"}."
        2 -> "Der Agent liest ${if (steps == 1) "den gezeigten Schritt" else "die $steps gezeigten Schritte"}."
        else -> "The agent is reading the ${if (steps == 1) "step" else "$steps steps"} you showed."
    }
    val planFailed = t("The agent could not write the plan now, so these are your steps as you did them.", "Agentul n-a putut scrie planul acum, așa că aceștia sunt pașii tăi, așa cum i-ai făcut.", "Der Agent konnte den Plan gerade nicht schreiben, hier sind deine Schritte, wie du sie gemacht hast.")
    val planAgain = t("Try again", "Încearcă din nou", "Erneut versuchen")
    val planEnd = t("At the end", "La final", "Am Ende")
    val planNote = t("Anything to add? (optional)", "Mai ai ceva de adăugat? (opțional)", "Noch etwas hinzufügen? (optional)")
    fun quoted(name: String) = t("“$name”", "„$name”", "„$name“")
    fun pressAlone(buttons: String) = t("Press $buttons without asking", "Apasă $buttons fără să întrebe", "$buttons ohne Rückfrage drücken")
    val pressAloneHint = t("When it runs by itself. Payments and deletions always ask you.", "Când rulează singură. Plățile și ștergerile te întreabă mereu.", "Wenn es von selbst läuft. Zahlungen und Löschungen fragen dich immer.")
    val leaveShowing = t("Leave without teaching?", "Ieși fără să-l înveți?", "Ohne Beibringen verlassen?")
    val leaveShowingHint = t("The steps recorded so far are lost.", "Pașii înregistrați până acum se pierd.", "Die bisher aufgenommenen Schritte gehen verloren.")
    val leave = t("Leave", "Ieși", "Verlassen")
    fun learned(name: String) = t("Learned: $name", "Învățat: $name", "Gelernt: $name")
    fun keepShown(name: String) = t("Keep this as a skill called “$name”, so I can ask you for it by name:", "Păstrează asta ca abilitate, cu numele „$name”, ca să ți-o pot cere după nume:", "Behalte das als Skill namens „$name“, damit ich dich danach fragen kann:")
    fun askForShown(name: String) = t("Do “$name” now", "Fă acum „$name”", "Mach jetzt „$name“")
    val tryShown = t("Try it now", "Încearcă acum", "Jetzt ausprobieren")
    val watchShown = t("Working in the browser", "Lucrează în browser", "Arbeitet im Browser")

    /** A recorded step in a few words, as the person reads it. */
    fun shownStep(step: TeachStep): String {
        val name = step.label.take(60)
        val on = if (name.isBlank()) t("the page", "pagină", "der Seite") else quoted(name)
        return when (step.act) {
            TeachAct.Open -> t("Open", "Deschide", "Öffne") + " " + shownAddress(step.url)
            TeachAct.Click -> t("Press $on", "Apasă $on", "Drücke $on")
            TeachAct.Type -> if (step.secret) t("You sign in ($on)", "Te autentifici tu ($on)", "Du meldest dich an ($on)")
                else t("Type “${step.value.take(60)}” in $on", "Scrie „${step.value.take(60)}” în $on", "Schreibe „${step.value.take(60)}“ in $on")
            TeachAct.Choose -> t("Choose “${step.value.take(60)}” in $on", "Alege „${step.value.take(60)}” în $on", "Wähle „${step.value.take(60)}“ in $on")
            TeachAct.Check -> if (step.value == "off") t("Clear $on", "Debifează $on", "Entferne den Haken bei $on") else t("Tick $on", "Bifează $on", "Setze den Haken bei $on")
            TeachAct.Press -> t("Press Enter in $on", "Apasă Enter în $on", "Drücke Enter in $on")
            TeachAct.Scroll -> if (step.value == "up") t("Scroll up", "Derulează în sus", "Scrolle nach oben") else t("Scroll down", "Derulează în jos", "Scrolle nach unten")
            TeachAct.Back -> t("Go back", "Înapoi", "Zurück")
            TeachAct.File -> t("You pick a file", "Alegi tu un fișier", "Du wählst eine Datei")
            TeachAct.Frame -> t("Tap inside $on", "Apasă înăuntru, în $on", "Tippe innerhalb von $on")
        }
    }
    val newRoutine = t("New routine", "Rutină nouă", "Neue Routine")
    val newWorkflow = t("New workflow", "Workflow nou", "Neuer Workflow")
    val startTitle = t("What do you want to automate?", "Ce vrei să automatizezi?", "Was möchtest du automatisieren?")
    val startHint = t(
        "Just say it in the chat below: what it should do, and when. The agent builds it and asks for the rest.",
        "Spune în chatul de jos ce să facă și când. Agentul o construiește și întreabă restul.",
        "Sag es einfach unten im Chat: was sie tun soll und wann. Der Agent baut sie und fragt den Rest.",
    )
    val orStartFrom = t("Or start from", "Sau pornește de la", "Oder beginne mit")
    val newHint = t("You can also just describe it in the chat bar.", "O poți și descrie direct în bara de chat.", "Du kannst sie auch einfach im Chat beschreiben.")
    val routine = t("Routine", "Rutină", "Routine")
    val routineHint = t("One task on a schedule, blank or from a template.", "O sarcină după un program, de la zero sau dintr-un șablon.", "Eine Aufgabe nach Zeitplan, leer oder aus einer Vorlage.")
    val fullWorkflowHint = t("Several linked steps, with checks and approvals.", "Mai mulți pași legați, cu verificări și aprobări.", "Mehrere verbundene Schritte mit Prüfungen und Freigaben.")
    val search = t("Search", "Caută", "Suchen")
    val noMatch = t("Nothing matches.", "Nimic nu se potrivește.", "Nichts passt.")
    val sortRecent = t("Recent", "Recente", "Zuletzt")
    val sortName = t("Name", "Nume", "Name")
    val routines = t("Routines", "Rutine", "Routinen")
    val workflows = t("Workflows", "Workflow-uri", "Workflows")
    val untitled = t("Untitled", "Fără nume", "Unbenannt")
    val never = t("never run", "nerulat", "nie gelaufen")
    fun steps(n: Int) = when (lang) { 1 -> if (n == 1) "1 pas" else "$n pași"; 2 -> if (n == 1) "1 Schritt" else "$n Schritte"; else -> if (n == 1) "1 step" else "$n steps" }
    val import = t("Import", "Importă", "Importieren")
    fun imported(name: String) = t("“$name” was imported.", "„$name” a fost importat.", "„$name“ wurde importiert.")
    val importFailed = t("The file is not an exported Brain workflow.", "Fișierul nu e un workflow Brain exportat.", "Die Datei ist kein exportierter Brain-Workflow.")
    val export = t("Export as file", "Exportă ca fișier", "Als Datei exportieren")
    val exported = t("The workflow was exported. Runs and versions are not included.", "Workflow-ul a fost exportat. Rulările și versiunile nu sunt incluse.", "Der Workflow wurde exportiert. Läufe und Versionen sind nicht enthalten.")
    val close = t("Close", "Închide", "Schließen")
    val back = t("Back", "Înapoi", "Zurück")
    val more = t("More", "Mai mult", "Mehr")
    val rename = t("Rename", "Redenumește", "Umbenennen")
    val save = t("Save", "Salvează", "Speichern")
    val cancel = t("Cancel", "Anulează", "Abbrechen")
    val delete = t("Delete", "Șterge", "Löschen")
    val duplicate = t("Duplicate", "Duplică", "Duplizieren")
    val saved = t("Saved", "Salvat", "Gespeichert")
    val forAgent = t("For this agent", "Pentru acest agent", "Für diesen Agenten")
    val openAll = t("All automations", "Toate automatizările", "Alle Automatisierungen")
    val agentRoutinesEmpty = t("No routines for this agent yet", "Nicio rutină pentru acest agent deocamdată", "Noch keine Routinen für diesen Agenten")
    val agentWorkflowsEmpty = t("No workflows with this agent yet", "Niciun workflow cu acest agent deocamdată", "Noch keine Workflows mit diesem Agenten")

    // Workflow editor
    val add = t("Add", "Adaugă", "Hinzufügen")
    val run = t("Run", "Rulează", "Ausführen")
    val runFrom = t("Run from here", "Rulează de aici", "Ab hier ausführen")
    val runOnly = t("Only this step", "Doar acest pas", "Nur diesen Schritt")
    val runs = t("Runs", "Rulări", "Läufe")
    val settings = t("Settings", "Setări", "Einstellungen")
    val versions = t("Versions", "Versiuni", "Versionen")
    val undo = t("Undo", "Anulează", "Rückgängig")
    val redo = t("Redo", "Refă", "Wiederholen")
    val fit = t("Fit", "Încadrează", "Einpassen")
    val zoomIn = t("Zoom in", "Mărește", "Vergrößern")
    val zoomOut = t("Zoom out", "Micșorează", "Verkleinern")
    val addStep = t("Add a step", "Adaugă un pas", "Schritt hinzufügen")
    val addSteps = t("Steps", "Pași", "Schritte")
    val addVisual = t("On the canvas", "Pe canvas", "Auf der Arbeitsfläche")
    fun linkedAfter(name: String) = t("Linked after “$name”", "Se leagă după „$name”", "Verbunden nach „$name“")
    val linkHint = t("Then tap the step it leads to.", "Apoi atingi pasul spre care duce.", "Dann tippst du auf den nächsten Schritt.")
    val linkPickExisting = t("Link to a step that is already there", "Leagă de un pas care există deja", "Mit einem vorhandenen Schritt verbinden")
    val linkPick = t("Now tap the step this one leads to", "Acum atinge pasul spre care duce", "Tippe jetzt auf den nächsten Schritt")
    val linkSelected = t("Link selected", "Legătură selectată", "Verbindung ausgewählt")
    val deleteLink = t("Delete link", "Șterge legătura", "Verbindung löschen")
    val deleteWorkflow = t("Delete workflow", "Șterge workflow-ul", "Workflow löschen")
    val duplicateWorkflow = t("Duplicate workflow", "Duplică workflow-ul", "Workflow duplizieren")
    fun confirmDelete(name: String) = t("Delete “$name”?", "Ștergi „$name”?", "„$name“ löschen?")
    val confirmDeleteHint = t("All its runs and versions are deleted too. This cannot be undone.", "Se șterg și toate rulările și versiunile lui. Nu se poate anula.", "Alle Läufe und Versionen werden ebenfalls gelöscht. Das lässt sich nicht rückgängig machen.")
    val problems = t("To fix", "De rezolvat", "Zu beheben")
    val workflow = t("Workflow", "Workflow", "Workflow")
    val name = t("Name", "Nume", "Name")
    val description = t("Description", "Descriere", "Beschreibung")
    val descriptionPlaceholder = t("What the workflow does, in short", "Ce face workflow-ul, pe scurt", "Was der Workflow tut, kurz")
    val stepTitle = t("Title", "Titlu", "Titel")
    val deleteStep = t("Delete step", "Șterge pasul", "Schritt löschen")
    val duplicateStep = t("Duplicate step", "Duplică pasul", "Schritt duplizieren")
    val references = t("References", "Referințe", "Verweise")
    val refsHelp = t("{{input}} · {{input.field}} · {{steps.<id>.output}} · {{trigger.type}} · {{date}} · {{time}}", "{{input}} · {{input.câmp}} · {{steps.<id>.output}} · {{trigger.type}} · {{date}} · {{time}}", "{{input}} · {{input.feld}} · {{steps.<id>.output}} · {{trigger.type}} · {{date}} · {{time}}")
    fun stepId(id: String) = t("Step ID: $id", "ID pas: $id", "Schritt-ID: $id")
    val whenTitle = t("When to use it", "Când îl folosești", "Wann man ihn nutzt")
    val whenLines = listOf(
        t("A process of several steps that depend on each other, with a checkpoint (an approval).", "Un proces cu mai mulți pași care depind unul de altul, cu un punct de verificare (o aprobare).", "Ein Prozess aus mehreren voneinander abhängigen Schritten, mit einem Kontrollpunkt (einer Freigabe)."),
        t("A source (schedule or another workflow) linked to an action or a notification.", "O sursă (program sau alt workflow) legată de o acțiune sau o notificare.", "Eine Quelle (Zeitplan oder anderer Workflow), verbunden mit einer Aktion oder Benachrichtigung."),
        t("For a repeated job with a single step, a routine is enough.", "Pentru o sarcină repetată, cu un singur pas, ajunge o rutină.", "Für eine wiederholte Aufgabe mit einem Schritt reicht eine Routine."),
    )

    fun kind(kind: NodeKind): String = when (kind) {
        NodeKind.Trigger -> t("Trigger", "Declanșator", "Auslöser")
        NodeKind.Agent -> "Agent"
        NodeKind.Llm -> "LLM"
        NodeKind.Image -> t("Image", "Imagine", "Bild")
        NodeKind.Video -> "Video"
        NodeKind.Condition -> t("Condition", "Condiție", "Bedingung")
        NodeKind.Approval -> t("Approval", "Aprobare", "Freigabe")
        NodeKind.Answer -> t("Answer", "Răspuns", "Antwort")
        NodeKind.Output -> t("Output", "Ieșire", "Ausgabe")
        NodeKind.Text -> "Text"
        NodeKind.Note -> t("Note", "Notă", "Notiz")
        NodeKind.Shape -> t("Shape", "Formă", "Form")
    }

    fun kindHint(kind: NodeKind): String = when (kind) {
        NodeKind.Trigger -> t("What starts the workflow.", "Ce pornește workflow-ul.", "Was den Workflow startet.")
        NodeKind.Agent -> t("Sends the task to an agent.", "Trimite sarcina unui agent.", "Schickt die Aufgabe an einen Agenten.")
        NodeKind.Llm -> t("A prompt to a model, with an optional system prompt.", "Un prompt către un model, cu system prompt opțional.", "Ein Prompt an ein Modell, mit optionalem System-Prompt.")
        NodeKind.Image -> t("Generates or edits an image.", "Generează sau modifică o imagine.", "Erzeugt oder bearbeitet ein Bild.")
        NodeKind.Video -> t("Generates a video, from text or from an image.", "Generează un video, din text sau dintr-o imagine.", "Erzeugt ein Video, aus Text oder aus einem Bild.")
        NodeKind.Condition -> t("Yes / No branch by a rule.", "Ramificație Da / Nu după o regulă.", "Ja/Nein-Verzweigung nach einer Regel.")
        NodeKind.Approval -> t("Stops the flow until you confirm.", "Oprește fluxul până confirmi.", "Hält den Ablauf an, bis du bestätigst.")
        NodeKind.Answer -> t("Asks for fields you fill in.", "Cere câmpuri pe care le completezi tu.", "Fragt Felder ab, die du ausfüllst.")
        NodeKind.Output -> t("A notification or a message on a channel.", "O notificare sau un mesaj pe un canal.", "Eine Benachrichtigung oder eine Nachricht in einem Kanal.")
        NodeKind.Text -> t("A heading on the canvas.", "Un titlu pe canvas.", "Eine Überschrift auf der Arbeitsfläche.")
        NodeKind.Note -> t("A sticky note on the canvas.", "O notă lipită pe canvas.", "Eine Haftnotiz auf der Arbeitsfläche.")
        NodeKind.Shape -> t("A frame that groups steps.", "Un chenar care grupează pași.", "Ein Rahmen, der Schritte gruppiert.")
    }

    fun trigger(type: String): String = when (type) {
        "manual" -> t("Manual", "Manual", "Manuell")
        "schedule" -> t("Schedule", "Program", "Zeitplan")
        "workflow" -> "Workflow"
        "webhook" -> "Webhook"
        "github" -> "GitHub"
        "discord" -> "Discord"
        "telegram" -> "Telegram"
        "slack" -> "Slack"
        else -> type
    }
    val triggerStart = t("Start", "Pornire", "Start")
    val triggerEvent = t("Event", "Eveniment", "Ereignis")
    val triggerMessage = t("Message", "Mesaj", "Nachricht")
    val onComputer = t("These start from Brain's gateway, which runs on your computer. On the phone the workflow keeps them, and runs them when you press Run.", "Acestea pornesc din gateway-ul Brain, care rulează pe calculator. Pe telefon workflow-ul le păstrează și rulează când apeși Rulează.", "Diese starten über das Gateway von Brain auf deinem Computer. Auf dem Handy behält der Workflow sie und läuft, wenn du Ausführen drückst.")
    val afterSource = t("After the workflow", "După workflow-ul", "Nach dem Workflow")
    val afterAny = t("Any other workflow", "Oricare alt workflow", "Jeder andere Workflow")
    val afterWhen = t("When", "Când", "Wenn")
    fun outcome(key: String) = when (key) {
        "failed" -> t("It fails", "Eșuează", "Er scheitert")
        "finished" -> t("It finishes (either way)", "Se termină (oricum)", "Er endet (egal wie)")
        else -> t("It succeeds", "Reușește", "Er gelingt")
    }
    val afterHint = t("Starts on its own when the other workflow ends. Its last result arrives here as {{trigger.body}}.", "Pornește singur când celălalt workflow se termină. Ultimul lui rezultat ajunge aici ca {{trigger.body}}.", "Startet von selbst, wenn der andere Workflow endet. Sein letztes Ergebnis kommt hier als {{trigger.body}} an.")
    val repeat = t("Repeat", "Repetă", "Wiederholen")
    fun scheduleMode(mode: String) = when (mode) {
        "weekdays" -> t("On weekdays", "În zilele lucrătoare", "An Werktagen")
        "weekly" -> t("Weekly", "Săptămânal", "Wöchentlich")
        "hourly" -> t("Every hour", "Din oră în oră", "Stündlich")
        "cron" -> "Cron"
        else -> t("Daily", "Zilnic", "Täglich")
    }
    val time = t("Time", "Ora", "Uhrzeit")
    val day = t("Day", "Ziua", "Tag")
    val minute = t("Minute", "Minutul", "Minute")
    val cron = t("Cron expression", "Expresie cron", "Cron-Ausdruck")
    val cronHint = t("minute hour day month day-of-week, for example 0 9 * * 1-5", "minut oră zi lună zi-a-săptămânii, de exemplu 0 9 * * 1-5", "Minute Stunde Tag Monat Wochentag, zum Beispiel 0 9 * * 1-5")
    fun nextRun(whenText: String) = t("Next run: $whenText", "Următoarea rulare: $whenText", "Nächster Lauf: $whenText")
    val weekdays = when (lang) {
        1 -> listOf("Luni", "Marți", "Miercuri", "Joi", "Vineri", "Sâmbătă", "Duminică")
        2 -> listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")
        else -> listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    }

    val agent = "Agent"
    val mainAgent = t("Main agent", "Agentul principal", "Hauptagent")
    val task = t("Task", "Sarcina", "Aufgabe")
    val taskPlaceholder = t("What the agent must do. Use {{input}} for what the previous step gave.", "Ce trebuie să facă agentul. Poți folosi {{input}} pentru ce a dat pasul anterior.", "Was der Agent tun soll. Nutze {{input}} für das, was der vorige Schritt geliefert hat.")
    val timeout = t("Limit (minutes)", "Limită (minute)", "Limit (Minuten)")
    val prompt = "Prompt"
    val promptPlaceholder = t("What you ask the model. {{input}} is the previous step's output.", "Ce îi ceri modelului. {{input}} e ieșirea pasului anterior.", "Was du das Modell fragst. {{input}} ist die Ausgabe des vorigen Schritts.")
    val system = t("System prompt (optional)", "System prompt (opțional)", "System-Prompt (optional)")
    val systemPlaceholder = t("How the model should answer", "Cum să răspundă modelul", "Wie das Modell antworten soll")
    val model = t("Model (optional)", "Model (opțional)", "Modell (optional)")
    val modelPlaceholder = t("Empty = the active model", "Gol = modelul activ", "Leer = das aktive Modell")
    val jsonOut = t("JSON answer", "Răspuns JSON", "JSON-Antwort")
    val jsonHint = t("Its fields can be read by a Condition: priority = high", "Câmpurile lui pot fi citite de o Condiție: prioritate = ridicată", "Ihre Felder kann eine Bedingung lesen: prioritaet = hoch")
    val rule = t("Rule", "Regula", "Regel")
    val rulePlaceholder = t("priority = high and count > 2", "prioritate = ridicată și număr > 2", "prioritaet = hoch and anzahl > 2")
    val ruleHelp = t("Compares fields of the previous step's output: =, !=, >, >=, <, <=, contains; join with and / or / not, group with parentheses.", "Compară câmpuri din ieșirea pasului anterior: =, !=, >, >=, <, <=, conține; leagă cu și / sau / nu, grupează cu paranteze.", "Vergleicht Felder aus der Ausgabe des vorigen Schritts: =, !=, >, >=, <, <=, contains; verbinde mit and / or / not, gruppiere mit Klammern.")
    val ruleOk = t("The rule reads correctly.", "Regula se citește corect.", "Die Regel ist lesbar.")
    val branches = t("The Yes branch leaves from the upper dot, the No branch from the lower one.", "Ramura Da pleacă din punctul de sus, ramura Nu din cel de jos.", "Der Ja-Zweig geht vom oberen Punkt aus, der Nein-Zweig vom unteren.")
    val yes = t("Yes", "Da", "Ja")
    val no = t("No", "Nu", "Nein")
    val message = t("Message", "Mesajul", "Nachricht")
    val approvalPlaceholder = t("What you approve at this step", "Ce aprobi la acest pas", "Was du bei diesem Schritt freigibst")
    val answerPlaceholder = t("What you are asked at this step", "Ce ți se cere la acest pas", "Was bei diesem Schritt von dir verlangt wird")
    val fields = t("Fields", "Câmpuri", "Felder")
    val addField = t("Add field", "Adaugă câmp", "Feld hinzufügen")
    val fieldLabel = t("Label", "Eticheta", "Beschriftung")
    val fieldOptions = t("Options, separated by commas (empty = free list)", "Opțiuni, separate prin virgulă (gol = listă liberă)", "Optionen, durch Kommas getrennt (leer = freie Liste)")
    val required = t("Required", "Obligatoriu", "Pflichtfeld")
    val removeField = t("Remove the field", "Scoate câmpul", "Feld entfernen")
    fun fieldType(type: String) = when (type) {
        "number" -> t("Number", "Număr", "Zahl")
        "boolean" -> t("Yes / No", "Da / Nu", "Ja / Nein")
        "list" -> t("List", "Listă", "Liste")
        else -> "Text"
    }
    fun newField(n: Int) = t("Field $n", "Câmp $n", "Feld $n")
    val answerLabel = t("Answer", "Răspuns", "Antwort")
    val textTitle = t("Title", "Titlu", "Titel")
    val channel = t("Channel", "Canal", "Kanal")
    fun channelName(key: String) = when (key) {
        "notification" -> t("Phone notification", "Notificare pe telefon", "Benachrichtigung auf dem Handy")
        "chat" -> t("Reply in the conversation", "Răspuns în conversație", "Antwort in der Unterhaltung")
        "github" -> "GitHub"
        "discord" -> "Discord"
        "telegram" -> "Telegram"
        "slack" -> "Slack"
        else -> key
    }
    val channelComputer = t("This channel is sent by Brain on your computer. On the phone, choose the notification.", "Canalul acesta îl trimite Brain de pe calculator. Pe telefon, alege notificarea.", "Diesen Kanal sendet Brain auf deinem Computer. Wähle auf dem Handy die Benachrichtigung.")
    val target = t("Destination", "Destinație", "Ziel")
    val outputPlaceholder = t("What it sends. Empty = the previous step's output.", "Ce trimite. Gol = ieșirea pasului anterior.", "Was gesendet wird. Leer = die Ausgabe des vorigen Schritts.")
    val mediaPrompt = t("What to generate", "Ce să genereze", "Was erzeugt werden soll")
    val mediaPlaceholder = t("Describe it. Empty = the previous step's output.", "Descrie. Gol = ieșirea pasului anterior.", "Beschreibe es. Leer = die Ausgabe des vorigen Schritts.")
    val mediaSource = t("Starting image (optional)", "Imagine de pornire (opțional)", "Ausgangsbild (optional)")
    val mediaSourcePlaceholder = t("{{steps.<id>.image}}, a URL or a path", "{{steps.<id>.image}}, un URL sau o cale", "{{steps.<id>.image}}, eine URL oder ein Pfad")
    val mediaHint = t("Uses the image and video tools set up for the main agent.", "Folosește uneltele de imagine și video configurate pentru agentul principal.", "Nutzt die für den Hauptagenten eingerichteten Bild- und Video-Werkzeuge.")
    val aspect = t("Format", "Format", "Format")
    fun aspectName(key: String) = when (key) {
        "square" -> t("Square", "Pătrat", "Quadrat")
        "portrait" -> t("Portrait", "Portret", "Hochformat")
        "landscape" -> t("Landscape", "Peisaj", "Querformat")
        else -> key
    }
    val resolution = t("Resolution", "Rezoluție", "Auflösung")
    val duration = t("Length (seconds, 0 = provider's choice)", "Durată (secunde, 0 = cât alege furnizorul)", "Länge (Sekunden, 0 = Wahl des Anbieters)")
    val text = "Text"
    val size = t("Size", "Mărime", "Größe")
    val color = t("Color", "Culoare", "Farbe")
    val shape = t("Shape", "Formă", "Form")
    val label = t("Label", "Etichetă", "Beschriftung")
    fun colorName(key: String) = when (key) {
        "yellow" -> t("Yellow", "Galben", "Gelb")
        "green" -> t("Green", "Verde", "Grün")
        "blue" -> t("Blue", "Albastru", "Blau")
        "purple" -> t("Purple", "Mov", "Lila")
        "red" -> t("Red", "Roșu", "Rot")
        "orange" -> t("Orange", "Portocaliu", "Orange")
        else -> t("Neutral", "Neutru", "Neutral")
    }
    fun shapeName(key: String) = when (key) {
        "ellipse" -> t("Ellipse", "Elipsă", "Ellipse")
        "diamond" -> t("Diamond", "Romb", "Raute")
        else -> t("Rectangle", "Dreptunghi", "Rechteck")
    }

    // Card summaries
    fun summaryDaily(at: String) = t("Daily at $at", "Zilnic la $at", "Täglich um $at")
    fun summaryHourly(m: String) = t("Every hour, at minute $m", "Din oră în oră, la minutul $m", "Stündlich, zur Minute $m")
    fun summaryWeekdays(at: String) = t("Monday–Friday at $at", "Luni–vineri la $at", "Montag–Freitag um $at")
    fun summaryWeekly(d: String, at: String) = t("$d at $at", "$d la $at", "$d um $at")
    fun summaryAfter(name: String, whenText: String) = t("After $name · ${whenText.lowercase()}", "După $name · ${whenText.lowercase()}", "Nach $name · ${whenText.lowercase()}")
    val anyWorkflow = t("any workflow", "orice workflow", "jedem Workflow")
    val chosenWorkflow = t("a chosen workflow", "un workflow ales", "einem gewählten Workflow")
    val noTask = t("no task", "fără sarcină", "keine Aufgabe")
    val noFields = t("no fields", "fără câmpuri", "keine Felder")
    val awaitingConfirmation = t("Waits for your confirmation", "Așteaptă confirmarea ta", "Wartet auf deine Bestätigung")
    val noRule = t("no rule", "fără regulă", "keine Regel")
    val fromPrevious = t("from the previous step", "din pasul anterior", "aus dem vorigen Schritt")
    val activeModel = t("active model", "model activ", "aktives Modell")
    val noPrompt = t("no prompt", "fără prompt", "kein Prompt")

    fun problem(code: String, arg: String): String = when (code) {
        "rule_missing" -> t("Write the condition's rule.", "Scrie regula condiției.", "Schreibe die Regel der Bedingung.")
        "rule_empty" -> t("The rule is empty.", "Regula e goală.", "Die Regel ist leer.")
        "rule_unreadable" -> t("Cannot read the rule from “$arg”.", "Nu pot citi regula de la „$arg”.", "Die Regel ist ab „$arg“ nicht lesbar.")
        "rule_unknown" -> t("“$arg” in the rule is not understood.", "Nu înțeleg „$arg” din regulă.", "„$arg“ in der Regel ist unverständlich.")
        "rule_paren" -> t("The rule is missing “)”.", "Lipsește „)” din regulă.", "In der Regel fehlt „)“.")
        "rule_value" -> t("The rule ends before a value.", "Regula se termină înainte de o valoare.", "Die Regel endet vor einem Wert.")
        "agent_task" -> t("Write the agent's task.", "Scrie sarcina agentului.", "Schreibe die Aufgabe des Agenten.")
        "llm_prompt" -> t("Write the prompt.", "Scrie promptul.", "Schreibe den Prompt.")
        "answer_fields" -> t("Add at least one field.", "Adaugă cel puțin un câmp.", "Füge mindestens ein Feld hinzu.")
        "cron_missing" -> t("Write a cron expression (for example 0 9 * * 1-5).", "Scrie o expresie cron (de exemplu 0 9 * * 1-5).", "Schreibe einen Cron-Ausdruck (zum Beispiel 0 9 * * 1-5).")
        "cron_invalid" -> t("“$arg” is not a valid cron expression.", "„$arg” nu e o expresie cron validă.", "„$arg“ ist kein gültiger Cron-Ausdruck.")
        "trigger_computer" -> t("${trigger(arg)} starts only from Brain on a computer; on the phone, press Run.", "${trigger(arg)} pornește doar din Brain de pe calculator; pe telefon, apasă Rulează.", "${trigger(arg)} startet nur über Brain auf einem Computer; auf dem Handy drück Ausführen.")
        "channel_computer" -> t("${channelName(arg)} is sent only by Brain on a computer.", "${channelName(arg)} se trimite doar din Brain de pe calculator.", "${channelName(arg)} sendet nur Brain auf einem Computer.")
        else -> code
    }

    // Runs
    fun runStatus(status: String) = when (status) {
        "queued" -> t("Queued", "În coadă", "In der Warteschlange")
        "running" -> t("Running", "Rulează", "Läuft")
        "waiting" -> t("Waiting for you", "Te așteaptă", "Wartet auf dich")
        "succeeded" -> t("Succeeded", "Reușită", "Erfolgreich")
        "failed" -> t("Failed", "Eșuată", "Fehlgeschlagen")
        "cancelled" -> t("Stopped", "Oprită", "Gestoppt")
        "rejected" -> t("Rejected", "Respinsă", "Abgelehnt")
        else -> status
    }
    fun stepStatus(status: String) = when (status) {
        "pending" -> t("Pending", "În așteptare", "Ausstehend")
        "running" -> t("Running", "Rulează", "Läuft")
        "waiting" -> t("Waiting for you", "Te așteaptă", "Wartet auf dich")
        "succeeded" -> t("Done", "Gata", "Fertig")
        "failed" -> t("Failed", "Eșuat", "Fehlgeschlagen")
        "skipped" -> t("Skipped", "Sărit", "Übersprungen")
        else -> status
    }
    fun runMode(mode: String) = when (mode) {
        "from" -> t("From a step", "De la un pas", "Ab einem Schritt")
        "step" -> t("A single step", "Un singur pas", "Ein einzelner Schritt")
        else -> t("Whole workflow", "Tot workflow-ul", "Ganzer Workflow")
    }
    val runsEmpty = t("No runs yet.", "Nicio rulare încă.", "Noch keine Läufe.")
    val runsEmptyHint = t("Press Run. A run does not wait for the result: you follow it here.", "Apasă Rulează. Rularea nu așteaptă rezultatul: o urmărești aici.", "Drücke Ausführen. Ein Lauf wartet nicht auf das Ergebnis: du verfolgst ihn hier.")
    val allRuns = t("All runs", "Toate rulările", "Alle Läufe")
    val stop = t("Stop", "Oprește", "Stoppen")
    val approve = t("Approve", "Aprob", "Freigeben")
    val reject = t("Reject", "Resping", "Ablehnen")
    val note = t("Note (optional)", "Notă (opțional)", "Notiz (optional)")
    val submit = t("Send", "Trimite", "Senden")
    val showOnCanvas = t("Show on canvas", "Arată pe canvas", "Auf der Arbeitsfläche zeigen")
    val form = t("Form", "Formular", "Formular")
    val badJson = t("The JSON is not valid.", "JSON-ul nu e valid.", "Das JSON ist ungültig.")
    val listPlaceholder = t("one, two, three", "unu, doi, trei", "eins, zwei, drei")
    fun durationText(seconds: Long) = if (seconds < 60) "${seconds.coerceAtLeast(1)} s" else "${seconds / 60} min ${seconds % 60} s"
    val copy = t("Copy", "Copiază", "Kopieren")
    val copied = t("Copied", "Copiat", "Kopiert")

    // Versions
    val versionsHint = t("A new version appears when you change the steps, the links or the name. Moving things on the canvas makes no version.", "O versiune nouă apare când schimbi pașii, legăturile sau numele. Mutarea pe canvas nu face o versiune.", "Eine neue Version entsteht, wenn du Schritte, Verbindungen oder den Namen änderst. Verschieben erzeugt keine Version.")
    val current = t("current", "actuală", "aktuell")
    val restore = t("Restore", "Restaurează", "Wiederherstellen")
    fun restoreTitle(v: Int) = t("Restore v$v?", "Restaurezi v$v?", "v$v wiederherstellen?")
    val restoreHint = t("The workflow goes back to the steps of then, as a new version. The current version stays in the list.", "Workflow-ul revine la pașii de atunci, ca o versiune nouă. Versiunea de acum rămâne în listă.", "Der Workflow kehrt zu den damaligen Schritten zurück, als neue Version. Die aktuelle bleibt in der Liste.")
    fun restored(v: Int) = t("Restored from v$v.", "Restaurat din v$v.", "Aus v$v wiederhergestellt.")
    val firstVersion = t("The oldest version kept", "Cea mai veche versiune păstrată", "Die älteste aufbewahrte Version")
    val noChange = t("Only setting tweaks", "Doar ajustări de setări", "Nur Einstellungen angepasst")
    fun linksAdded(n: Int) = t("+$n links", "+$n legături", "+$n Verbindungen").let { if (n == 1) t("+1 link", "+1 legătură", "+1 Verbindung") else it }
    fun linksRemoved(n: Int) = t("−$n links", "−$n legături", "−$n Verbindungen").let { if (n == 1) t("−1 link", "−1 legătură", "−1 Verbindung") else it }
    val renamed = t("Renamed", "Redenumit", "Umbenannt")
    val described = t("New description", "Descriere nouă", "Neue Beschreibung")
    val showSteps = t("Show steps", "Arată pașii", "Schritte zeigen")
    val hideSteps = t("Hide steps", "Ascunde pașii", "Schritte ausblenden")

    // Routines
    val whenItRuns = t("When it runs", "Când rulează", "Wann er läuft")
    val whatAgentDoes = t("What the agent does", "Ce face agentul", "Was der Agent tut")
    val whereResultsGo = t("Where the results go", "Unde ajung rezultatele", "Wohin die Ergebnisse gehen")
    val startFrom = t("Start from", "Pornește de la", "Beginnen mit")
    val blank = t("Blank", "Gol", "Leer")
    val template = t("Template", "Șablon", "Vorlage")
    val searchTemplates = t("Search templates", "Caută șabloane", "Vorlagen durchsuchen")
    val noTemplates = t("No template matches.", "Niciun șablon nu se potrivește.", "Keine Vorlage passt.")
    fun templateCategory(key: String) = when (key) {
        "daily" -> t("Daily", "Zilnic", "Täglich")
        "weekly" -> t("Weekly", "Săptămânal", "Wöchentlich")
        "email" -> "Email"
        else -> t("General", "General", "Allgemein")
    }
    val namePlaceholder = t("Morning brief", "Rezumatul de dimineață", "Morgenbriefing")
    val instruction = t("Instruction", "Instrucțiune", "Anweisung")
    val instructionPlaceholder = t("What should the agent do each time? For example: summarize my unread email and list anything urgent.", "Ce trebuie să facă agentul de fiecare dată? De exemplu: rezumă e-mailurile necitite și listează ce e urgent.", "Was soll der Agent jedes Mal tun? Zum Beispiel: meine ungelesenen E-Mails zusammenfassen und Dringendes auflisten.")
    val frequency = t("Frequency", "Frecvență", "Häufigkeit")
    fun frequencyName(key: String) = when (key) {
        "once" -> t("Once", "O dată", "Einmal")
        "hourly" -> t("Every hour", "În fiecare oră", "Stündlich")
        "weekdays" -> t("Weekdays", "Zile lucrătoare", "Werktags")
        "weekly" -> t("Every week", "În fiecare săptămână", "Wöchentlich")
        "monthly" -> t("Every month", "În fiecare lună", "Monatlich")
        "custom" -> t("Custom", "Personalizat", "Benutzerdefiniert")
        else -> t("Every day", "În fiecare zi", "Täglich")
    }
    val at = t("at", "la", "um")
    val onDay = t("on day", "în ziua", "am Tag")
    val date = t("Date", "Data", "Datum")
    val customPlaceholder = "every 2h"
    val customHint = t("“every 30m”, “every 2h”, “every 3d”, or a cron expression like “0 9 * * 1-5”.", "„every 30m”, „every 2h”, „every 3d” sau o expresie cron ca „0 9 * * 1-5”.", "„every 30m“, „every 2h“, „every 3d“ oder ein Cron-Ausdruck wie „0 9 * * 1-5“.")
    val keptInRuns = t("Every run is also kept in Runs", "Fiecare rulare se păstrează și în Rulări", "Jeder Lauf wird auch gespeichert")
    val notification = t("Notification", "Notificare", "Benachrichtigung")
    val conversation = t("Conversation", "Conversație", "Unterhaltung")
    val conversationHint = t("With the same conversation, every result is added to one chat named after the routine, and the agent reads it before each run, your replies included. With a new one, every run starts with no memory of the last.", "Cu aceeași conversație, fiecare rezultat se adaugă într-un chat cu numele rutinei, iar agentul îl citește înainte de fiecare rulare, cu tot cu răspunsurile tale. Cu una nouă, fiecare rulare pornește fără să-și amintească de cea dinainte.", "Bei derselben Unterhaltung kommt jedes Ergebnis in einen Chat mit dem Namen der Routine, und der Agent liest ihn vor jedem Lauf samt deiner Antworten. Bei einer neuen beginnt jeder Lauf ohne Erinnerung.")
    val sameConversation = t("Same conversation", "Aceeași conversație", "Dieselbe Unterhaltung")
    val newConversation = t("New each time", "Nouă de fiecare dată", "Jedes Mal neu")
    val openConversation = t("Open conversation", "Deschide conversația", "Unterhaltung öffnen")
    val advanced = t("Advanced", "Avansat", "Erweitert")
    val modelDefault = t("Default model", "Modelul implicit", "Standardmodell")
    val missedRuns = t("Missed runs", "Rulări ratate", "Verpasste Läufe")
    val missedRunsHint = t("What to do with a run missed while the phone was off or asleep.", "Ce se întâmplă cu o rulare ratată cât telefonul a fost oprit sau adormit.", "Was mit einem Lauf geschieht, der verpasst wurde, während das Handy aus war oder schlief.")
    val missedRunOnce = t("Run once when back", "Rulează o dată la revenire", "Einmal nachholen")
    val missedSkip = t("Skip it", "Sari peste", "Überspringen")
    val runLimit = t("Run limit", "Limită de rulări", "Laufgrenze")
    val runLimitHint = t("Stops the routine for good after this many runs in total.", "Oprește definitiv rutina după atâtea rulări în total.", "Beendet die Routine endgültig nach dieser Gesamtzahl von Läufen.")
    val noLimit = t("No limit", "Fără limită", "Keine Grenze")
    val rememberLastRun = t("Remember last run", "Ține minte ultima rulare", "Letzten Lauf merken")
    val rememberHint = t("Each run sees what the previous run reported. It can continue where it left off.", "Fiecare rulare vede ce a raportat cea dinainte și poate continua de unde a rămas.", "Jeder Lauf sieht, was der vorige berichtet hat, und macht dort weiter.")
    val instructionRequired = t("Tell the agent what to do.", "Spune-i agentului ce să facă.", "Sag dem Agenten, was er tun soll.")
    val scheduleRequired = t("Choose when it runs.", "Alege când rulează.", "Wähle, wann sie läuft.")
    val createRoutine = t("Create routine", "Creează rutina", "Routine erstellen")
    val runNow = t("Run now", "Rulează acum", "Jetzt ausführen")
    val pause = t("Pause", "Pune pe pauză", "Pausieren")
    val resume = t("Resume", "Reia", "Fortsetzen")
    val deleteRoutine = t("Delete routine", "Șterge rutina", "Routine löschen")
    val deleteRoutineConfirm = t("Delete this routine?", "Ștergi această rutină?", "Diese Routine löschen?")
    val deleteRoutineHint = t("Its run history will also be deleted.", "Se șterge și istoricul rulărilor.", "Ihr Laufverlauf wird ebenfalls gelöscht.")
    fun deleted(name: String) = t("$name deleted.", "$name a fost ștearsă.", "$name gelöscht.")
    fun routineStatus(key: String) = when (key) {
        "failed" -> t("Failed", "Eșuată", "Fehlgeschlagen")
        "running" -> t("Running", "Rulează", "Läuft")
        "paused" -> t("Paused", "Pe pauză", "Pausiert")
        "finished" -> t("Finished", "Terminată", "Beendet")
        else -> t("On", "Activă", "An")
    }
    val lastRan = t("Last ran", "Ultima rulare", "Zuletzt gelaufen")
    val nextRunLabel = t("Next run", "Următoarea rulare", "Nächster Lauf")
    val notScheduled = t("Not scheduled", "Neprogramată", "Nicht geplant")
    fun scheduleOnce(d: String, at: String) = t("Once, on $d at $at", "O dată, pe $d la $at", "Einmal, am $d um $at")
    val scheduleHourly = t("Every hour", "În fiecare oră", "Jede Stunde")
    fun scheduleHourlyAt(m: String) = t("Every hour at :$m", "În fiecare oră la :$m", "Jede Stunde um :$m")
    fun scheduleDaily(at: String) = t("Every day at $at", "În fiecare zi la $at", "Jeden Tag um $at")
    fun scheduleWeekdays(at: String) = t("Monday to Friday at $at", "De luni până vineri la $at", "Montag bis Freitag um $at")
    fun scheduleWeekly(d: String, at: String) = t("Every $d at $at", "În fiecare $d la $at", "Jeden $d um $at")
    fun scheduleMonthly(d: String, at: String) = t("Day $d of every month at $at", "În ziua $d a fiecărei luni la $at", "Am $d. jedes Monats um $at")
    fun scheduleEvery(count: Int, unit: Char) = when (unit) {
        'm' -> t("Every $count minutes", "La fiecare $count minute", "Alle $count Minuten")
        'h' -> if (count == 1) scheduleHourly else t("Every $count hours", "La fiecare $count ore", "Alle $count Stunden")
        else -> if (count == 1) t("Every day", "În fiecare zi", "Jeden Tag") else t("Every $count days", "La fiecare $count zile", "Alle $count Tage")
    }
    val scheduleCustom = t("On a custom schedule", "După un program personalizat", "Nach eigenem Zeitplan")

    // The chat bar
    val assistPlaceholder = t("Describe what to automate…", "Descrie ce să automatizez…", "Beschreibe die Aufgabe…")
    val assistChangePlaceholder = t("Describe a change…", "Descrie o schimbare…", "Beschreibe eine Änderung…")
    val assistAgents = t("Pick who does the work", "Alege cine face treaba", "Wähle, wer die Arbeit macht")
    val assistAgentsUse = t("Use in the automation", "Folosește în automatizare", "In der Automatisierung nutzen")
    fun assistWithAgents(names: List<String>) = names.joinToString(", ").let { t("Work with: $it.", "Lucrează cu: $it.", "Arbeite mit: $it.") }
    val assistWorking = t("Building the automation", "Construiesc automatizarea", "Automatisierung wird erstellt")
    fun assistCreated(n: String) = t("Created “$n”.", "Am creat „$n”.", "„$n“ erstellt.")
    fun assistUpdated(n: String) = t("Updated “$n”.", "Am actualizat „$n”.", "„$n“ aktualisiert.")
    val assistFailed = t("Could not build the automation.", "Nu am putut construi automatizarea.", "Die Automatisierung konnte nicht erstellt werden.")
    val assistNoAnswer = t("I did not get that. Tell me what it should do, and when.", "Nu am înțeles. Spune-mi ce trebuie să facă și când.", "Das habe ich nicht verstanden. Sag mir, was sie tun soll und wann.")
    val dismiss = t("Dismiss", "Închide", "Schließen")

    // The engine
    val fromPreviousStep = t("From the previous step", "Din pasul anterior", "Aus dem vorigen Schritt")
    val jsonOnly = t("Answer only with a valid JSON object, with no other text.", "Răspunde doar cu un obiect JSON valid, fără alt text.", "Antworte nur mit einem gültigen JSON-Objekt, ohne weiteren Text.")
    val errAgentTask = t("The Agent step has no task.", "Pasul Agent nu are o sarcină.", "Der Agent-Schritt hat keine Aufgabe.")
    fun errAgentMissing(n: String) = t("The agent “$n” does not exist.", "Agentul „$n” nu există.", "Den Agenten „$n“ gibt es nicht.")
    fun errAgentTimeout(min: Int) = t("The agent did not finish in $min minutes.", "Agentul nu a terminat în $min minute.", "Der Agent ist nicht in $min Minuten fertig geworden.")
    val errNoModel = t("No model is ready: choose a provider or an on-device model in Settings ▸ Models.", "Niciun model nu e pregătit: alege un furnizor sau un model pe telefon în Setări ▸ Modele.", "Kein Modell bereit: wähle einen Anbieter oder ein Gerätemodell unter Einstellungen ▸ Modelle.")
    val errEmptyReply = t("The model sent back no text.", "Modelul nu a trimis niciun text.", "Das Modell hat keinen Text zurückgegeben.")
    val errLlmPrompt = t("The LLM step has no prompt.", "Pasul LLM nu are un prompt.", "Der LLM-Schritt hat keinen Prompt.")
    val errMediaPrompt = t("Write what the step should generate.", "Scrie ce să genereze pasul.", "Schreibe, was der Schritt erzeugen soll.")
    val errMediaNothing = t("The generator returned nothing. Check the image and video tools in Settings.", "Generatorul nu a întors nimic. Verifică uneltele de imagine și video din Setări.", "Der Generator hat nichts zurückgegeben. Prüfe die Bild- und Video-Werkzeuge in den Einstellungen.")
    val errMediaPlay = t("This edition has no image or video tools.", "Această ediție nu are unelte de imagine sau video.", "Diese Edition hat keine Bild- oder Video-Werkzeuge.")
    val errConditionRule = t("The condition has no rule.", "Condiția nu are o regulă.", "Die Bedingung hat keine Regel.")
    val errAnswerFields = t("The Answer step has no fields.", "Pasul Răspuns nu are câmpuri.", "Der Antwort-Schritt hat keine Felder.")
    val errOutputEmpty = t("The output has nothing to send.", "Ieșirea nu are nimic de trimis.", "Die Ausgabe hat nichts zu senden.")
    val errStoppedByYou = t("Stopped by you.", "Oprită de tine.", "Von dir gestoppt.")
    val errInterrupted = t("The phone stopped the app while this run was working.", "Telefonul a oprit aplicația cât rularea lucra.", "Das Handy hat die App während dieses Laufs beendet.")
    val rejected = t("rejected", "respins", "abgelehnt")
    val approved = t("Approved", "Aprobat", "Freigegeben")
    val errStepGone = t("The step no longer exists in the workflow.", "Pasul nu mai există în workflow.", "Der Schritt existiert im Workflow nicht mehr.")
    val errNotWaiting = t("The run no longer waits at this step.", "Rularea nu mai așteaptă la acest pas.", "Der Lauf wartet nicht mehr an diesem Schritt.")
    val errAnswerObject = t("The answer must be a JSON object.", "Răspunsul trebuie să fie un obiect JSON.", "Die Antwort muss ein JSON-Objekt sein.")
    fun errFieldMissing(l: String) = t("“$l” is missing.", "Lipsește „$l”.", "„$l“ fehlt.")
    fun errFieldNumber(l: String) = t("“$l” must be a number.", "„$l” trebuie să fie un număr.", "„$l“ muss eine Zahl sein.")
    fun errFieldBoolean(l: String) = t("“$l” must be yes or no.", "„$l” trebuie să fie da sau nu.", "„$l“ muss ja oder nein sein.")
    fun errFieldOption(l: String, options: String) = t("“$l” must be one of: $options.", "„$l” trebuie să fie una dintre: $options.", "„$l“ muss eines davon sein: $options.")
    fun notifyFailed(n: String) = t("“$n” failed.", "„$n” a eșuat.", "„$n“ ist fehlgeschlagen.")
    fun notifyWaiting(n: String) = t("“$n” is waiting for you.", "„$n” te așteaptă.", "„$n“ wartet auf dich.")
    val runningNotice = t("An automation is running", "O automatizare rulează", "Eine Automatisierung läuft")
    val notificationChannel = t("Automations", "Automatizări", "Automatisierungen")
}

val LocalAutomationWords = staticCompositionLocalOf { AutomationWords("en") }
