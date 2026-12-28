package com.mobilefork.hermesagent.calendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** What a line such as "Lunch with Ana tomorrow 13:00-14:30" says; [title] is what remains of it. */
data class EventPhrase(
    val title: String,
    val date: LocalDate? = null,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val minutes: Long? = null,
    val repeat: Repeat? = null,
) {
    val saysWhen: Boolean get() = date != null || start != null || repeat != null

    /** [event] with what was read put over it; what the line does not say stays as it was. */
    fun applyTo(event: CalendarEvent): CalendarEvent {
        val day = date ?: event.firstDay
        val moved = event.on(day)
        val timed = if (start == null) {
            if (minutes == null || moved.allDay) moved else moved.copy(end = moved.start.plusMinutes(minutes))
        } else {
            val begins: LocalDateTime = day.atTime(start)
            val length = minutes ?: moved.minutes.takeIf { !moved.allDay && it > 0 } ?: 60
            val ends = end?.let { if (it > start) day.atTime(it) else day.plusDays(1).atTime(it) } ?: begins.plusMinutes(length)
            moved.copy(start = begins, end = ends, allDay = false)
        }
        return timed.copy(repeat = repeat ?: timed.repeat)
    }
}

/**
 * Reads the day, the hour, the length and the repetition out of a typed line, in English, Romanian and German.
 * Only what is plainly said counts: a number that could be anything stays in the title.
 */
object EventPhrases {
    private const val B = "(?<![\\p{L}\\p{N}])"
    private const val E = "(?![\\p{L}\\p{N}])"
    private fun words(pattern: String) = Regex("$B(?:$pattern)$E", RegexOption.IGNORE_CASE)

    private val DAYS = mapOf(
        DayOfWeek.MONDAY to "monday|luni|montag",
        DayOfWeek.TUESDAY to "tuesday|mar[tțţ]i|dienstag",
        DayOfWeek.WEDNESDAY to "wednesday|miercuri|mittwoch",
        DayOfWeek.THURSDAY to "thursday|joi|donnerstag",
        DayOfWeek.FRIDAY to "friday|vineri|freitag",
        DayOfWeek.SATURDAY to "saturday|s[aâ]mb[aă]t[aă]|samstag|sonnabend",
        DayOfWeek.SUNDAY to "sunday|duminic[aă]|sonntag",
    )
    private val MONTHS = listOf(
        "january|jan|ianuarie|ian|januar", "february|feb|februarie|februar", "march|mar|martie|m[aä]rz", "april|apr|aprilie",
        "may|mai", "june|jun|iunie|iun|juni", "july|jul|iulie|iul|juli", "august|aug", "september|sept|sep|septembrie",
        "october|oct|octombrie|oktober|okt", "november|nov|noiembrie|noi", "december|dec|decembrie|dezember|dez",
    )
    private const val EVERY = "every|each|(?:[iî]n\\s+)?fiecare|jeden|jede|jedes"
    private const val ON = "on\\s+|next\\s+|this\\s+|pe\\s+|am\\s+|n[aä]chsten\\s+|"

    private val dayAfterTomorrow = words("(?:the\\s+)?day after tomorrow|poim[aâî]ine|[uü]bermorgen")
    private val tomorrow = words("tomorrow|m[aâî]ine|morgen")
    private val today = words("today|tonight|azi|ast[aă]zi|disear[aă]|heute")
    private val isoDate = Regex("$B(\\d{4})-(\\d{2})-(\\d{2})$E")
    private val numericDate = Regex("$B(\\d{1,2})[./](\\d{1,2})(?:[./](\\d{4}))?\\.?$E")
    private val monthNames = MONTHS.joinToString("|") { it }
    private val dayMonth = words("(?:on\\s+|pe\\s+|am\\s+)?(\\d{1,2})\\.?(?:st|nd|rd|th)?\\s+(?:of\\s+)?($monthNames)(?:\\s+(\\d{4}))?")
    private val monthDay = words("(?:on\\s+)?($monthNames)\\s+(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s+(\\d{4}))?")

