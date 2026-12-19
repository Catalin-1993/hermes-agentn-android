package com.mobilefork.hermesagent.ui.chat

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.LocalWorkStageStrings
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import kotlinx.coroutines.delay

/** What a reply's work line needs: the turn's steps, and whether the agent is still on it. */
internal data class WorkTrail(
    val replyId: String,
    val steps: List<ChatWorkStep>,
    val live: Boolean,
    val onOpen: () -> Unit,
)

/** Each live label stays at least this long, so quick steps read as calm change rather than flicker. */
private const val LIVE_LABEL_MIN_MILLIS = 700L

/** The person asked Android to remove animations (Developer options or Accessibility). */
@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

/** The newest [target], but each value held on screen at least [minMillis]; a newer target replaces a waiting one. */
@Composable
private fun rememberHeldText(target: String, minMillis: Long): String {
    var shown by remember { mutableStateOf(target) }
    var changedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(target) {
        if (target == shown) return@LaunchedEffect
        val wait = minMillis - (SystemClock.uptimeMillis() - changedAt)
        if (wait > 0) delay(wait)
        shown = target
        changedAt = SystemClock.uptimeMillis()
    }
    return shown
}

/**
 * The reply's work line. While the agent works: three dots, then the step it is on, changing as it moves
 * on. Once the turn is over: a quiet summary ("Ran 5 commands, used a tool"). Either way a chevron says
 * it opens the steps.
 */
@Composable
internal fun WorkTrailLine(trail: WorkTrail, modifier: Modifier = Modifier) {
    val shell = LocalShellStrings.current
    val stages = LocalWorkStageStrings.current
    val glass = LocalHermesGlassTokens.current
    val reduced = rememberReducedMotion()
    val canOpen = trail.steps.isNotEmpty()
    val liveTarget = liveWorkLabel(trail.steps, shell, stages)
    val liveLabel = rememberHeldText(liveTarget, if (reduced) 0L else LIVE_LABEL_MIN_MILLIS)
    val failed = !trail.live && trail.steps.any { it.failed }
    val openLabel = shell.extra.stepsShow
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (canOpen) {
                    Modifier.clickable(role = Role.Button, onClickLabel = openLabel, onClick = trail.onOpen)
                } else {
                    Modifier
                },
            )
            .heightIn(min = 32.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag("HermesWorkTrail"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (trail.live) {
            if (reduced) StillDots() else TypingDots(dotSize = 6.dp)
        } else if (failed) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = shell.extra.stepFailed,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp),
            )
        }
        val text = if (trail.live) liveLabel else workSummary(trail.steps, shell.extra)
        AnimatedContent(
            targetState = text,
            transitionSpec = {
                val change = if (reduced) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(tween(220)) { it / 3 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 3 })
                }
                change using SizeTransform(clip = false)
            },
            label = "workTrailLabel",
            modifier = Modifier.weight(1f, fill = false),
        ) { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = glass.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("HermesWorkTrailLabel"),
            )
        }
        if (canOpen) {
            Icon(
                painter = painterResource(R.drawable.ic_ui_chevron_right),
                contentDescription = null,
                tint = glass.mutedText,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

/** The three dots, standing still, for people who turned animations off. */
@Composable
private fun StillDots() {
    val glass = LocalHermesGlassTokens.current
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            Box(Modifier.size(6.dp).background(glass.mutedText.copy(alpha = 0.4f + index * 0.2f), CircleShape))
        }
    }
}

internal fun WorkStepKind.icon(): ImageVector = when (this) {
    WorkStepKind.Thinking -> Icons.Outlined.Lightbulb
    WorkStepKind.Terminal -> Icons.Outlined.Terminal
    WorkStepKind.WebSearch -> Icons.Outlined.TravelExplore
    WorkStepKind.Browse -> Icons.Outlined.Language
    WorkStepKind.ReadFile -> Icons.Outlined.Description
    WorkStepKind.WriteFile -> Icons.Outlined.EditNote
    WorkStepKind.Memory -> Icons.Outlined.Psychology
    WorkStepKind.Phone -> Icons.Outlined.PhoneAndroid
    WorkStepKind.Skill -> Icons.Outlined.Extension
    WorkStepKind.Delegate -> Icons.Outlined.Groups
    WorkStepKind.Schedule -> Icons.Outlined.Schedule
    WorkStepKind.Plan -> Icons.Outlined.Checklist
    WorkStepKind.Library -> Icons.Outlined.Book
    WorkStepKind.Calendar -> Icons.Outlined.CalendarMonth
    WorkStepKind.Tool -> Icons.Outlined.Build
}

