package com.mobilefork.hermesagent.ui.teach

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.teach.TaughtTask
import com.mobilefork.hermesagent.teach.TeachPlan
import com.mobilefork.hermesagent.teach.TeachStep
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.shell.ShellActionRow
import com.mobilefork.hermesagent.ui.shell.ShellEntryArea
import com.mobilefork.hermesagent.ui.shell.ShellEntryField
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellNotice
import com.mobilefork.hermesagent.ui.shell.ShellQuietButton
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellSwitchRow
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What the agent made of the recording: the plan by which it will do the task alone, a line the person may add,
 * and the last question, whether it runs by itself or only when asked. The plan is asked for as the sheet opens;
 * when no model answers, the steps themselves are the plan and the task still works.
 */
@Composable
internal fun TeachPlanSheet(
    steps: List<TeachStep>,
    end: ShownEnd,
    words: AutomationWords,
    language: String,
    onDismiss: () -> Unit,
    onSchedule: (TaughtTask, String) -> Unit,
    onLearn: (TaughtTask, String) -> Unit,
) {
    val app = LocalContext.current.applicationContext
    var asked by remember { mutableIntStateOf(0) }
    var plan by remember { mutableStateOf<TaughtTask?>(null) }
    // Why there is no plan of the agent's: blank when its answer was no plan.
    var failed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(asked) {
        plan = null
        var why: String? = null
        val made = try {
            withContext(Dispatchers.IO) {
                TeachPlan.read(
                    Automations.workerFor(app) { words }.complete(TeachPlan.instructions(language), TeachPlan.input(steps, end.title, end.text), model = ""),
                    steps,
                )
            }
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (error: Exception) {
            why = error.message
            null
        }
        failed = if (made == null) why.orEmpty() else null
        plan = made ?: TeachPlan.plain(steps, words::shownStep)
    }
    ShellSheet(onDismiss, testTag = "HermesTeachPlan") {
        val task = plan
        if (task == null) {
            ShellNotice(words.planning, Modifier.padding(vertical = 12.dp).testTag("HermesTeachPlanning"), note = words.planningHint(steps.size))
        } else {
            PlanToSettle(task, failed, words, onAgain = { asked++ }, onSchedule = onSchedule, onLearn = onLearn)
        }
    }
}

@Composable
private fun PlanToSettle(
    task: TaughtTask,
    failed: String?,
    words: AutomationWords,
    onAgain: () -> Unit,
    onSchedule: (TaughtTask, String) -> Unit,
    onLearn: (TaughtTask, String) -> Unit,
) {
    var note by rememberSaveable { mutableStateOf("") }
    var alone by rememberSaveable { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ShellSheetHeader(task.name.ifBlank { words.untitled }, note = failed?.let { listOf(words.planFailed, it).filter(String::isNotBlank).joinToString("\n\n") } ?: task.goal)
        PlanLines(task.plan)
        if (task.result.isNotBlank()) {
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(words.planEnd, style = MaterialTheme.typography.labelLarge, color = LocalHermesGlassTokens.current.mutedText)
                Text(task.result, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (failed != null) ShellQuietButton(words.planAgain, Modifier.testTag("HermesTeachPlanAgain")) { onAgain() }
        ShellEntryArea { ShellEntryField(note, { note = it }, words.planNote, "HermesTeachNote") }
        val presses = task.presses.map { it.second }.distinct()
        if (presses.isNotEmpty()) {
            ShellGroup {
                ShellSwitchRow(
                    title = words.pressAlone(presses.take(3).joinToString(", ") { words.quoted(it) }),
                    subtitle = words.pressAloneHint,
                    checked = alone,
                    onChange = { alone = it },
                    switchTag = "HermesTeachPressAlone",
                )
            }
        }
        val ready = task.copy(mayPress = alone && task.presses.isNotEmpty())
        Column(Modifier.testTag("HermesTeachWhen")) {
            ShellSectionLabel(words.whenToRun)
            ShellGroup {
                ShellActionRow(words.onSchedule, R.drawable.ic_tab_calendar, Modifier.testTag("HermesTeachOnSchedule"), subtitle = words.onScheduleHint) { onSchedule(ready, note) }
                ShellActionRow(words.whenAsked, R.drawable.ic_tab_chat, Modifier.testTag("HermesTeachWhenAsked"), subtitle = words.whenAskedHint) { onLearn(ready, note) }
            }
        }
    }
}

/** The plan as it is read: a number and what is done, straight on the sheet. */
@Composable
private fun PlanLines(lines: List<String>) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag("HermesTeachPlanSteps"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        lines.forEachIndexed { index, line ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Text(
                    "${index + 1}",
                    modifier = Modifier.widthIn(min = 18.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = LocalHermesGlassTokens.current.mutedText,
                )
                Text(line, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