    private const val CLOCK = "(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|uhr)?"
    private val range = words("(?:from\\s+|de\\s+la\\s+|von\\s+|between\\s+|[iî]ntre\\s+)?$CLOCK\\s*(?:-|–|to|until|till|p[aâ]n[aă]\\s+la|la|bis|and|[sș]i|und)\\s*$CLOCK")
    private val said = words("(?:at|la\\s+ora|la|ora|um|@)\\s*$CLOCK")
    private val plain = words("(\\d{1,2}):(\\d{2})\\s*(am|pm|uhr)?|(\\d{1,2})\\s*(am|pm|uhr)")
    private val length = words("(?:for\\s+|timp\\s+de\\s+|f[uü]r\\s+)?(\\d{1,3})\\s*(h|hours?|hrs?|or[aăe]|stunden?|min|mins|minutes?|minute|minuten)")

    fun read(line: String, today: LocalDate = LocalDate.now()): EventPhrase {
        var rest = " $line "
        var date: LocalDate? = null
        var start: LocalTime? = null
        var end: LocalTime? = null
        var minutes: Long? = null
        var repeat: Repeat? = null
        fun take(match: MatchResult) { rest = rest.removeRange(match.range) .let { it.substring(0, match.range.first) + " " + it.substring(match.range.first) } }

        // "every Monday" says both how often and when first.
        for ((day, names) in DAYS) {
            val every = words("(?:$EVERY)\\s+(?:$names)").find(rest) ?: continue
            repeat = Repeat(RepeatUnit.Weekly)
            date = today.with(TemporalAdjusters.nextOrSame(day))
            take(every)
            break
        }
        if (repeat == null) REPEATS.firstNotNullOfOrNull { (pattern, rule) -> pattern.find(rest)?.let { it to rule } }?.let { (match, rule) ->
            repeat = rule
            take(match)
        }

        if (date == null) DATE_READERS.firstNotNullOfOrNull { it(rest, today) }?.let { (match, day) ->
            date = day
            take(match)
        }
        if (date == null) for ((day, names) in DAYS) {
            val named = words("(?:$ON)(?:$names)").find(rest) ?: continue
            date = today.with(TemporalAdjusters.next(day))
            take(named)
            break
        }

        range.findAll(rest).firstOrNull { it.looksLikeHours() }?.let { match ->
            val g = match.groupValues
            val until = clock(g[4], g[5], g[6]) ?: return@let
            // "2-3pm" is the afternoon for both.
            val from = clock(g[1], g[2], g[3].ifBlank { g[6].takeIf { it.lowercase() == "pm" && g[1].toInt() <= g[4].toInt() }.orEmpty() }) ?: return@let
            start = from
            end = until
            take(match)
        }
        if (start == null) (said.find(rest)?.let { it to clock(it.groupValues[1], it.groupValues[2], it.groupValues[3], spoken = true) }
            ?: plain.find(rest)?.let { m -> m.groupValues.let { g -> m to if (g[1].isNotEmpty()) clock(g[1], g[2], g[3]) else clock(g[4], "", g[5]) } })
            ?.let { (match, time) -> if (time != null) { start = time; take(match) } }
        if (end == null) length.find(rest)?.let { match ->
            val count = match.groupValues[1].toLong()
            val total = if (match.groupValues[2].lowercase().startsWith("m")) count else count * 60
            // A length with no hour said belongs to the title: "Run 30 min".
            if (start != null && total in 1..(24 * 60)) { minutes = total; take(match) }
        }

        val title = rest.replace(LOOSE_ENDS, " ").replace(Regex("\\s+"), " ").trim().trim(',', ';', '-', '–').trim()
        return EventPhrase(title, date, start, end, minutes, repeat)
    }

