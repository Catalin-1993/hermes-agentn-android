package com.mobilefork.hermesagent.automations

import org.json.JSONObject

/**
 * A routine: one agent task on a schedule, with where its results go. It is what Brain on the Mac keeps as a
 * cron job; on the phone the app keeps it and its own scheduler runs it.
 */
data class Routine(
    val id: String,
    val name: String = "",
    /** The agent's id; blank is the main agent. */
    val agentId: String = "",
    val task: String = "",
    /** "every 2h", "2026-01-31T09:00" or a five-field cron line; see [Cron.scheduleText]. */
    val schedule: String = "",
    val notify: Boolean = true,
    /** "same": every run continues one conversation; "new": each run is a conversation of its own. */
    val conversation: String = "new",
    val model: String = "",
    /** A run missed while the phone slept is made up once (true) or skipped. */
    val catchUp: Boolean = true,
    /** 0 is no limit. */
    val runLimit: Int = 0,
    val rememberLast: Boolean = false,
    val paused: Boolean = false,
    val runCount: Int = 0,
    val template: String = "",
    /** The task shown once in the browser that it does again; blank for one made of words only. */
    val shownTask: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** Where an interval counts from: when the routine was made or its schedule last changed. */
    val anchorAt: Long = 0L,
    val nextRunAt: Long = 0L,
    val lastRunAt: Long = 0L,
    val lastStatus: String = "",
    val lastOutput: String = "",
) {
    /** Done for good: a one-off that ran, or the run limit reached. */
    val finished: Boolean
        get() = (Cron.isOnce(schedule) && runCount > 0) || (runLimit > 0 && runCount >= runLimit)

    val conversationId: String get() = "routine-$id"

    fun toJson(): String = JSONObject().apply {
        put("id", id); put("name", name); put("agentId", agentId); put("task", task); put("schedule", schedule)
        put("notify", notify); put("conversation", conversation); put("model", model); put("catchUp", catchUp)
        put("runLimit", runLimit); put("rememberLast", rememberLast); put("paused", paused); put("runCount", runCount)
        put("template", template); put("shownTask", shownTask); put("createdAt", createdAt); put("updatedAt", updatedAt); put("anchorAt", anchorAt)
        put("nextRunAt", nextRunAt); put("lastRunAt", lastRunAt); put("lastStatus", lastStatus); put("lastOutput", lastOutput)
    }.toString()

    companion object {
        /** The [template] of a routine made from what the person showed in the browser. */
        const val TAUGHT = "taught"

        fun fromJson(text: String): Routine {
            val o = JSONObject(text)
            return Routine(
                id = o.getString("id"), name = o.optString("name"), agentId = o.optString("agentId"),
                task = o.optString("task"), schedule = o.optString("schedule"), notify = o.optBoolean("notify", true),
                conversation = o.optString("conversation", "new"), model = o.optString("model"),
                catchUp = o.optBoolean("catchUp", true), runLimit = o.optInt("runLimit"),
                rememberLast = o.optBoolean("rememberLast"), paused = o.optBoolean("paused"),
                runCount = o.optInt("runCount"), template = o.optString("template"), shownTask = o.optString("shownTask"),
                createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt"), anchorAt = o.optLong("anchorAt"),
                nextRunAt = o.optLong("nextRunAt"), lastRunAt = o.optLong("lastRunAt"),
                lastStatus = o.optString("lastStatus"), lastOutput = o.optString("lastOutput"),
            )
        }
    }
}

