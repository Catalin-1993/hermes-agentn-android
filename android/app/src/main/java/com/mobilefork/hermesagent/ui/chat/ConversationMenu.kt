package com.mobilefork.hermesagent.ui.chat

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalConversationStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.theme.AlertDialog
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.chosenInk

/** What can be done with a conversation from a list of them. A null action is not offered there. */
class ConversationActions(
    val onRename: (id: String, title: String) -> Unit,
    val onRegenerateTitle: (id: String) -> Unit,
    val onDelete: (id: String) -> Unit,
    val onPin: ((id: String, pinned: Boolean) -> Unit)? = null,
    val onDuplicate: ((id: String, title: String) -> Unit)? = null,
    val onShare: ((id: String) -> Unit)? = null,
)

/** One row of a menu: an icon, then its words, and a tick when it is one of several and the one in use. */
@Composable
internal fun MenuRow(
    text: String,
    @DrawableRes iconRes: Int,
    testTag: String,
    destructive: Boolean = false,
    chosen: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 1) },
        leadingIcon = { Icon(painterResource(iconRes), contentDescription = null, modifier = Modifier.size(20.dp)) },
        trailingIcon = if (chosen) ({ Icon(painterResource(R.drawable.ic_ui_check), contentDescription = null, tint = chosenInk(), modifier = Modifier.size(18.dp)) }) else null,
        enabled = enabled,
        colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color),
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
    )
}

/** Parts of a menu that do different things stand apart. */
@Composable
internal fun MenuDivider() = HorizontalDivider(Modifier.padding(vertical = 4.dp), thickness = 0.6.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f))

/** The menu of one conversation, with the two questions it may ask: a new name, and whether to delete. */
@Composable
internal fun ConversationMenu(
    id: String,
    title: String,
    pinned: Boolean,
    isGroup: Boolean,
    expanded: Boolean,
    onDismiss: () -> Unit,
    actions: ConversationActions,
) {
    val words = LocalConversationStrings.current
    val shell = LocalShellStrings.current
    var renaming by rememberSaveable(id) { mutableStateOf(false) }
    var deleting by rememberSaveable(id) { mutableStateOf(false) }
    var draft by rememberSaveable(id) { mutableStateOf(title) }
    fun choose(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        actions.onPin?.let { pin ->
            MenuRow(if (pinned) words.unpin else words.pin, R.drawable.ic_menu_pin, "ConversationPin", onClick = choose { pin(id, !pinned) })
        }
        MenuRow(shell.rename, R.drawable.ic_ui_edit, "ConversationRename", onClick = choose { draft = title; renaming = true })
        MenuRow(words.newTitle, R.drawable.ic_menu_sparkle, "ConversationNewTitle", onClick = choose { actions.onRegenerateTitle(id) })
        if (!isGroup) {
            actions.onDuplicate?.let { duplicate ->
                MenuRow(words.duplicate, R.drawable.ic_agent_copy, "ConversationDuplicate", onClick = choose { duplicate(id, words.duplicateTitle(title)) })
            }
        }
        actions.onShare?.let { share ->
            MenuRow(words.share, R.drawable.ic_agent_share, "ConversationShare", onClick = choose { share(id) })
        }
        MenuDivider()
        MenuRow(shell.delete, R.drawable.ic_action_trash, "ConversationDelete", destructive = true, onClick = choose { deleting = true })
    }
    if (renaming) AlertDialog(
        onDismissRequest = { renaming = false },
        title = { Text(shell.rename) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(192) },
                    singleLine = true,
                    label = { Text(shell.titleField) },
                    modifier = Modifier.fillMaxWidth().testTag("HermesHistoryTitleInput"),
                )
                Text(shell.localOnlyNote)
            }
        },
        confirmButton = {
            TextButton(enabled = draft.isNotBlank(), onClick = { actions.onRename(id, draft); renaming = false }) { Text(shell.save) }
        },
        dismissButton = { TextButton(onClick = { renaming = false }) { Text(shell.cancel) } },
    )
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(shell.delete) },
        text = { Text(shell.deleteConfirm) },
        confirmButton = {
            TextButton(onClick = { deleting = false; actions.onDelete(id) }, modifier = Modifier.testTag("ConversationDeleteConfirm")) {
                Text(shell.delete, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(shell.cancel) } },
    )
}
