package com.mobilefork.hermesagent.ui.automations

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.Cron
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.automations.Routine
import com.mobilefork.hermesagent.automations.RoutineTemplates
import com.mobilefork.hermesagent.automations.RoutineTime
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.agents.AgentBrowserPeek
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.shell.ShellClockSheet
import com.mobilefork.hermesagent.ui.shell.ShellConfirm
import com.mobilefork.hermesagent.ui.shell.ShellDaySheet
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellSubpageHeader
import com.mobilefork.hermesagent.ui.shell.ShellTextTabs
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val RoutineSaver = androidx.compose.runtime.saveable.Saver<Routine, String>(save = { it.toJson() }, restore = { Routine.fromJson(it) })

/**
 * One routine, set up the way a workflow is: its three steps on the board (when it runs, what the agent does,
 * where the results go), then its settings or its runs. An open one saves itself; a new one is made by its button.
 */
@Composable
internal fun RoutineScreen(
    routineId: String?,
    newAgentId: String,
    taught: Routine?,
    memory: AssistMemory,
    host: AssistHost,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenConversation: (String) -> Unit,
) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val store = remember { Automations.store(context) }
    val revision by store.revision.collectAsState()
    val stored = remember(revision, routineId) { routineId?.let(store::routine) }
    if (routineId != null && stored == null) {
        // Deleted, here or from the list.
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val agents = remember { AgentStore(context).list() }
    var draft by rememberSaveable(routineId, stateSaver = RoutineSaver) {
        mutableStateOf(stored ?: taught ?: Routine(id = "", agentId = newAgentId, schedule = RoutineTime().schedule()))
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var savedAt by remember { mutableStateOf(0L) }
    val creating = routineId == null

    // Only what the form edits is compared and saved: the run's own marks (last run, next run) stay the store's.
    fun form(r: Routine) = r.copy(updatedAt = 0, runCount = 0, nextRunAt = 0, lastRunAt = 0, lastStatus = "", lastOutput = "", anchorAt = 0, createdAt = 0, paused = false)
    if (!creating && stored != null) {
        LaunchedEffect(draft) {
            if (form(draft) == form(stored) || draft.schedule.isBlank()) return@LaunchedEffect
            delay(600)
            val now = store.routine(draft.id) ?: return@LaunchedEffect
            Automations.saveRoutine(context, now.copy(
                name = draft.name, agentId = draft.agentId, task = draft.task, schedule = draft.schedule, notify = draft.notify,
                conversation = draft.conversation, model = draft.model, catchUp = draft.catchUp, runLimit = draft.runLimit, rememberLast = draft.rememberLast,
            ))
            savedAt = System.currentTimeMillis()
        }
    }
    val scroll = rememberScrollState()
    val askToNotify = rememberNotificationAsk()
    val scope = rememberCoroutineScope()
    val anchors = remember { List(3) { BringIntoViewRequester() } }
    var confirmDelete by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ShellSubpageHeader(title = draft.name.ifBlank { if (creating) words.newRoutine else words.untitled }, onBack = onBack) {
                if (savedAt > 0) Text(words.saved, style = MaterialTheme.typography.labelMedium, color = LocalHermesGlassTokens.current.mutedText)
                if (!creating && stored != null) RoutineTools(stored, onDelete = { confirmDelete = true })
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(scroll).imePadding().padding(horizontal = ShellPageMargin).padding(bottom = assistClearance()),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                RoutineBoard(
                    draft, words, agents, running = stored?.let { routineState(it) == "running" } == true,
                    onStep = { index ->
                        tab = 0
                        scope.launch { anchors[index].bringIntoView() }
                    },
                )
                if (stored != null) RoutineFacts(stored, words)
                if (stored != null && stored.shownTask.isNotBlank()) ShownTaskNow(stored, words)
                ShellTextTabs(
                    options = listOf(words.settings, words.runs), selectedIndex = tab, onSelect = { if (!creating || it == 0) tab = it },
                    testTagPrefix = "HermesRoutineTab",
                )
                if (tab == 0) {
                    RoutineForm(draft, creating, agents, anchors, showErrors, onChange = { draft = it }, onOpenConversation = onOpenConversation)
                    if (creating) {
                        val ready = draft.task.isNotBlank() && draft.schedule.isNotBlank()
                        Button(
                            onClick = {
                                if (!ready) showErrors = true
                                else {
                                    if (draft.notify) askToNotify()
                                    onOpen(AutomationTarget.routine(Automations.saveRoutine(context, draft).id))
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("HermesRoutineCreate"),
                        ) { Text(words.createRoutine) }
                    }
                } else if (stored != null) {
                    RunsPanel(ownerId = stored.id, routine = true, onOpenRun = {}, openRun = null, onRun = {})
                }
            }
        }
        AssistBar(
            memory = memory, host = host, current = null, routine = draft.takeIf { !creating || it.task.isNotBlank() }, onOpen = onOpen,
            modifier = Modifier.fillMaxSize(),
            onUpdatedRoutine = { updated -> draft = draft.copy(name = updated.name, task = updated.task, schedule = updated.schedule, agentId = updated.agentId, notify = updated.notify, conversation = updated.conversation) },
        )
    }
    if (confirmDelete && stored != null) {
        ShellConfirm(
            words.deleteRoutineConfirm, words.delete, { confirmDelete = false; Automations.deleteRoutine(context, stored.id) }, { confirmDelete = false },
            text = words.deleteRoutineHint, dismiss = words.cancel, destructive = true, confirmTag = "HermesRoutineDeleteConfirm",
        )
    }
}

/** For a routine that was shown in the browser: a first try right away, and the page while it is at work on it. */
@Composable
private fun ShownTaskNow(routine: Routine, words: AutomationWords) {
    val context = LocalContext.current
    when {
        routineState(routine) == "running" -> AgentBrowserPeek(words.watchShown, Modifier.testTag("HermesRoutineBrowser"))
        routine.runCount == 0 && routine.lastRunAt == 0L -> ShellMainButton(words.tryShown, Modifier.testTag("HermesRoutineTry")) { Automations.runRoutine(context, routine.id) }
    }
}

@Composable
private fun RoutineTools(routine: Routine, onDelete: () -> Unit) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val running = routineState(routine) == "running"
    val store = Automations.store(context)
    IconButton(onClick = {
        if (running) store.runs(routine.id, 1).firstOrNull()?.let { Automations.cancel(context, it.id) }
        else Automations.runRoutine(context, routine.id)
    }, modifier = Modifier.testTag("HermesRoutineRun")) {
        Icon(if (running) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, contentDescription = if (running) words.stop else words.runNow, tint = MaterialTheme.colorScheme.primary)
    }
    IconButton(onClick = { Automations.saveRoutine(context, routine.copy(paused = !routine.paused)) }, enabled = !routine.finished, modifier = Modifier.testTag("HermesRoutinePause")) {
        Icon(if (routine.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, contentDescription = if (routine.paused) words.resume else words.pause, tint = MaterialTheme.colorScheme.onSurface)
    }
    IconButton(onClick = onDelete, modifier = Modifier.testTag("HermesRoutineDelete")) {
        Icon(Icons.Outlined.DeleteOutline, contentDescription = words.deleteRoutine, tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** The routine's three steps as linked cards, as they stand on the Mac's board. */
@Composable
private fun RoutineBoard(routine: Routine, words: AutomationWords, agents: List<AgentProfile>, running: Boolean, onStep: (Int) -> Unit) {
    val agent = agents.firstOrNull { it.id == routine.agentId } ?: agents.first { it.isMain }
    val results = if (routine.notify) words.notification else words.keptInRuns
    val steps = listOf(
        Triple(NodeKind.Trigger, words.whenItRuns, words.routineSchedule(routine.schedule)),
        Triple(NodeKind.Agent, agent.name, routine.task.ifBlank { words.instructionRequired }),
        Triple(NodeKind.Output, words.whereResultsGo, results + " · " + if (routine.conversation == "same") words.sameConversation else words.newConversation),
    )
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).testTag("HermesRoutineBoard")) {
        steps.forEachIndexed { index, (kind, title, detail) ->
            if (index > 0) Box(Modifier.padding(start = 30.dp).width(2.dp).height(16.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)))
            Surface(
                onClick = { onStep(index) },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                border = BorderStroke(1.dp, if (running && index == 1) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)),
                modifier = Modifier.fillMaxWidth().testTag("HermesRoutineStep$index"),
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    KindTile(kindIcon(kind, "schedule"))
                    Column(Modifier.weight(1f)) {
                        Text(words.kind(kind).uppercase(words.locale), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = LocalHermesGlassTokens.current.mutedText)
                        Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (running && index == 1) StatusMark("running")
                }
            }
        }
    }
}

