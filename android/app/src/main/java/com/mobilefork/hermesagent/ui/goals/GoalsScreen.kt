package com.mobilefork.hermesagent.ui.goals

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.KanbanBridge
import com.mobilefork.hermesagent.goals.Goal
import com.mobilefork.hermesagent.goals.GoalCategory
import com.mobilefork.hermesagent.goals.GoalStore
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellPageTitle
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val BOARD_IMPORT_TRIES = 12
private const val BOARD_IMPORT_WAIT_MS = 1_500L

/**
 * The person's goals: what is being tracked, then the parts of life a new goal can be created in. A flat
 * page with no cards. [onAskAgent] sends the agent a request about one goal; its plan comes back into the
 * same list through the brain_goals tool.
 */
@Composable
internal fun GoalsScreen(
    agentName: String,
    onAskAgent: (String) -> Unit,
    modifier: Modifier = Modifier,
    extraBottomSpacing: Dp = 0.dp,
    /** False where the page already has a header with its name. */
    showTitle: Boolean = true,
) {
    val context = LocalContext.current
    val shell = LocalShellStrings.current
    val words = LocalAgentHubStrings.current
    val glass = LocalHermesGlassTokens.current
    val goals by GoalStore.goals.collectAsState()
    var newGoalIn by rememberSaveable { mutableStateOf<String?>(null) }
    var openGoalId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            GoalStore.load(context)
            // The agent's runtime may still be starting; what was on the old board waits for it.
            var triesLeft = BOARD_IMPORT_TRIES
            while (!GoalStore.isBoardImported(context) && triesLeft-- > 0) {
                val board = KanbanBridge.ensureBoard(context).takeIf { it.ok }?.let { KanbanBridge.listBoard(context) }
                if (board?.ok == true) GoalStore.importBoard(context, board.tasks) else delay(BOARD_IMPORT_WAIT_MS)
            }
        }
    }

    val (done, tracked) = goals.partition { it.isDone }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("HermesKanbanScreen"),
        contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, top = 8.dp, bottom = extraBottomSpacing + 12.dp),
    ) {
        if (showTitle) {
            item(key = "title") { ShellPageTitle(title = shell.goalsTitle) }
        }
        item(key = "tracking") {
            Row(modifier = Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                GoalsHeading(shell.goalsTracking, Modifier.weight(1f))
                PlusButton(shell.newGoal, "HermesKanbanNewButton") { newGoalIn = GoalCategory.Other.key }
            }
            if (tracked.isEmpty()) {
                Text(
                    words.goalsTrackingEmpty,
                    style = MaterialTheme.typography.bodyLarge,
                    color = glass.mutedText,
                    modifier = Modifier.padding(bottom = 4.dp).testTag("HermesGoalsEmpty"),
                )
            }
        }
        items(tracked, key = { it.id }) { goal -> GoalRow(goal) { openGoalId = goal.id } }
        item(key = "create") {
            Box(modifier = Modifier.padding(top = 20.dp, bottom = 22.dp)) { ShellRowDivider() }
            GoalsHeading(words.goalsCreateTitle)
            Text(
                words.goalsCreateBody,
                style = MaterialTheme.typography.bodyLarge,
                color = glass.mutedText,
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
            )
        }
        items(GoalCategory.entries, key = { "category-${it.key}" }) { category ->
            CategoryRow(category) { newGoalIn = category.key }
        }
        if (done.isNotEmpty()) {
            item(key = "done") {
                Box(modifier = Modifier.padding(top = 16.dp, bottom = 22.dp)) { ShellRowDivider() }
                GoalsHeading(shell.goalsDone, Modifier.padding(bottom = 4.dp))
            }
            items(done, key = { it.id }) { goal -> GoalRow(goal) { openGoalId = goal.id } }
        }
    }

    newGoalIn?.let { key ->
        NewGoalSheet(
            startCategory = GoalCategory.fromKey(key),
            agentName = agentName,
            onDismiss = { newGoalIn = null },
            onCreate = { goal, withPlan ->
                newGoalIn = null
                val saved = GoalStore.add(context, goal)
                if (withPlan) onAskAgent(words.goalPlanPrompt(saved.title, saved.id))
            },
        )
    }
    openGoalId?.let { id ->
        val goal = goals.firstOrNull { it.id == id }
        if (goal == null) {
            openGoalId = null
        } else {
            GoalSheet(
                goal = goal,
                onChange = { transform -> GoalStore.update(context, id, transform) },
                onAskAgent = {
                    openGoalId = null
                    onAskAgent(if (goal.steps.isEmpty()) words.goalPlanPrompt(goal.title, id) else words.goalUpdatePrompt(goal.title, id))
                },
                onDelete = {
                    openGoalId = null
                    GoalStore.delete(context, id)
                },
                onDismiss = { openGoalId = null },
            )
        }
    }
}

@Composable
private fun GoalsHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onBackground,
    )
}

@Composable
private fun PlusButton(label: String, testTag: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag(testTag),
        contentAlignment = Alignment.CenterEnd,
    ) { PlusMark() }
}

@Composable
private fun PlusMark() {
    Icon(
        painter = painterResource(R.drawable.ic_ui_plus),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.size(24.dp),
    )
}

@Composable
private fun CategoryRow(category: GoalCategory, onClick: () -> Unit) {
    val words = LocalAgentHubStrings.current
    val title = category.words(words).title
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClickLabel = words.goalsAdd(title), onClick = onClick)
            .testTag("HermesGoalCategory_${category.key}"),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(category.iconRes),
            contentDescription = null,
            tint = LocalHermesGlassTokens.current.mutedText,
            modifier = Modifier.size(24.dp),
        )
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        PlusMark()
    }
}

@Composable
private fun GoalRow(goal: Goal, onOpen: () -> Unit) {
    val words = LocalAgentHubStrings.current
    val line = listOf(
        if (goal.steps.isEmpty()) goal.category.words(words).title else words.goalStepsDone(goal.stepsDone, goal.steps.size),
        goalDateText(goal.deadline),
    ).filter { it.isNotBlank() }.joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onOpen)
            .padding(vertical = 8.dp)
            .testTag("HermesGoal_${goal.id}"),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GoalProgress(goal)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                goal.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (goal.isDone) 0.6f else 1f),
                textDecoration = if (goal.isDone) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(line, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ShellChevron()
    }
}

/** The category's icon inside a ring that fills as the steps are done. */
@Composable
internal fun GoalProgress(goal: Goal, size: Dp = 44.dp) {
    val glass = LocalHermesGlassTokens.current
    val part = if (goal.isDone) 1f else if (goal.steps.isEmpty()) 0f else goal.stepsDone / goal.steps.size.toFloat()
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { part },
            modifier = Modifier.fillMaxSize(),
            color = glass.success,
            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            strokeWidth = 2.5.dp,
            gapSize = 0.dp,
        )
        Icon(
            painter = painterResource(if (goal.isDone) R.drawable.ic_ui_check else goal.category.iconRes),
            contentDescription = null,
            tint = if (goal.isDone) glass.success else MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}
