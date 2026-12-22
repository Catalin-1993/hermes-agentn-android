package com.mobilefork.hermesagent.ui.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.goals.Goal
import com.mobilefork.hermesagent.goals.GoalCategory
import com.mobilefork.hermesagent.goals.GoalStep
import com.mobilefork.hermesagent.goals.GoalStore
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.ShellExtraStrings
import com.mobilefork.hermesagent.ui.shell.ShellChoiceChip
import com.mobilefork.hermesagent.ui.shell.ShellEntryField
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.theme.AlertDialog
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedButton
import com.mobilefork.hermesagent.ui.theme.Switch
import com.mobilefork.hermesagent.ui.theme.TextButton
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** The dates offered for a new goal, with the name each carries. */
internal enum class GoalDeadline(val label: (ShellExtraStrings) -> String) {
    None(ShellExtraStrings::goalDeadlineNone),
    Today(ShellExtraStrings::goalDeadlineToday),
    Week(ShellExtraStrings::goalDeadlineWeek),
    Month(ShellExtraStrings::goalDeadlineMonth),
}

/** The last day a choice allows, as YYYY-MM-DD: this Sunday for a week, the month's last day for a month. */
internal fun goalDeadlineDate(choice: GoalDeadline, today: Calendar): String {
    val day = today.clone() as Calendar
    when (choice) {
        GoalDeadline.None -> return ""
        GoalDeadline.Today -> Unit
        GoalDeadline.Week -> day.add(Calendar.DAY_OF_MONTH, (Calendar.SUNDAY - day.get(Calendar.DAY_OF_WEEK) + 7) % 7)
        GoalDeadline.Month -> day.set(Calendar.DAY_OF_MONTH, day.getActualMaximum(Calendar.DAY_OF_MONTH))
    }
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(day.time)
}

/** A stored date the way the person writes dates; blank for none. */
@Composable
internal fun goalDateText(date: String): String {
    if (date.isBlank()) return ""
    val locale = LocalConfiguration.current.locales[0]
    val day = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date) }.getOrNull() ?: return date
    return SimpleDateFormat("d MMM yyyy", locale).format(day)
}