@Composable
private fun RoutineFacts(routine: Routine, words: AutomationWords) {
    val state = routineState(routine)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusPill(words.routineStatus(state), when (state) { "on" -> "succeeded"; "paused", "finished" -> "cancelled"; else -> state })
        Text(
            if (routine.nextRunAt > 0) "${words.nextRunLabel}: ${whenText(routine.nextRunAt, words)}" else words.notScheduled,
            style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText,
        )
    }
}

@Composable
private fun RoutineForm(
    draft: Routine,
    creating: Boolean,
    agents: List<AgentProfile>,
    anchors: List<BringIntoViewRequester>,
    showErrors: Boolean,
    onChange: (Routine) -> Unit,
    onOpenConversation: (String) -> Unit,
) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val language = remember { AppSettingsStore(context).load().languageTag }
    var templates by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    // What was shown in the browser is where it starts from.
    if (creating && draft.template != Routine.TAUGHT) {
        FormSection(words.startFrom) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(words.blank, { templates = false; onChange(Routine(id = "", agentId = draft.agentId, schedule = RoutineTime().schedule())) }, "HermesRoutineBlank", filled = !templates && draft.template.isBlank())
                PillButton(words.template, { templates = !templates }, "HermesRoutineTemplate", filled = templates || draft.template.isNotBlank())
            }
            if (templates) {
                var query by rememberSaveable { mutableStateOf("") }
                FormInput(query, { query = it }, "HermesRoutineTemplateSearch", placeholder = words.searchTemplates)
                val found = RoutineTemplates.filter { query.isBlank() || (it.words(it.title, language) + it.words(it.description, language)).contains(query.trim(), ignoreCase = true) }
                if (found.isEmpty()) Text(words.noTemplates, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText)
                found.forEach { template ->
                    Surface(
                        onClick = {
                            templates = false
                            onChange(draft.copy(
                                name = template.words(template.title, language), task = template.words(template.task, language),
                                schedule = template.time.schedule(), template = template.key,
                            ))
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f),
                        modifier = Modifier.fillMaxWidth().testTag("HermesRoutineTemplate_${template.key}"),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(template.words(template.title, language), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
                            Text(template.words(template.description, language), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
                            Text("${words.templateCategory(template.category)} · ${words.routineSchedule(template.time.schedule())}", style = MaterialTheme.typography.labelSmall, color = LocalHermesGlassTokens.current.mutedText)
                        }
                    }
                }
            }
        }
    }
    FormSection {
        FormField(words.name) { FormInput(draft.name, { onChange(draft.copy(name = it.take(200))) }, "HermesRoutineName", placeholder = words.namePlaceholder) }
    }
    Column(Modifier.bringIntoViewRequester(anchors[0])) {
        FormSection(words.whenItRuns) { ScheduleFields(draft.schedule, showErrors) { onChange(draft.copy(schedule = it)) } }
    }
    Column(Modifier.bringIntoViewRequester(anchors[1])) {
        FormSection(words.whatAgentDoes) {
            FormField(words.agent) {
                ChoiceRow(agents, agents.firstOrNull { it.id == draft.agentId } ?: agents.first { it.isMain }, { it.name }, { onChange(draft.copy(agentId = if (it.isMain) "" else it.id)) }, "HermesRoutineAgent")
            }
            FormField(words.instruction, hint = if (showErrors && draft.task.isBlank()) words.instructionRequired else "") {
                FormInput(draft.task, { onChange(draft.copy(task = it)) }, "HermesRoutineTask", placeholder = words.instructionPlaceholder, lines = 5)
            }
        }
    }
    Column(Modifier.bringIntoViewRequester(anchors[2])) {
        FormSection(words.whereResultsGo) {
            SwitchRow(words.notification, words.keptInRuns, draft.notify, { onChange(draft.copy(notify = it)) }, "HermesRoutineNotify")
            FormField(words.conversation, hint = words.conversationHint) {
                ChoiceRow(listOf("same", "new"), draft.conversation, { if (it == "same") words.sameConversation else words.newConversation }, { onChange(draft.copy(conversation = it)) }, "HermesRoutineConversation")
            }
            if (!creating && draft.conversation == "same" && draft.runCount > 0) {
                PillButton(words.openConversation, { onOpenConversation(draft.conversationId) }, "HermesRoutineOpenConversation")
            }
        }
    }
    FormSection {
        PillButton(words.advanced + if (advanced) " ▴" else " ▾", { advanced = !advanced }, "HermesRoutineAdvanced")
        if (advanced) {
            FormField(words.model, hint = words.modelDefault) { FormInput(draft.model, { onChange(draft.copy(model = it.trim())) }, "HermesRoutineModel", placeholder = words.modelPlaceholder) }
            FormField(words.missedRuns, hint = words.missedRunsHint) {
                ChoiceRow(listOf(true, false), draft.catchUp, { if (it) words.missedRunOnce else words.missedSkip }, { onChange(draft.copy(catchUp = it)) }, "HermesRoutineMissed")
            }
            FormField(words.runLimit, hint = words.runLimitHint) {
                FormInput(if (draft.runLimit > 0) draft.runLimit.toString() else "", { onChange(draft.copy(runLimit = it.toIntOrNull()?.coerceIn(0, 9_999) ?: 0)) }, "HermesRoutineLimit", placeholder = words.noLimit, number = true)
            }
            SwitchRow(words.rememberLastRun, words.rememberHint, draft.rememberLast, { onChange(draft.copy(rememberLast = it)) }, "HermesRoutineRemember")
        }
    }
    Spacer(Modifier.size(4.dp))
}