/**
 * The steps of one turn as a sheet: a timeline from the first step to the last, each with its kind, what
 * it was about and how long it took. Tapping a step opens what went in and what came back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkStepsSheet(
    steps: List<ChatWorkStep>,
    live: Boolean,
    elapsed: String,
    onDismiss: () -> Unit,
) {
    val shell = LocalShellStrings.current
    val stages = LocalWorkStageStrings.current
    val glass = LocalHermesGlassTokens.current
    val reduced = rememberReducedMotion()
    val groups = remember(steps, shell, stages) { groupWorkSteps(steps) { workStepLabel(it, shell, stages) } }
    val plan = remember(steps) { workPlanOf(steps) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val open = groups.firstOrNull { it.id == openId }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = glass.mutedText.copy(alpha = 0.4f)) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .testTag("HermesWorkStepsSheet"),
        ) {
            SheetHeader(
                title = open?.label ?: if (live) shell.extra.stepsSheetTitle else shell.extra.stepsSummaryTitle,
                leadingIcon = if (open != null) R.drawable.ic_ui_back else R.drawable.ic_action_close,
                leadingLabel = if (open != null) shell.extra.obBack else shell.extra.widgetClose,
                onLeading = { if (open != null) openId = null else onDismiss() },
            )
            AnimatedContent(
                targetState = open,
                transitionSpec = {
                    val forward = targetState != null
                    if (reduced) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { if (forward) it / 4 else -it / 4 }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(tween(240)) { if (forward) -it / 4 else it / 4 })
                    }
                },
                contentKey = { it?.id },
                label = "workStepsPage",
            ) { page ->
                if (page == null) {
                    StepsTimeline(groups = groups, plan = plan, live = live, elapsed = elapsed, onOpen = { openId = it.id })
                } else {
                    StepDetail(group = page, live = live)
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, leadingIcon: Int, leadingLabel: String, onLeading: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(onClick = onLeading, modifier = Modifier.align(Alignment.CenterStart).testTag("HermesWorkStepsSheetClose")) {
            Icon(painter = painterResource(leadingIcon), contentDescription = leadingLabel, modifier = Modifier.size(20.dp))
        }
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = 56.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StepsTimeline(
    groups: List<WorkStepGroup>,
    plan: WorkPlan?,
    live: Boolean,
    elapsed: String,
    onOpen: (WorkStepGroup) -> Unit,
) {
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    val words = LocalChatStrings.current
    val total = groups.mapNotNull { it.durationMs }.takeIf { it.isNotEmpty() }?.sum()
    val subtitle = listOfNotNull(
        workSummary(groups.flatMap { it.steps }, shell.extra).takeIf { groups.isNotEmpty() },
        if (live) elapsed.takeIf { it.isNotBlank() } else total?.let { formatStepDuration(it, shell.extra.stepDecimalComma) },
    ).joinToString("  ·  ")
    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.testTag("HermesWorkStepsList"),
    ) {
        if (subtitle.isNotBlank()) {
            item(key = "subtitle") {
                Text(
                    text = subtitle,
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.mutedText,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (plan != null) {
            item(key = "plan") {
                Column(
                    modifier = Modifier
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            words.workPlan,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            words.workProgress.format(plan.done, plan.total),
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.mutedText,
                        )
                    }
                    plan.items.forEach { item -> PlanRow(item) }
                }
            }
        }
        // Between two steps the agent is thinking: that shows as the newest row, still in progress.
        val thinkingNow = live && groups.none { it.running }
        itemsIndexed(groups, key = { _, group -> group.id }) { index, group ->
            TimelineRow(
                group = group,
                first = index == 0,
                last = index == groups.lastIndex && !thinkingNow,
                live = live,
                onClick = { onOpen(group) },
            )
        }
        if (thinkingNow) {
            item(key = "thinking-now") {
                TimelineRow(
                    group = WorkStepGroup(
                        WorkStepKind.Thinking,
                        shell.extra.stepThinking,
                        listOf(ChatWorkStep("thinking-now", "", "", running = true)),
                    ),
                    first = groups.isEmpty(),
                    last = true,
                    live = true,
                    onClick = null,
                )
            }
        }
    }
}

/** The icon column is this wide; the timeline's line runs down its middle. */
private val TIMELINE_ICON = 32.dp

