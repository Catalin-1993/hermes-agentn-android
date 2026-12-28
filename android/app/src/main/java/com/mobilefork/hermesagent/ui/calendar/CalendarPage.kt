package com.mobilefork.hermesagent.ui.calendar

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.calendar.CalendarChange
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.CalendarIcs
import com.mobilefork.hermesagent.calendar.CalendarWeather
import com.mobilefork.hermesagent.calendar.DayWeather
import com.mobilefork.hermesagent.calendar.EventReminders
import com.mobilefork.hermesagent.calendar.PhoneCalendar
import com.mobilefork.hermesagent.calendar.Reach
import com.mobilefork.hermesagent.calendar.changeOf
import com.mobilefork.hermesagent.calendar.clashesWith
import com.mobilefork.hermesagent.calendar.occurrences
import com.mobilefork.hermesagent.calendar.occurrencesOf
import com.mobilefork.hermesagent.calendar.on
import com.mobilefork.hermesagent.calendar.removalOf
import com.mobilefork.hermesagent.ui.brain.AgentDoor
import com.mobilefork.hermesagent.ui.brain.AgentSuggestion
import com.mobilefork.hermesagent.ui.brain.AskAgentButton
import com.mobilefork.hermesagent.ui.brain.AskAgentSheet
import com.mobilefork.hermesagent.ui.shell.ShellBottomClearance
import com.mobilefork.hermesagent.ui.shell.ShellDaySheet
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellPageTitle
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.shell.ShellRowBleed
import com.mobilefork.hermesagent.ui.shell.ShellSearchField
import com.mobilefork.hermesagent.ui.shell.ShellTextTabs
import com.mobilefork.hermesagent.ui.shell.ShellUndoBar
import com.mobilefork.hermesagent.ui.shell.bleed
import com.mobilefork.hermesagent.ui.shell.rememberShellUndoState
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MONTH = 0
private const val WEEK = 1
private const val DAY = 2
private const val AGENDA = 3

private val DaySaver = Saver<LocalDate, String>(save = { it.toString() }, restore = { LocalDate.parse(it) })
private val DayAndIdSaver = Saver<Pair<LocalDate, String>?, String>(save = { it?.let { (day, id) -> "$day $id" }.orEmpty() }, restore = { text -> text.takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it.substringBefore(' ')) to it.substringAfter(' ') } })

/** What is being written in the event form: a new event, or one of the calendar on one of its days. */
private data class Editing(val event: CalendarEvent, val isNew: Boolean)

/**
 * The calendar: a month, a week, a day or the coming days, the event a tap opens, and the agent, which reads
 * and changes the same events.
 */