/** The routine form's frequency, as the Mac's editor offers it, and the schedule text it makes. */
data class RoutineTime(
    val frequency: String = "daily",
    val time: String = "09:00",
    /** Cron's day of the week: 0 is Sunday. */
    val weekday: Int = 1,
    val dayOfMonth: Int = 1,
    val minute: Int = 0,
    val date: String = "",
    val custom: String = "",
) {
    fun schedule(): String {
        val (hour, min) = time.split(':').map { it.toIntOrNull() ?: 0 }
        return when (frequency) {
            "once" -> if (date.isBlank()) "" else "${date}T$time"
            "hourly" -> "$minute * * * *"
            "weekdays" -> "$min $hour * * 1-5"
            "weekly" -> "$min $hour * * $weekday"
            "monthly" -> "$min $hour $dayOfMonth * *"
            "custom" -> Cron.scheduleText(custom)
            else -> "$min $hour * * *"
        }
    }

    companion object {
        private val daily = Regex("^(\\d{1,2}) (\\d{1,2}) \\* \\* \\*$")
        private val weekdays = Regex("^(\\d{1,2}) (\\d{1,2}) \\* \\* 1-5$")
        private val weekly = Regex("^(\\d{1,2}) (\\d{1,2}) \\* \\* ([0-6])$")
        private val monthly = Regex("^(\\d{1,2}) (\\d{1,2}) ([1-9]|[12]\\d|3[01]) \\* \\*$")
        private val hourly = Regex("^(\\d{1,2}) \\* \\* \\* \\*$")

        private fun clock(hour: String, minute: String) = "%02d:%02d".format(hour.toInt(), minute.toInt())

        /** The form a stored schedule reads back as; what the form cannot show stays custom. */
        fun of(schedule: String): RoutineTime {
            if (schedule.isBlank()) return RoutineTime()
            if (Cron.isOnce(schedule)) return RoutineTime("once", schedule.substring(11), date = schedule.take(10))
            daily.matchEntire(schedule)?.let { return RoutineTime("daily", clock(it.groupValues[2], it.groupValues[1])) }
            weekdays.matchEntire(schedule)?.let { return RoutineTime("weekdays", clock(it.groupValues[2], it.groupValues[1])) }
            weekly.matchEntire(schedule)?.let { return RoutineTime("weekly", clock(it.groupValues[2], it.groupValues[1]), weekday = it.groupValues[3].toInt()) }
            monthly.matchEntire(schedule)?.let { return RoutineTime("monthly", clock(it.groupValues[2], it.groupValues[1]), dayOfMonth = it.groupValues[3].toInt()) }
            hourly.matchEntire(schedule)?.let { return RoutineTime("hourly", minute = it.groupValues[1].toInt()) }
            return RoutineTime("custom", custom = schedule)
        }
    }
}

/** A ready-made routine: its words, its schedule and the parts the person fills in, from Brain's catalog. */
data class RoutineTemplate(
    val key: String,
    val category: String,
    val title: Map<String, String>,
    val description: Map<String, String>,
    val task: Map<String, String>,
    val time: RoutineTime,
) {
    fun words(map: Map<String, String>, language: String) = map[language.substringBefore('-')] ?: map.getValue("en")
}

private fun words(en: String, ro: String, de: String) = mapOf("en" to en, "ro" to ro, "de" to de)

