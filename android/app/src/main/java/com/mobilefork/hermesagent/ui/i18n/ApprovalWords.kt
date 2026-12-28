package com.mobilefork.hermesagent.ui.i18n

import com.mobilefork.hermesagent.approval.PAYMENT_KIND

/**
 * The words of a question from the agent, in English, Romanian and German: the agent's tools name their
 * changes in English, and the person reads them in their own language.
 */
class ApprovalWords(languageTag: String) {
    private val lang = when (languageTag.substringBefore('-').lowercase()) {
        "ro" -> 1
        "de" -> 2
        else -> 0
    }
    private fun t(en: String, ro: String, de: String) = when (lang) { 1 -> ro; 2 -> de; else -> en }

    val accept = t("Accept", "Acceptă", "Annehmen")
    val expired = t("No answer in time", "Fără răspuns la timp", "Keine Antwort in der Zeit")
    val later = t("Later", "Mai târziu", "Später")
    val action = t("Action", "Acțiune", "Aktion")
    val payConfirm = t("Confirm the payment", "Confirmă plata", "Zahlung bestätigen")
    val payCheck = t("Your fingerprint, face or PIN is asked for next.", "Urmează amprenta, fața sau PIN-ul telefonului.", "Danach folgt Fingerabdruck, Gesicht oder PIN.")
    val payUnknown = t("The page does not say clearly how much", "Pagina nu spune clar suma", "Die Seite nennt den Betrag nicht eindeutig")
    val payNoLock = t(
        "Set a screen lock on this phone first. Payments are confirmed with it.",
        "Pune întâi o blocare de ecran pe telefon. Plățile se confirmă cu ea.",
        "Richte zuerst eine Bildschirmsperre ein. Damit werden Zahlungen bestätigt.",
    )

    fun cancelsIn(time: String) = t("Cancelled by itself in $time", "Se anulează singură în $time", "Wird in $time von selbst abgebrochen")

    /** What the agent wants, from the tool and the kind of change; an unknown one keeps its own [title]. */
    fun title(tool: String, kind: String, title: String, target: String): String {
        if (kind == PAYMENT_KIND) return payConfirm
        return when (tool) {
            "brain_library" -> when (kind) {
                "create" -> t("Add to Library", "Adaugă în librărie", "Zur Bibliothek hinzufügen")
                "update" -> t("Change a Library page", "Modifică o pagină din librărie", "Eine Seite der Bibliothek ändern")
                "delete" -> t("Delete from Library", "Șterge din librărie", "Aus der Bibliothek löschen")
                "append" -> t("Add to a Library page", "Adaugă într-o pagină din librărie", "Eine Seite der Bibliothek ergänzen")
                "move" -> t("Move a Library page", "Mută o pagină din librărie", "Eine Seite der Bibliothek verschieben")
                "restore" -> t("Bring back from the trash", "Readu din coș", "Aus dem Papierkorb zurückholen")
                else -> title
            }
            "brain_calendar" -> when (kind) {
                "create" -> t("Add to Calendar", "Adaugă în calendar", "Zum Kalender hinzufügen")
                "update" -> t("Change an event", "Modifică un eveniment", "Einen Termin ändern")
                "delete" -> t("Delete an event", "Șterge un eveniment", "Einen Termin löschen")
                else -> title
            }
            "brain_goals" -> when (kind) {
                "create" -> t("Add a goal", "Adaugă un obiectiv", "Ein Ziel hinzufügen")
                "update" -> t("Change a goal", "Modifică un obiectiv", "Ein Ziel ändern")
                "delete" -> t("Delete a goal", "Șterge un obiectiv", "Ein Ziel löschen")
                else -> title
            }
            "memory" -> when (kind) {
                "add" -> t("Remember something", "Ține minte ceva", "Sich etwas merken")
                "replace" -> t("Change something remembered", "Modifică ceva ținut minte", "Etwas Gemerktes ändern")
                "delete" -> t("Forget something", "Uită ceva", "Etwas vergessen")
                else -> title
            }
            "write_file" -> t("Write a file", "Scrie un fișier", "Eine Datei schreiben")
            "patch" -> t("Change a file", "Modifică un fișier", "Eine Datei ändern")
            "android_shared_folder_write" -> t("Write to a shared folder", "Scrie într-un dosar partajat", "In einen geteilten Ordner schreiben")
            "terminal" -> t("Run a command on the phone", "Rulează o comandă pe telefon", "Einen Befehl auf dem Handy ausführen")
            "desktop" -> t("Run a command on your computer", "Rulează o comandă pe calculator", "Einen Befehl auf dem Computer ausführen")
            "brain_browser" -> t("Press a button on $target", "Apasă un buton pe $target", "Einen Knopf auf $target drücken")
            else -> if (service(title, target) == null) title else when (kind) {
                "send" -> t("Send with $target", "Trimite prin $target", "Mit $target senden")
                "delete" -> t("Delete from $target", "Șterge din $target", "Aus $target löschen")
                else -> t("Change something in $target", "Modifică ceva în $target", "Etwas in $target ändern")
            }
        }
    }

    /** What a connected service is asked to do, in its own words; null for the app's own tools. */
    fun service(title: String, target: String): String? = title.removePrefix("$target: ").takeIf { target.isNotBlank() && it != title }

    /** Accept, said as what it does when that matters. */
    fun accept(tool: String, kind: String): String = when {
        kind == PAYMENT_KIND -> t("Pay", "Plătește", "Bezahlen")
        kind == "delete" -> t("Delete", "Șterge", "Löschen")
        kind == "send" -> t("Send", "Trimite", "Senden")
        tool == "brain_browser" -> t("Press", "Apasă", "Drücken")
        kind == "run" -> t("Run", "Rulează", "Ausführen")
        else -> accept
    }