    private val REPEATS: List<Pair<Regex, Repeat>> = listOf(
        words("(?:$EVERY)\\s+(?:weekday|workday|zi\\s+lucr[aă]toare|werktag)") to Repeat(RepeatUnit.Weekdays),
        words("(?:$EVERY)\\s+(?:other|second)\\s+week|every\\s+2\\s+weeks|la\\s+(?:dou[aă]|2)\\s+s[aă]pt[aă]m[aâ]ni|alle\\s+(?:zwei|2)\\s+wochen") to Repeat(RepeatUnit.Weekly, 2),
        words("daily|zilnic|t[aä]glich|(?:$EVERY)\\s+(?:day|zi|tag)") to Repeat(RepeatUnit.Daily),
        words("weekly|s[aă]pt[aă]m[aâ]nal|w[oö]chentlich|(?:$EVERY)\\s+(?:week|s[aă]pt[aă]m[aâ]n[aă]|woche)") to Repeat(RepeatUnit.Weekly),
        words("monthly|lunar|monatlich|(?:$EVERY)\\s+(?:month|lun[aă]|monat)") to Repeat(RepeatUnit.Monthly),
        words("yearly|annually|anual|j[aä]hrlich|(?:$EVERY)\\s+(?:year|an|jahr)") to Repeat(RepeatUnit.Yearly),
    )

    private val DATE_READERS: List<(String, LocalDate) -> Pair<MatchResult, LocalDate>?> = listOf(
        { text, now -> dayAfterTomorrow.find(text)?.let { it to now.plusDays(2) } },
        { text, now -> tomorrow.find(text)?.let { it to now.plusDays(1) } },
        { text, now -> today.find(text)?.let { it to now } },
        { text, _ -> isoDate.find(text)?.let { m -> dateOf(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { m to it } } },
        { text, now -> dayMonth.findAll(text).firstNotNullOfOrNull { m -> comingDate(m.groupValues[3], monthOf(m.groupValues[2]), m.groupValues[1].toInt(), now)?.let { m to it } } },
        { text, now -> monthDay.findAll(text).firstNotNullOfOrNull { m -> comingDate(m.groupValues[3], monthOf(m.groupValues[1]), m.groupValues[2].toInt(), now)?.let { m to it } } },
        { text, now -> numericDate.findAll(text).firstNotNullOfOrNull { m -> comingDate(m.groupValues[3], m.groupValues[2].toInt(), m.groupValues[1].toInt(), now)?.let { m to it } } },
    )

    /** Small words left alone where a day or an hour stood. */
    private val LOOSE_ENDS = Regex("(?<=\\s)(?:at|on|from|la|pe|de|um|am|von|ora)(?=\\s*$)", RegexOption.IGNORE_CASE)

    private fun monthOf(name: String): Int = MONTHS.indexOfFirst { Regex(it, RegexOption.IGNORE_CASE).matches(name) } + 1

    private fun dateOf(year: Int, month: Int, day: Int): LocalDate? = runCatching { LocalDate.of(year, month, day) }.getOrNull()

    /** Without a year said, the next time that day comes. */
    private fun comingDate(year: String, month: Int, day: Int, now: LocalDate): LocalDate? =
        if (year.isNotEmpty()) dateOf(year.toInt(), month, day)
        else dateOf(now.year, month, day)?.let { if (it < now) dateOf(now.year + 1, month, day) else it }

    /** "10-12" alone may be anything; an hour has a colon, am or pm, or a word that says so before it. */
    private fun MatchResult.looksLikeHours(): Boolean {
        val g = groupValues
        return g[2].isNotEmpty() || g[3].isNotEmpty() || g[5].isNotEmpty() || g[6].isNotEmpty() || !value.trim().first().isDigit()
    }

    private fun clock(hour: String, minute: String, half: String, spoken: Boolean = false): LocalTime? {
        var h = hour.toIntOrNull() ?: return null
        val m = minute.ifEmpty { "0" }.toInt()
        when (half.lowercase()) {
            "pm" -> if (h < 12) h += 12
            "am" -> if (h == 12) h = 0
            // "at 3" is the afternoon; nobody plans for three in the night without saying so.
            "" -> if (spoken && minute.isEmpty() && h in 1..6) h += 12
        }
        return runCatching { LocalTime.of(h, m) }.getOrNull()
    }
}