@Composable
internal fun NewGoalSheet(
    startCategory: GoalCategory,
    agentName: String,
    onDismiss: () -> Unit,
    onCreate: (Goal, withPlan: Boolean) -> Unit,
) {
    val shell = LocalShellStrings.current
    val words = LocalAgentHubStrings.current
    val glass = LocalHermesGlassTokens.current
    var title by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable { mutableStateOf("") }
    var deadline by rememberSaveable { mutableStateOf(GoalDeadline.None) }
    var withPlan by rememberSaveable { mutableStateOf(true) }
    val category = startCategory.words(words)
    ShellEntrySheet(
        title = if (startCategory == GoalCategory.Other) shell.newGoal else category.title,
        onDismiss = onDismiss,
        testTag = "HermesNewGoalSheet",
    ) {
        ShellGroupCard {
            ShellEntryField(
                value = title,
                onValueChange = { title = it.take(GoalStore.MAX_TITLE_CHARS) },
                placeholder = shell.extra.goalNamePrompt,
                testTag = "HermesKanbanTitleInput",
                primary = true,
                autoFocus = true,
            )
            ShellRowDivider(startInset = 16.dp)
            ShellEntryField(
                value = details,
                onValueChange = { details = it },
                placeholder = shell.extra.goalDetailsPrompt,
                testTag = "HermesKanbanBodyInput",
            )
        }
        if (category.examples.isNotEmpty()) {
            ChipRow {
                category.examples.forEachIndexed { index, example ->
                    ShellChoiceChip(label = example, selected = title == example, onClick = { title = example }, testTag = "HermesGoalExample$index")
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(shell.extra.goalDeadlineTitle, style = MaterialTheme.typography.labelMedium, color = glass.mutedText)
            ChipRow {
                GoalDeadline.entries.forEach { choice ->
                    ShellChoiceChip(
                        label = choice.label(shell.extra),
                        selected = deadline == choice,
                        onClick = { deadline = choice },
                        testTag = "HermesGoalDeadline_${choice.name}",
                    )
                }
            }
        }
        ShellGroupCard {
            ShellListRow(
                title = words.goalPlanTitle(agentName),
                subtitle = words.goalPlanBody,
                onClick = { withPlan = !withPlan },
                trailing = { Switch(checked = withPlan, onCheckedChange = { withPlan = it }, modifier = Modifier.testTag("HermesGoalPlanSwitch")) },
            )
        }
        Button(
            onClick = {
                onCreate(
                    Goal(
                        id = "",
                        category = startCategory,
                        title = title,
                        details = details.trim(),
                        deadline = goalDeadlineDate(deadline, Calendar.getInstance()),
                    ),
                    withPlan,
                )
            },
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("HermesKanbanCreateButton"),
            enabled = title.isNotBlank(),
        ) { Text(shell.createGoal) }
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** One goal: its words, its plan as a list to tick, and what can be done with it. Changes are kept at once. */
@Composable
internal fun GoalSheet(
    goal: Goal,
    onChange: ((Goal) -> Goal) -> Unit,
    onAskAgent: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shell = LocalShellStrings.current
    val words = LocalAgentHubStrings.current
    val glass = LocalHermesGlassTokens.current
    var title by rememberSaveable(goal.id) { mutableStateOf(goal.title) }
    var details by rememberSaveable(goal.id) { mutableStateOf(goal.details) }
    var newStep by rememberSaveable(goal.id) { mutableStateOf("") }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val meta = listOf(goal.category.words(words).title, goalDateText(goal.deadline).let { if (it.isBlank()) "" else shell.extra.goalDeadlineLine(it) })
    ShellEntrySheet(title = meta.filter { it.isNotBlank() }.joinToString(" · "), onDismiss = onDismiss, testTag = "HermesGoalSheet") {
        ShellGroupCard {
            ShellEntryField(
                value = title,
                onValueChange = { text ->
                    title = text.take(GoalStore.MAX_TITLE_CHARS)
                    // An empty box is only a moment of typing; the goal keeps its last name.
                    if (title.isNotBlank()) onChange { it.copy(title = title.trim()) }
                },
                placeholder = shell.goalName,
                testTag = "HermesGoalTitle",
                primary = true,
            )
            ShellRowDivider(startInset = 16.dp)
            ShellEntryField(
                value = details,
                onValueChange = { text -> details = text; onChange { it.copy(details = text.trim()) } },
                placeholder = shell.goalDetails,
                testTag = "HermesGoalDetails",
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    words.goalStepsTitle,
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    if (goal.steps.isEmpty()) words.goalStepsEmpty else words.goalStepsDone(goal.stepsDone, goal.steps.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.mutedText,
                )
            }
            ShellGroupCard {
                goal.steps.forEachIndexed { index, step ->
                    GoalStepRow(
                        step = step,
                        onToggle = { done -> onChange { now -> now.withStep(index, step) { it.copy(done = done) } } },
                        onRemove = { onChange { now -> now.withStep(index, step) { null } } },
                    )
                    ShellRowDivider(startInset = 52.dp)
                }
                fun addStep() {
                    val text = newStep.trim()
                    if (text.isEmpty()) return
                    onChange { it.copy(steps = (it.steps + GoalStep(text)).take(GoalStore.MAX_STEPS)) }
                    newStep = ""
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ShellEntryField(
                        value = newStep,
                        onValueChange = { newStep = it },
                        placeholder = words.goalAddStep,
                        testTag = "HermesGoalNewStep",
                        primary = true,
                        onDone = ::addStep,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = ::addStep, enabled = newStep.isNotBlank(), modifier = Modifier.padding(end = 4.dp).testTag("HermesGoalAddStep")) {
                        Icon(painterResource(R.drawable.ic_ui_plus), contentDescription = words.goalAddStep, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!goal.isDone) {
                Button(onClick = onAskAgent, modifier = Modifier.fillMaxWidth().height(50.dp).testTag("HermesGoalAskAgent")) {
                    Text(if (goal.steps.isEmpty()) words.goalAskPlan else words.goalAskUpdate)
                }
            }
            OutlinedButton(
                onClick = {
                    onChange { it.copy(doneAtEpochMs = if (goal.isDone) 0L else System.currentTimeMillis()) }
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("HermesGoalDone"),
            ) { Text(if (goal.isDone) words.goalReopen else shell.completeGoal) }
            TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth().testTag("HermesGoalDelete")) {
                Text(words.goalDelete, color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(words.goalDelete) },
            text = { Text(words.goalDeleteConfirm) },
            confirmButton = {
                TextButton(onClick = onDelete, modifier = Modifier.testTag("HermesGoalDeleteConfirm")) {
                    Text(shell.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(shell.cancel) } },
        )
    }
}

/** Changes one step, or removes it on null, but only if the agent has not rewritten the plan under the finger. */
private fun Goal.withStep(index: Int, expected: GoalStep, change: (GoalStep) -> GoalStep?): Goal {
    if (steps.getOrNull(index)?.text != expected.text) return this
    return copy(steps = steps.mapIndexedNotNull { i, step -> if (i == index) change(step) else step })
}

@Composable
private fun GoalStepRow(step: GoalStep, onToggle: (Boolean) -> Unit, onRemove: () -> Unit) {
    val glass = LocalHermesGlassTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(value = step.done, role = Role.Checkbox, onValueChange = onToggle)
            .padding(start = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (step.done) glass.success else Color.Transparent)
                .border(1.8.dp, if (step.done) glass.success else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (step.done) {
                Icon(painterResource(R.drawable.ic_ui_check), contentDescription = null, tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(14.dp))
            }
        }
        Text(
            step.text,
            modifier = Modifier.weight(1f).padding(vertical = 10.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = if (step.done) glass.mutedText else MaterialTheme.colorScheme.onSurface,
            textDecoration = if (step.done) TextDecoration.LineThrough else null,
        )
        IconButton(onClick = onRemove) {
            Icon(
                painterResource(R.drawable.ic_action_close),
                contentDescription = LocalAgentHubStrings.current.goalRemoveStep,
                tint = glass.mutedText,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
