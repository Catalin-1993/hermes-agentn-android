package com.mobilefork.hermesagent.ui.automations

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon

/** The ways to make an automation besides describing it in the page's message box. */
internal class NewAutomationActions(val onRoutine: () -> Unit, val onWorkflow: () -> Unit, val onShow: () -> Unit)

/** What "New automation" opens over a list that already has some. */
@Composable
internal fun NewAutomationSheet(actions: NewAutomationActions, onDismiss: () -> Unit) {
    val words = LocalAutomationWords.current
    fun leaving(act: () -> Unit): () -> Unit = { onDismiss(); act() }
    ShellEntrySheet(title = words.newAutomation, onDismiss = onDismiss, testTag = "HermesAutomationsNewSheet", note = words.newHint) {
        NewAutomationChoices(
            NewAutomationActions(leaving(actions.onRoutine), leaving(actions.onWorkflow), leaving(actions.onShow)),
            tag = "HermesAutomationsNew",
        )
    }
}

@Composable
internal fun NewAutomationChoices(actions: NewAutomationActions, tag: String, modifier: Modifier = Modifier) {
    val words = LocalAutomationWords.current
    ShellGroup(modifier = modifier.fillMaxWidth()) {
        NewRow(words.routine, words.routineHint, rememberVectorPainter(Icons.Outlined.Schedule), "${tag}Routine", actions.onRoutine)
        NewRow(words.workflow, words.fullWorkflowHint, rememberVectorPainter(Icons.Outlined.AccountTree), "${tag}Workflow", actions.onWorkflow)
        NewRow(words.showIt, words.showItHint, painterResource(R.drawable.ic_set_globe), "${tag}Show", actions.onShow)
    }
}

@Composable
private fun NewRow(title: String, hint: String, icon: Painter, testTag: String, onClick: () -> Unit) = ShellListRow(
    title = title,
    subtitle = hint,
    modifier = Modifier.testTag(testTag),
    onClick = onClick,
    leading = { ShellRowIcon(icon) },
    trailing = { ShellChevron() },
)