@Composable
private fun TimelineRow(group: WorkStepGroup, first: Boolean, last: Boolean, live: Boolean, onClick: (() -> Unit)?) {
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    val reduced = rememberReducedMotion()
    val running = group.running && live
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val detail = when {
        running && group.kind == WorkStepKind.Thinking -> ""
        running -> shell.extra.stepRunning
        group.failed -> shell.extra.stepFailed
        else -> workStepDetailLine(group.steps.last().detail)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp)
            .testTag("HermesWorkStepRow"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // The timeline: a thin line through the icons, broken only above the first and below the last.
        Box(
            modifier = Modifier
                .width(TIMELINE_ICON)
                .fillMaxHeight()
                .heightIn(min = 64.dp)
                .drawBehind {
                    val x = size.width / 2
                    val stroke = 1.dp.toPx()
                    val iconTop = 12.dp.toPx()
                    val iconBottom = iconTop + TIMELINE_ICON.toPx()
                    if (!first) drawLine(lineColor, Offset(x, 0f), Offset(x, iconTop), stroke)
                    if (!last) drawLine(lineColor, Offset(x, iconBottom), Offset(x, size.height), stroke)
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .size(TIMELINE_ICON)
                    .clip(CircleShape)
                    .background(
                        when {
                            group.failed -> MaterialTheme.colorScheme.errorContainer
                            running -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    running && !reduced -> PulseDot()
                    running -> Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                    else -> Icon(
                        imageVector = if (group.failed) Icons.Outlined.ErrorOutline else group.kind.icon(),
                        contentDescription = null,
                        tint = if (group.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f).padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = group.label,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (running) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (group.steps.size > 1) CountBadge(group.steps.size)
            }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (group.failed && !running) MaterialTheme.colorScheme.error else glass.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier.padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            group.durationMs?.takeIf { !running }?.let { ms ->
                Text(
                    text = formatStepDuration(ms, shell.extra.stepDecimalComma),
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.mutedText,
                )
            }
            if (onClick != null) {
                Icon(
                    painter = painterResource(R.drawable.ic_ui_chevron_right),
                    contentDescription = null,
                    tint = glass.mutedText,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun CountBadge(count: Int) {
    Text(
        text = "×$count",
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** What went into each step of a group and what came back, trimmed so a long answer stays readable. */
@Composable
private fun StepDetail(group: WorkStepGroup, live: Boolean) {
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.testTag("HermesWorkStepDetail"),
    ) {
        itemsIndexed(group.steps, key = { _, step -> step.id }) { index, step ->
            val running = step.running && live
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(bottom = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = if (step.failed) Icons.Outlined.ErrorOutline else group.kind.icon(),
                        contentDescription = null,
                        tint = if (step.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (group.steps.size > 1) "${index + 1}. ${workStepDetailLine(step.detail).ifBlank { group.label }}" else group.label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val status = when {
                        running -> shell.extra.stepRunning
                        step.failed -> shell.extra.stepFailed
                        else -> step.durationMs?.let { formatStepDuration(it, shell.extra.stepDecimalComma) }
                    }
                    if (status != null) {
                        Text(
                            text = status,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (step.failed) MaterialTheme.colorScheme.error else glass.mutedText,
                        )
                    }
                }
                val input = readableStepInput(step)
                if (input.isNotBlank() && group.kind != WorkStepKind.Thinking) {
                    StepTextBlock(
                        heading = if (group.kind == WorkStepKind.Terminal) shell.extra.stepDetailCommand else shell.extra.stepDetailInput,
                        text = input,
                        monospace = true,
                    )
                }
                when {
                    group.kind == WorkStepKind.Thinking -> StepTextBlock(heading = null, text = step.detail, monospace = false)
                    running -> Unit
                    step.result.isBlank() -> Text(
                        shell.extra.stepDetailNoResult,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.mutedText,
                    )
                    else -> StepTextBlock(
                        heading = shell.extra.stepDetailResult,
                        text = readableStepResult(step.result),
                        monospace = true,
                        error = step.failed,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepTextBlock(heading: String?, text: String, monospace: Boolean, error: Boolean = false) {
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    var full by rememberSaveable(text.hashCode()) { mutableStateOf(false) }
    val trimmed = remember(text) { trimStepText(text) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (heading != null) {
            Text(
                heading,
                style = MaterialTheme.typography.labelMedium,
                color = glass.mutedText,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (error) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                )
                .padding(12.dp),
        ) {
            SelectionContainer {
                Text(
                    text = if (full) text.trim() else trimmed.text,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (trimmed.hiddenChars > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (full) shell.extra.richShowLess else shell.extra.stepDetailMore(trimmed.hiddenChars),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { full = !full }
                        .padding(vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