/** When it runs: a frequency, then only the parts that frequency needs. */
@Composable
internal fun ScheduleFields(schedule: String, showErrors: Boolean, onChange: (String) -> Unit) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    var time by rememberSaveable(stateSaver = RoutineTimeSaver) { mutableStateOf(RoutineTime.of(schedule)) }
    // A schedule set from outside the form (a template, the chat bar) shows in it.
    LaunchedEffect(schedule) { if (schedule.isNotBlank() && schedule != time.schedule()) time = RoutineTime.of(schedule) }
    fun set(next: RoutineTime) {
        time = next
        onChange(next.schedule())
    }
    val (hour, minute) = time.time.split(':').map { it.toInt() }
    FormField(words.frequency) {
        ChoiceRow(listOf("daily", "weekdays", "weekly", "monthly", "hourly", "once", "custom"), time.frequency, words::frequencyName, { frequency ->
            set(time.copy(frequency = frequency, date = time.date.ifBlank { LocalDate.now().plusDays(1).toString() }))
        }, "HermesRoutineFrequency")
    }
    if (time.frequency == "weekly") {
        FormField(words.day) {
            // Cron counts from Sunday; the week is shown from Monday.
            ChoiceRow((0..6).toList(), (time.weekday + 6) % 7, { words.weekdays[it] }, { set(time.copy(weekday = (it + 1) % 7)) }, "HermesRoutineWeekday")
        }
    }
    if (time.frequency == "monthly") {
        FormField(words.onDay) {
            FormInput(time.dayOfMonth.toString(), { set(time.copy(dayOfMonth = it.toIntOrNull()?.coerceIn(1, 31) ?: 1)) }, "HermesRoutineMonthDay", number = true)
        }
    }
    if (time.frequency == "once") {
        FormField(words.date) {
            var picking by remember { mutableStateOf(false) }
            PillButton(time.date, { picking = true }, "HermesRoutineDate")
            if (picking) ShellDaySheet(words.date, LocalDate.parse(time.date), { set(time.copy(date = it.toString())) }) { picking = false }
        }
    }
    if (time.frequency == "hourly") {
        FormField(words.minute) {
            FormInput(time.minute.toString(), { set(time.copy(minute = it.toIntOrNull()?.coerceIn(0, 59) ?: 0)) }, "HermesRoutineMinute", number = true)
        }
    }
    if (time.frequency in setOf("daily", "weekdays", "weekly", "monthly", "once")) {
        FormField(words.time) {
            var picking by remember { mutableStateOf(false) }
            PillButton(time.time, { picking = true }, "HermesRoutineTime")
            if (picking) ShellClockSheet(words.time, LocalTime.of(hour, minute), true, { set(time.copy(time = "%02d:%02d".format(it.hour, it.minute))) }) { picking = false }
        }
    }
    if (time.frequency == "custom") {
        FormField(words.cron, hint = words.customHint) {
            FormInput(time.custom, { set(time.copy(custom = it)) }, "HermesRoutineCustom", placeholder = words.customPlaceholder, mono = true)
        }
    }
    val next = remember(schedule) { schedule.takeIf { it.isNotBlank() }?.let { Cron.nextRoutineRun(it, System.currentTimeMillis(), System.currentTimeMillis()) } }
    if (next != null) Text(words.nextRun(whenText(next, words)), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
    else if (schedule.isBlank() && (showErrors || time.frequency == "custom" && time.custom.isNotBlank())) Text(words.scheduleRequired, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

private val RoutineTimeSaver = androidx.compose.runtime.saveable.Saver<RoutineTime, List<Any>>(
    save = { listOf(it.frequency, it.time, it.weekday, it.dayOfMonth, it.minute, it.date, it.custom) },
    restore = { RoutineTime(it[0] as String, it[1] as String, it[2] as Int, it[3] as Int, it[4] as Int, it[5] as String, it[6] as String) },
)