@Composable
internal fun CalendarPage(
    events: List<CalendarEvent>,
    onChange: (CalendarChange) -> Unit,
    pageTitle: (String) -> String?,
    /** Opens a page of the library from the day it was on. */
    onOpenPage: (String, LocalDate) -> Unit,
    /** Makes a page of the library for an event and answers with its id. */
    onAddPage: (CalendarEvent) -> String,
    door: AgentDoor,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    startDay: LocalDate? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val firstWeekday = remember { firstDayOfWeek() }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var day by rememberSaveable(stateSaver = DaySaver) { mutableStateOf(startDay ?: LocalDate.now()) }
    var view by rememberSaveable { mutableIntStateOf(MONTH) }
    var agendaFrom by rememberSaveable(stateSaver = DaySaver) { mutableStateOf(LocalDate.now()) }
    var agendaTo by rememberSaveable(stateSaver = DaySaver) { mutableStateOf(LocalDate.now().plusDays(60)) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable(stateSaver = DayAndIdSaver) { mutableStateOf<Pair<LocalDate, String>?>(null) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var options by rememberSaveable { mutableStateOf(false) }
    var jumping by rememberSaveable { mutableStateOf(false) }
    var optionsOnWeather by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val undo = rememberShellUndoState()
    val scroll = rememberScrollState()

    // What is on the phone and outside may change while the app is away.
    var visits by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now()
        visits++
        onPauseOrDispose { }
    }
    val (from, to) = remember(view, day.withDayOfMonth(1), agendaFrom, agendaTo) {
        // The neighbours are ready before a swipe reaches them.
        if (view == AGENDA) agendaFrom to agendaTo else day.withDayOfMonth(1).let { it.minusMonths(1).minusDays(7) to it.plusMonths(2).plusDays(14) }
    }
    var phoneEvents by remember { mutableStateOf(emptyList<CalendarEvent>()) }
    LaunchedEffect(from, to, visits) { phoneEvents = withContext(Dispatchers.IO) { PhoneCalendar.read(context, from, to) } }
    var weather by remember { mutableStateOf(emptyMap<LocalDate, DayWeather>()) }
    LaunchedEffect(visits) { weather = withContext(Dispatchers.IO) { CalendarWeather.forecast(context) } }
    val occurrences = remember(events, phoneEvents, from, to) { occurrencesOf(events + phoneEvents, from, to) }

    // A reminder that was tapped, or an event named on a page of the library, opens here.
    val asked by EventReminders.openRequests.collectAsState()
    LaunchedEffect(asked, events) {
        val (askedDay, id) = asked ?: return@LaunchedEffect
        if (events.isEmpty()) return@LaunchedEffect
        EventReminders.openRequests.value = null
        day = askedDay
        if (events.any { it.id == id }) opened = askedDay to id
    }

    fun change(change: CalendarChange, said: String) {
        onChange(change)
        undo.show(said) { onChange(change.undone()) }
    }
    fun startNew(at: LocalDateTime) {
        editing = Editing(CalendarEvent(title = "", start = at, end = at.plusHours(1), reminders = EventReminders.usual(context)), isNew = true)
    }
    fun startNewOn(on: LocalDate) = startNew(on.atTime(nextHour()))
    fun share(text: String) = runCatching {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { CalendarIcs.read(it.readText()) } }.getOrNull().orEmpty()
            }
            if (found.isEmpty()) undo.show(CalendarWords.importFailed)
            else {
                change(CalendarChange(emptyList(), found), CalendarWords.imported(found.size))
                day = (found.filter { it.lastDay >= today }.minByOrNull { it.start } ?: found.first()).firstDay
            }
        }
    }

    BackHandler {
        when {
            searching -> { searching = false; query = "" }
            view != MONTH -> view = MONTH
            else -> onBack()
        }
    }

    val bottom = PaddingValues(bottom = ShellBottomClearance + 64.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    CompositionLocalProvider(LocalTwentyFourHours provides remember { DateFormat.is24HourFormat(context) }) {
        Box(modifier.fillMaxSize().testTag("HermesCalendarPage")) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                if (searching) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = ShellPageMargin, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShellSearchField(query, { query = it }, CalendarWords.search, "HermesCalendarSearch", Modifier.weight(1f), autoFocus = true)
                        ShellRoundButton(R.drawable.ic_action_close, CalendarWords.close, { searching = false; query = "" })
                    }
                    val found = remember(events, phoneEvents, query, today) { searchEvents(events + phoneEvents, query, today) }
                    SearchResults(query, found, bottom) { opened = it.day to it.event.id }
                    return@Column
                }
                ShellPageTitle(CalendarWords.title, Modifier.padding(horizontal = ShellPageMargin)) {
                    ShellRoundButton(R.drawable.ic_ui_search, CalendarWords.search, { searching = true }, testTag = "HermesCalendarSearchOpen")
                    ShellRoundButton(R.drawable.ic_ui_plus, CalendarWords.add, { startNewOn(if (view == AGENDA) today else day) }, testTag = "HermesCalendarAdd")
                }
                Row(Modifier.fillMaxWidth().padding(start = ShellPageMargin, end = ShellPageMargin - 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShellTextTabs(CalendarWords.views, view, { view = it }, Modifier.weight(1f), testTagPrefix = "HermesCalendarView")
                    IconButton(onClick = { optionsOnWeather = false; options = true }, modifier = Modifier.testTag("HermesCalendarMore")) {
                        Icon(painterResource(R.drawable.ic_ui_more_horiz), contentDescription = CalendarWords.more, tint = LocalHermesGlassTokens.current.mutedText)
                    }
                }
                if (view != AGENDA) {
                    val span = when (view) { WEEK -> Span.Week; DAY -> Span.Day; else -> Span.Month }
                    PeriodLine(
                        text = when (span) { Span.Month -> CalendarWords.month(day); Span.Week -> CalendarWords.week(day.weekStart(firstWeekday)); Span.Day -> CalendarWords.day(day, today) },
                        away = span.page(day, firstWeekday) != span.page(today, firstWeekday),
                        onToday = { day = today },
                        onJump = {
                            jumping = true
                        },
                        onStep = { by -> day = span.dayOn(span.page(day, firstWeekday) + by, firstWeekday, day, today) },
                    )
                }
                when (view) {
                    MONTH -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottom.calculateBottomPadding())) {
                        WeekdayNames(firstWeekday, Modifier.padding(horizontal = ShellPageMargin - 6.dp).padding(top = 4.dp, bottom = 4.dp))
                        PeriodPager(Span.Month, day, firstWeekday, { day = it }) { month ->
                            Box(Modifier.padding(horizontal = ShellPageMargin - 6.dp)) { MonthGrid(month, firstWeekday, day, today, occurrences) { day = it } }
                        }
                        Column(Modifier.padding(horizontal = ShellPageMargin)) {
                            DayHeading(CalendarWords.day(day, today), weather = weather[day], onWeather = { optionsOnWeather = true; options = true })
                            Box(Modifier.bleed(ShellRowBleed)) {
                                DayEvents(day, occurrences.on(day), onOpen = { opened = it.day to it.event.id }, onAdd = { startNewOn(day) })
                            }
                        }
                    }
                    AGENDA -> Agenda(
                        occurrences, agendaFrom, today, weather, bottom,
                        onWeather = { optionsOnWeather = true; options = true },
                        onOpen = { opened = it.day to it.event.id },
                        onAdd = { startNewOn(today) },
                        onEarlier = { agendaFrom = agendaFrom.minusMonths(1) },
                        onLater = { agendaTo = agendaTo.plusMonths(2) },
                    )
                    else -> {
                        val span = if (view == WEEK) Span.Week else Span.Day
                        androidx.compose.runtime.key(view) {
                            PeriodPager(span, day, firstWeekday, { day = it }, Modifier.fillMaxSize()) { start ->
                                Box(Modifier.padding(horizontal = ShellPageMargin)) {
                                    Timeline(
                                        days = if (span == Span.Week) List(7) { start.plusDays(it.toLong()) } else listOf(start),
                                        first = firstWeekday, chosen = if (span == Span.Week) day else start, today = today, occurrences = occurrences, scroll = scroll, bottom = bottom,
                                        // In the week a touch on a day opens that day.
                                        onDay = { day = it; view = DAY },
                                        onOpen = { opened = it.day to it.event.id },
                                        onAdd = ::startNew,
                                        onMove = { occurrence, at ->
                                            events.firstOrNull { it.id == occurrence.event.id }?.let { saved ->
                                                val moved = occurrence.event.copy(start = at, end = at.plusMinutes(occurrence.event.minutes))
                                                change(changeOf(saved, occurrence.day, moved, Reach.ThisDay), CalendarWords.saved)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(end = ShellPageMargin, bottom = ShellBottomClearance + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
                AskAgentButton(CalendarWords.ask) { asking = true }
            }
            ShellUndoBar(undo, CalendarWords.undo, Modifier.align(Alignment.BottomCenter).padding(horizontal = ShellPageMargin).padding(bottom = ShellBottomClearance + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()))
        }

        opened?.let { (openedDay, id) ->
            val saved = events.firstOrNull { it.id == id }
            // Between the tap and now the agent may have moved it or taken it out.
            val event = saved?.occurrences(openedDay, openedDay)?.firstOrNull { it.day == openedDay }?.event ?: saved ?: phoneEvents.firstOrNull { it.id == id }
            if (event == null) {
                LaunchedEffect(id) { opened = null }
                return@let
            }
            val close = { opened = null }
            EventDetails(
                event = event,
                pageTitle = event.pageId?.let(pageTitle),
                actions = EventActions(
                    onEdit = { close(); editing = Editing(event, isNew = false) },
                    onPage = {
                        close()
                        val page = event.pageId?.takeIf { pageTitle(it) != null }
                            // The page is about the event, not about one of its days.
                            ?: onAddPage(event).also { added -> saved?.let { onChange(CalendarChange(listOf(it), listOf(it.copy(pageId = added)))) } }
                        onOpenPage(page, openedDay)
                    },
                    onPrepare = { close(); door.ask(preparePrompt(event)) },
                    onShare = { close(); share(CalendarWords.plain(event)) },
                    onDuplicate = {
                        close()
                        change(CalendarChange(emptyList(), listOf(CalendarEvent(title = event.title, start = event.start, end = event.end, allDay = event.allDay, reminders = event.reminders, category = if (event.fromPhone) CalendarEvent.DEFAULT_CATEGORY else event.category, location = event.location, notes = event.notes))), CalendarWords.copied)
                    },
                    onDelete = { reach -> close(); saved?.let { change(removalOf(it, openedDay, reach), CalendarWords.deleted) } },
                    onOpenInPhone = { close(); PhoneCalendar.open(context, event) },
                ),
                onDismiss = close,
            )
        }

        editing?.let { form ->
            EventForm(
                initial = form.event,
                isNew = form.isNew,
                clashes = { clashesWith(it, events + phoneEvents) },
                onSave = { written, reach ->
                    editing = null
                    day = written.firstDay
                    val saved = events.firstOrNull { it.id == form.event.id }
                    if (form.isNew || saved == null) change(CalendarChange(emptyList(), listOf(written)), CalendarWords.added)
                    else change(changeOf(saved, form.event.firstDay, written, reach), CalendarWords.saved)
                },
                onDismiss = { editing = null },
            )
        }

        if (jumping) ShellDaySheet(CalendarWords.goTo, day, { day = it }) { jumping = false }

        if (options) {
            CalendarOptions(
                startOnWeather = optionsOnWeather,
                onPlanDay = { options = false; door.ask(planPrompt(today)) },
                onImport = { options = false; importer.launch(arrayOf("text/calendar", "application/ics", "text/plain", "application/octet-stream")) },
                onExport = { options = false; exportCalendar(context, events) },
                onChanged = { visits++ },
                onDismiss = { options = false },
            )
        }

        if (asking) {
            AskAgentSheet(
                title = CalendarWords.askTitle,
                note = if (view == AGENDA) "" else CalendarWords.day(day, today),
                context = "About my calendar in this app" + if (view == AGENDA) ":" else ", on $day:",
                hint = CalendarWords.askHint,
                suggestions = listOf(
                    AgentSuggestion("Plan this day", R.drawable.ic_tab_calendar, planPrompt(if (view == AGENDA) today else day)),
                    AgentSuggestion("Find a free hour this week", R.drawable.ic_ui_search, "Use brain_calendar with action free to find one free hour in the next 7 days of my calendar. Show me the three best times and ask which one to book."),
                    AgentSuggestion("Sum up the coming week", R.drawable.ic_topic_chart, "List the next 7 days of my calendar with brain_calendar and sum them up: what matters most, what clashes, and what I should prepare."),
                ),
                door = door,
                onDismiss = { asking = false },
            )
        }
    }
}

/** The month, week or day on the page; a tap jumps to any other, the arrows go one on, Today comes back. */
@Composable
private fun PeriodLine(text: String, away: Boolean, onToday: () -> Unit, onJump: () -> Unit, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = ShellPageMargin - 4.dp, end = ShellPageMargin - 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onJump).padding(horizontal = 4.dp, vertical = 8.dp).testTag("HermesCalendarPeriod"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        if (away) TextButton(onClick = onToday, modifier = Modifier.testTag("HermesCalendarToday")) { Text(CalendarWords.today) }
        listOf(-1 to CalendarWords.previous, 1 to CalendarWords.next).forEach { (by, label) ->
            IconButton(onClick = { onStep(by) }, modifier = Modifier.testTag(if (by < 0) "HermesCalendarPrevious" else "HermesCalendarNext")) {
                Icon(painterResource(R.drawable.ic_ui_chevron_right), contentDescription = label, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp).graphicsLayer { scaleX = by.toFloat() })
            }
        }
    }
}

internal fun preparePrompt(event: CalendarEvent): String =
    "Help me prepare for this event from my calendar:\n\n${CalendarWords.plain(event)}\n\n" +
        (event.pageId?.let { "Its notes page in my Library has the id $it; read it first. " } ?: "") +
        "Look in my Library for notes that belong to it, then give me a short list of what to prepare and what to ask."

internal fun planPrompt(day: LocalDate): String =
    "Plan my day $day. Read that day in my calendar with brain_calendar, look at the free times around the events, and suggest a realistic order for the day. Ask me before you add anything."

private fun exportCalendar(context: Context, events: List<CalendarEvent>) {
    runCatching {
        val file = File(File(context.cacheDir, "shared").apply { mkdirs() }, "calendar.ics").apply { writeText(CalendarIcs.write(events)) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).setType("text/calendar").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