    fun note(note: String): String = when {
        note.startsWith("Pages inside") -> t(
            "It waits in the trash for 30 days, with the pages inside it.", "Stă 30 de zile în coș, împreună cu paginile din interior.",
            "Sie bleibt 30 Tage im Papierkorb, mit den Seiten darin.",
        )
        note.startsWith("This looks like a payment") -> t(
            "The details are read from the page. Check them before you pay.", "Datele sunt citite din pagină. Verifică-le înainte să plătești.",
            "Die Angaben stammen von der Seite. Prüfe sie vor dem Bezahlen.",
        )
        else -> note
    }

    fun field(key: String): String = when (key) {
        "title", "name" -> t("Title", "Titlu", "Titel")
        "content", "file_content" -> t("Content", "Conținut", "Inhalt")
        "date" -> t("Date", "Data", "Datum")
        "start_time" -> t("Starts", "Începe", "Beginn")
        "end_time" -> t("Ends", "Se termină", "Ende")
        "deadline" -> t("Deadline", "Termen", "Frist")
        "location" -> t("Location", "Loc", "Ort")
        "description", "details" -> t("Details", "Detalii", "Details")
        "steps" -> t("Steps", "Pași", "Schritte")
        "category" -> t("Category", "Categorie", "Kategorie")
        "tags" -> t("Tags", "Etichete", "Schlagwörter")
        "favorite" -> t("Favorite", "Favorită", "Favorit")
        "parent_id" -> t("Inside the page", "În pagina", "In der Seite")
        "page_id" -> t("Library page", "Pagina din librărie", "Seite der Bibliothek")
        "end_date" -> t("Last day", "Ultima zi", "Letzter Tag")
        "all_day" -> t("All day", "Toată ziua", "Ganztägig")
        "repeat" -> t("Repeats", "Se repetă", "Wiederholung")
        "repeat_every" -> t("Every how many", "O dată la", "Alle wie viele")
        "repeat_until" -> t("Repeats until", "Se repetă până pe", "Wiederholt bis")
        "reminders" -> t("Reminders", "Mementouri", "Erinnerungen")
        "on_date" -> t("Day", "Ziua", "Tag")
        "scope" -> t("Which ones", "Care dintre ele", "Welche")
        "path", "relative_path" -> t("File", "Fișier", "Datei")
        "command" -> t("Command", "Comandă", "Befehl")
        "old_string", "old_text" -> t("Replaces", "Înlocuiește", "Ersetzt")
        "new_string", "new_text" -> t("With", "Cu", "Durch")
        "patch" -> t("Changes", "Modificări", "Änderungen")
        "target" -> t("Where", "Unde", "Wo")
        "to", "recipient", "recipients" -> t("To", "Către", "An")
        "cc" -> "Cc"
        "bcc" -> "Bcc"
        "subject" -> t("Subject", "Subiect", "Betreff")
        "body", "message", "text" -> t("Message", "Mesaj", "Nachricht")
        "amount" -> t("Amount", "Sumă", "Betrag")
        "currency" -> t("Currency", "Monedă", "Währung")
        "merchant" -> t("Merchant", "Comerciant", "Händler")
        "card" -> t("Card", "Card", "Karte")
        "button" -> t("Button", "Buton", "Knopf")
        "page" -> t("Page", "Pagina", "Seite")
        else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    /** What a part says, where the agent's tools have a word of their own for it. */
    fun value(key: String, value: String): String = if (value == "none" && key in setOf("parent_id", "location", "description", "repeat_until", "reminders", "page_id")) {
        if (key == "parent_id") t("None, at the top of the Library", "Niciuna, direct în librărie", "Keine, direkt in der Bibliothek") else t("None", "Fără", "Ohne")
    } else when (key) {
        "scope" -> when (value) {
            "this" -> t("Only this day", "Doar ziua aceasta", "Nur dieser Tag")
            "following" -> t("This day and the later ones", "Ziua aceasta și cele de după", "Dieser Tag und alle späteren")
            "all" -> t("Every one", "Toate", "Alle")
            else -> value
        }
        "repeat" -> when (value) {
            "none" -> t("Never", "Niciodată", "Nie")
            "daily" -> t("Every day", "În fiecare zi", "Jeden Tag")
            "weekdays" -> t("Monday to Friday", "De luni până vineri", "Montag bis Freitag")
            "weekly" -> t("Every week", "În fiecare săptămână", "Jede Woche")
            "monthly" -> t("Every month", "În fiecare lună", "Jeden Monat")
            "yearly" -> t("Every year", "În fiecare an", "Jedes Jahr")
            else -> value
        }
        "all_day", "favorite" -> when (value.lowercase()) {
            "true" -> t("Yes", "Da", "Ja")
            "false" -> t("No", "Nu", "Nein")
            else -> value
        }
        "reminders" -> Regex("\\d+").findAll(value).map { it.value.toInt() }.toList().takeIf { it.isNotEmpty() }?.joinToString(", ") { minutes ->
            when {
                minutes == 0 -> t("when it starts", "când începe", "zu Beginn")
                minutes % 1440 == 0 -> (minutes / 1440).let { if (it == 1) t("1 day before", "cu o zi înainte", "1 Tag vorher") else t("$it days before", "cu $it zile înainte", "$it Tage vorher") }
                minutes % 60 == 0 -> (minutes / 60).let { if (it == 1) t("1 hour before", "cu o oră înainte", "1 Stunde vorher") else t("$it hours before", "cu $it ore înainte", "$it Stunden vorher") }
                else -> t("$minutes min before", "cu $minutes min înainte", "$minutes Min. vorher")
            }
        } ?: value
        else -> value
    }
}
