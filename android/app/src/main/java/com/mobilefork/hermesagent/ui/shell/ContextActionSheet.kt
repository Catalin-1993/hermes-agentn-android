package com.mobilefork.hermesagent.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.theme.ModalBottomSheet

/** What can be done on the open page, one row each; what takes something away stands apart, last. */
@Composable
fun ContextActionSheet(
    section: AppSection,
    actions: List<ShellActionItem>,
    onDismiss: () -> Unit,
) {
    val shell = LocalShellStrings.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, top = 2.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { ShellSheetHeader(section.shellTitle(shell)) }
            actions.partition { !it.destructive }.toList().filter { it.isNotEmpty() }.forEach { group ->
                item {
                    ShellGroup {
                        group.forEach { action ->
                            ShellActionRow(action.label, action.iconRes, subtitle = action.description, destructive = action.destructive) {
                                action.onClick()
                                onDismiss()
                            }
                        }
                    }
                }
            }
        }
    }
}