val RoutineTemplates = listOf(
    RoutineTemplate(
        "morning-brief", "daily",
        words("Morning briefing", "Rezumatul de dimineață", "Morgenbriefing"),
        words("A short daily briefing: today's calendar, weather, and anything urgent waiting on you.", "Un rezumat scurt în fiecare zi: calendarul de azi, vremea și ce e urgent.", "Ein kurzes tägliches Briefing: heutiger Kalender, Wetter und alles Dringende."),
        words("Produce a concise morning briefing for me: today's calendar events, the local weather, and any urgent items. Keep it short and scannable.", "Fă-mi un rezumat scurt de dimineață: evenimentele de azi din calendar, vremea locală și orice e urgent. Scurt și ușor de parcurs.", "Erstelle mir ein kurzes Morgenbriefing: heutige Kalendertermine, das lokale Wetter und alles Dringende. Kurz und übersichtlich."),
        RoutineTime("daily", "08:00"),
    ),
    RoutineTemplate(
        "workday-start", "daily",
        words("Workday start reminder", "Începutul zilei de lucru", "Start in den Arbeitstag"),
        words("A weekday nudge with your agenda and top priorities.", "Un imbold în zilele lucrătoare, cu agenda și prioritățile.", "Ein werktäglicher Anstoß mit Agenda und wichtigsten Prioritäten."),
        words("Give me a brief start-of-day nudge: today's calendar and the 1-3 highest-priority things to focus on. Encouraging, short, one message.", "Dă-mi un imbold scurt la începutul zilei: calendarul de azi și cele 1-3 lucruri cele mai importante. Încurajator, scurt, un singur mesaj.", "Gib mir einen kurzen Anstoß zum Tagesbeginn: heutiger Kalender und die 1-3 wichtigsten Dinge. Ermutigend, kurz, eine Nachricht."),
        RoutineTime("weekdays", "09:00"),
    ),
    RoutineTemplate(
        "evening-winddown", "daily",
        words("Evening wind-down", "Încheierea serii", "Abendlicher Ausklang"),
        words("An end-of-day check-in: tomorrow's calendar at a glance and one gentle nudge.", "O verificare la final de zi: calendarul de mâine și un imbold blând.", "Ein Tagesabschluss: der Kalender von morgen und ein sanfter Anstoß."),
        words("Give me a short evening wind-down: tomorrow's calendar, any early commitments to prepare for, and one gentle nudge to wrap up today's loose ends. Calm and brief.", "Fă-mi o încheiere scurtă de seară: calendarul de mâine, ce trebuie pregătit devreme și un imbold blând să închei ce a rămas azi. Calm și scurt.", "Gib mir einen kurzen Abendausklang: Kalender für morgen, frühe Termine zum Vorbereiten und einen sanften Anstoß, Offenes abzuschließen. Ruhig und kurz."),
        RoutineTime("daily", "21:00"),
    ),
    RoutineTemplate(
        "weekly-review", "weekly",
        words("Weekly review", "Recapitularea săptămânii", "Wochenrückblick"),
        words("A weekly recap: what got done, what's still open, and a plan for next week.", "O recapitulare săptămânală: ce s-a făcut, ce a rămas și un plan pentru săptămâna viitoare.", "Ein Wochenrückblick: Erledigtes, Offenes und ein Plan für nächste Woche."),
        words("Review my week and the next 1-2 weeks from my calendar, tasks and notes: what got done, commitments, stalled projects and waiting items, then propose a realistic plan for next week.", "Recapitulează săptămâna mea și următoarele 1-2 săptămâni din calendar, sarcini și notițe: ce s-a făcut, angajamente, proiecte blocate și lucruri în așteptare, apoi propune un plan realist pentru săptămâna viitoare.", "Überprüfe meine Woche und die nächsten 1-2 Wochen aus Kalender, Aufgaben und Notizen: Erledigtes, Verpflichtungen, stockende Projekte, Wartendes, und schlage einen realistischen Plan für nächste Woche vor."),
        RoutineTime("weekly", "18:00", weekday = 0),
    ),
    RoutineTemplate(
        "news-digest", "general",
        words("Topic news digest", "Știri pe un subiect", "Themen-Nachrichten"),
        words("A recurring digest on a topic you care about, with only what is new.", "Un rezumat recurent despre un subiect care te interesează, doar cu ce e nou.", "Ein wiederkehrender Überblick zu einem Thema, nur mit Neuem."),
        words("Search the web for new and noteworthy items about: AI and technology. Only include developments new since the last run. At most 5 bullets, each one line with a link.", "Caută pe web noutăți importante despre: inteligență artificială și tehnologie. Doar ce e nou de la ultima rulare. Cel mult 5 puncte, fiecare pe un rând, cu link.", "Suche im Web nach neuen, wichtigen Meldungen zu: KI und Technologie. Nur Neues seit dem letzten Lauf. Höchstens 5 Punkte, je eine Zeile mit Link."),
        RoutineTime("daily", "18:00"),
    ),
    RoutineTemplate(
        "custom-reminder", "general",
        words("Custom reminder", "Memento", "Eigene Erinnerung"),
        words("A recurring reminder in your own words, on your schedule.", "Un memento recurent, cu vorbele tale, la ora ta.", "Eine wiederkehrende Erinnerung in deinen Worten, nach deinem Zeitplan."),
        words("Remind me to take a break and stretch.", "Amintește-mi să iau o pauză și să mă întind.", "Erinnere mich daran, eine Pause zu machen und mich zu dehnen."),
        RoutineTime("daily", "14:00"),
    ),
    RoutineTemplate(
        "habit-checkin", "daily",
        words("Habit check-in", "Verificarea unui obicei", "Gewohnheits-Check"),
        words("A recurring nudge to keep a habit on track.", "Un imbold recurent ca să-ți ții un obicei.", "Ein wiederkehrender Anstoß, um eine Gewohnheit zu halten."),
        words("Nudge me about my habit: 20 minutes of reading. Ask whether I did it today, warm and non-judgmental, with one line of encouragement.", "Amintește-mi de obiceiul meu: 20 de minute de citit. Întreabă-mă dacă l-am făcut azi, cald și fără să judeci, cu un rând de încurajare.", "Erinnere mich an meine Gewohnheit: 20 Minuten lesen. Frag, ob ich es heute getan habe, warm und ohne Urteil, mit einer Zeile Ermutigung."),
        RoutineTime("daily", "20:00"),
    ),
    RoutineTemplate(
        "learn-daily", "daily",
        words("Daily learning drip", "O lecție pe zi", "Tägliche Lernportion"),
        words("One bite-sized lesson a day on a topic you want to learn.", "O lecție scurtă pe zi despre ce vrei să înveți.", "Eine kleine Lektion pro Tag zu einem Thema, das du lernen willst."),
        words("Teach me one bite-sized lesson about: Spanish vocabulary. Build on earlier lessons, keep it to a couple of short paragraphs with one example, and end with one question.", "Învață-mă o lecție scurtă despre: vocabular spaniol. Construiește pe lecțiile anterioare, două paragrafe scurte cu un exemplu și încheie cu o întrebare.", "Bring mir eine kleine Lektion bei über: spanischen Wortschatz. Baue auf früheren auf, zwei kurze Absätze mit einem Beispiel, und ende mit einer Frage."),
        RoutineTime("weekdays", "08:30"),
    ),
    RoutineTemplate(
        "meal-plan", "weekly",
        words("Weekly meal plan", "Meniul săptămânii", "Wöchentlicher Essensplan"),
        words("A weekly meal plan plus a grocery list.", "Un meniu pentru săptămână și lista de cumpărături.", "Ein Wochenessensplan samt Einkaufsliste."),
        words("Build me a meal plan for the coming week: 3 meals per day, no restrictions, moderate cooking effort, with a consolidated grocery list grouped by aisle.", "Fă-mi un meniu pentru săptămâna care vine: 3 mese pe zi, fără restricții, efort mediu de gătit, cu o listă de cumpărături grupată pe raioane.", "Erstelle mir einen Essensplan für die kommende Woche: 3 Mahlzeiten pro Tag, keine Einschränkungen, mittlerer Kochaufwand, mit Einkaufsliste nach Gängen."),
        RoutineTime("weekly", "17:00", weekday = 0),
    ),
    RoutineTemplate(
        "gratitude-journal", "daily",
        words("Gratitude & reflection prompt", "Recunoștință și reflecție", "Dankbarkeit & Reflexion"),
        words("A gentle evening prompt to reflect on the day.", "O invitație blândă, seara, să te gândești la ziua ta.", "Eine sanfte Abendfrage, um über den Tag nachzudenken."),
        words("Send me a short, warm reflection prompt for the end of the day: one thing that went well, one thing I'm grateful for, and one small win.", "Trimite-mi o invitație scurtă și caldă la reflecție la final de zi: un lucru care a mers bine, unul pentru care sunt recunoscător și o mică victorie.", "Schick mir eine kurze, warme Reflexionsfrage zum Tagesende: etwas, das gut lief, wofür ich dankbar bin, und ein kleiner Erfolg."),
        RoutineTime("daily", "21:30"),
    ),
)
