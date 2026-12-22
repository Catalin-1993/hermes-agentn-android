package com.mobilefork.hermesagent.ui.hub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalHubStrings
import com.mobilefork.hermesagent.ui.shell.ShellAddMark
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellQuietButton
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowDividerInset
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSheetBody
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.ModalBottomSheet

/**
 * Edits the bottom bar: reorder, remove, or add a page of the app, a project, or a page or folder of
 * the library. Two to five buttons stay in the bar; a page that belongs to a library template can be
 * added only while that template is on.
 */
@Composable
internal fun DockEditorSheet(
    items: List<DockEntry>,
    templates: Map<LibraryTemplate, TemplateState>,
    projects: List<DockEntry>,
    pages: List<DockEntry>,
    onChange: (List<DockEntry>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        DockEditorContent(items, templates, projects, pages, onChange, onReset, onDismiss)
    }
}

/** What the sheet shows; apart from the sheet so it can be drawn and tested on its own. */
@Composable
internal fun DockEditorContent(
    items: List<DockEntry>,
    templates: Map<LibraryTemplate, TemplateState>,
    projects: List<DockEntry>,
    pages: List<DockEntry>,
    onChange: (List<DockEntry>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val words = LocalHubStrings.current
    val full = items.size >= DockItem.MAX
    val barKeys = items.map { it.key }.toSet()
    val addable = DockItem.entries.map(DockEntry::of).filter { it.key !in barKeys }
    ShellSheetBody("HermesDockEditor") {
        ShellSheetHeader(words.dockEditTitle, note = words.dockEditHint)
        ShellSectionLabel(words.dockInBar)
        ShellGroupCard {
            items.forEachIndexed { index, item ->
                if (index > 0) ShellRowDivider(startInset = ShellRowDividerInset)
                ShellListRow(
                    title = item.title(words),
                    modifier = Modifier.testTag("HermesDockRow-${rowKey(item.key)}"),
                    contentPadding = PaddingValues(start = 16.dp, end = 8.dp),
                    leading = { ShellRowIcon(item.iconRes()) },
                    trailing = {
                        Row {
                            // The first of the list is the first of the bar, so up here is towards its start.
                            SmallAction(R.drawable.ic_ui_arrow_up, words.moveUp, index > 0, "HermesDockLeft-${rowKey(item.key)}") {
                                onChange(items.toMutableList().also { it.add(index - 1, it.removeAt(index)) })
                            }
                            SmallAction(R.drawable.ic_ui_arrow_down, words.moveDown, index < items.lastIndex, "HermesDockRight-${rowKey(item.key)}") {
                                onChange(items.toMutableList().also { it.add(index + 1, it.removeAt(index)) })
                            }
                            SmallAction(R.drawable.ic_ui_minus, words.remove, items.size > DockItem.MIN, "HermesDockRemove-${rowKey(item.key)}", MaterialTheme.colorScheme.error) {
                                onChange(items - item)
                            }
                        }
                    },
                )
            }
        }
        if (addable.isNotEmpty()) {
            ShellSectionLabel(words.dockAvailable)
            if (full) Text(words.dockFull, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
            AddCard(addable, full, templates) { onChange(items + it) }
        }
        projects.filter { it.key !in barKeys }.takeIf { it.isNotEmpty() }?.let { more ->
            ShellSectionLabel(words.dockProjectList)
            AddCard(more, full, templates) { onChange(items + it) }
        }
        pages.filter { it.key !in barKeys }.takeIf { it.isNotEmpty() }?.let { more ->
            ShellSectionLabel(words.dockLibraryPages)
            AddCard(more, full, templates) { onChange(items + it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ShellQuietButton(words.dockReset, Modifier.weight(1f).testTag("HermesDockReset"), onClick = onReset)
            ShellMainButton(words.dockDone, Modifier.weight(1f).testTag("HermesDockDone"), onClick = onDismiss)
        }
    }
}

/** A key as part of a test tag: the page names stay as they were, ids lose their colon. */
private fun rowKey(key: String): String = key.replace(':', '-')

@Composable
private fun AddCard(entries: List<DockEntry>, full: Boolean, templates: Map<LibraryTemplate, TemplateState>, onAdd: (DockEntry) -> Unit) {
    val words = LocalHubStrings.current
    ShellGroupCard {
        entries.take(40).forEachIndexed { index, entry ->
            val available = entry.isAvailable(templates)
            val usable = available && !full
            if (index > 0) ShellRowDivider(startInset = ShellRowDividerInset)
            ShellListRow(
                title = entry.title(words),
                subtitle = if (available) "" else words.dockNeedsActivation,
                modifier = Modifier
                    .semantics { contentDescription = words.add + " " + entry.title(words) }
                    .alpha(if (usable) 1f else 0.5f)
                    .testTag("HermesDockAdd-${rowKey(entry.key)}"),
                onClick = if (usable) ({ onAdd(entry) }) else null,
                leading = { ShellRowIcon(entry.iconRes()) },
                trailing = { ShellAddMark() },
            )
        }
    }
}

@Composable
private fun SmallAction(
    icon: Int,
    description: String,
    enabled: Boolean,
    tag: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(40.dp).testTag(tag)) {
        Icon(painterResource(icon), contentDescription = description, tint = tint.copy(alpha = if (enabled) 1f else 0.28f), modifier = Modifier.size(20.dp))
    }
}
