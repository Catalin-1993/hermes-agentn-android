package com.mobilefork.hermesagent.ui.library

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.library.InlineText
import com.mobilefork.hermesagent.library.Mark
import com.mobilefork.hermesagent.library.indent
import com.mobilefork.hermesagent.library.isList
import com.mobilefork.hermesagent.library.pageBlock
import com.mobilefork.hermesagent.library.settled
import com.mobilefork.hermesagent.ui.chat.rich.RichLanguage
import com.mobilefork.hermesagent.ui.shell.ShellActionRow
import com.mobilefork.hermesagent.ui.shell.ShellEntryArea
import com.mobilefork.hermesagent.ui.shell.ShellEntryField
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellRowRadius
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.shellAboveBarAndKeyboardInsideSystemBars
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.chosenInk
import com.mobilefork.hermesagent.ui.theme.hermesFadingSides
import com.mobilefork.hermesagent.ui.theme.sheetCanvas

internal val PageToolbarHeight = 48.dp

/** What is open over the page; each knows the line it is about. */
internal sealed interface PageSheet {
    class Add(val after: String?) : PageSheet
    class Turn(val id: String) : PageSheet
    class Line(val id: String) : PageSheet
    class Link(val after: String?) : PageSheet
    class PageLink(val after: String?) : PageSheet
}

/** The few tools of writing, on the edge of the keyboard. */
@Composable
internal fun PageToolbar(editor: PageEditor, onAdd: () -> Unit, onTurn: () -> Unit, onLine: () -> Unit, onHide: () -> Unit) {
    val scroll = rememberScrollState()
    val list = editor.block(editor.writing)?.takeIf { it.isList }
    Column(Modifier.shellAboveBarAndKeyboardInsideSystemBars().fillMaxWidth().background(sheetCanvas()).testTag("HermesPageToolbar")) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)))
        Row(Modifier.fillMaxWidth().height(PageToolbarHeight), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).hermesFadingSides(scroll).horizontalScroll(scroll).padding(start = 6.dp)) {
                Tool(R.drawable.ic_ui_plus, LibraryWords.addBlock, "HermesPageAdd", onClick = onAdd)
                Tool(R.drawable.ic_page_text, LibraryWords.turnInto, "HermesPageTurn", onClick = onTurn)
                Tool(R.drawable.ic_page_todo, LibraryWords.todo, "HermesPageTodo", chosen = list?.type == NotionBlockType.TODO) {
                    editor.writing?.let { id -> editor.turnInto(id, if (list?.type == NotionBlockType.TODO) NotionBlockType.PARAGRAPH else NotionBlockType.TODO) }
                }
                if (list != null) {
                    Tool(R.drawable.ic_page_outdent, LibraryWords.outdent, "HermesPageOutdent", enabled = list.indent > 0) { editor.indent(list.id, -1) }
                    Tool(R.drawable.ic_page_indent, LibraryWords.indent, "HermesPageIndent") { editor.indent(list.id, 1) }
                }
                Tool(R.drawable.ic_page_bold, LibraryWords.bold, "HermesPageBold") { editor.mark(Mark.Bold) }
                Tool(R.drawable.ic_page_italic, LibraryWords.italic, "HermesPageItalic") { editor.mark(Mark.Italic) }
                Tool(R.drawable.ic_page_undo, LibraryWords.undo, "HermesPageUndo", enabled = editor.canUndo) { editor.undo() }
                Tool(R.drawable.ic_page_redo, LibraryWords.redo, "HermesPageRedo", enabled = editor.canRedo) { editor.redo() }
                Tool(R.drawable.ic_ui_more_horiz, LibraryWords.thisLine, "HermesPageLineMenu", onClick = onLine)
            }
            Tool(R.drawable.ic_ui_chevron_right, LibraryWords.hideKeyboard, "HermesPageHide", turned = 90f, onClick = onHide)
        }
    }
}

@Composable
private fun Tool(@DrawableRes icon: Int, label: String, tag: String, enabled: Boolean = true, chosen: Boolean = false, turned: Float = 0f, onClick: () -> Unit) {
    val ink = if (chosen) chosenInk() else MaterialTheme.colorScheme.onSurface
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(44.dp).testTag(tag)) {
        Icon(painterResource(icon), contentDescription = label, tint = if (enabled) ink else ink.copy(alpha = 0.3f), modifier = Modifier.size(21.dp).rotate(turned))
    }
}

@Composable
internal fun PageSheets(
    sheet: PageSheet?,
    editor: PageEditor,
    items: List<LibraryItem>,
    page: LibraryItem,
    onSheet: (PageSheet?) -> Unit,
    onPicture: (String?) -> Unit,
    onPhoto: (String?) -> Unit,
    onFile: (String?) -> Unit,
    onNewPage: (String?) -> Unit,
    onLink: (String?, String) -> Unit,
    onAddEvent: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val close = { onSheet(null) }
    fun back(id: String?) {
        close()
        // Writing goes on where it was.
        if (id != null && editor.wanted == null) editor.go(id, editor.selection.end)
    }
    when (sheet) {
        null -> Unit

        is PageSheet.Add -> ShellSheet({ back(sheet.after) }, "HermesPageAddSheet") {
            ShellSheetHeader(LibraryWords.addBlock)
            KindGrid(TEXT_KINDS.map { kind -> Choice(kind.label, kind.icon) { close(); editor.add(NotionBlock(type = kind.type), sheet.after) } })
            KindGrid(
                listOf(
                    Choice(LibraryWords.picture, R.drawable.ic_action_image) { close(); onPicture(sheet.after) },
                    Choice(LibraryWords.photo, R.drawable.ic_action_camera) { close(); onPhoto(sheet.after) },
                    Choice(LibraryWords.table, R.drawable.ic_page_table) { close(); editor.add(NotionBlock(type = NotionBlockType.TABLE, tableRows = List(3) { listOf("", "") }), sheet.after) },
                    Choice(LibraryWords.file, R.drawable.ic_page_clip) { close(); onFile(sheet.after) },
                    Choice(LibraryWords.link, R.drawable.ic_page_link) { onSheet(PageSheet.Link(sheet.after)) },
                    Choice(LibraryWords.line, R.drawable.ic_page_divider) { close(); editor.add(NotionBlock(type = NotionBlockType.DIVIDER), sheet.after) },
                    Choice(LibraryWords.pageInside, R.drawable.ic_tab_note) { close(); onNewPage(sheet.after) },
                    Choice(LibraryWords.existingPage, R.drawable.ic_tab_library) { onSheet(PageSheet.PageLink(sheet.after)) },
                ),
            )
        }

        is PageSheet.Turn -> {
            val now = editor.block(sheet.id)?.type?.settled
            ShellSheet({ back(sheet.id) }, "HermesPageTurnSheet") {
                ShellSheetHeader(LibraryWords.turnInto)
                KindGrid(TEXT_KINDS.map { kind -> Choice(kind.label, kind.icon, chosen = kind.type == now) { close(); editor.turnInto(sheet.id, kind.type); if (editor.wanted == null) editor.go(sheet.id) } })
            }
        }

        is PageSheet.Line -> {
            val block = editor.block(sheet.id)
            val drawn = block != null && block.type == NotionBlockType.CODE && RichLanguage.fromFence(block.codeLanguage.orEmpty()) != null
            if (block == null) close() else ShellSheet({ back(sheet.id.takeIf { block.hasWords && !drawn }) }, "HermesPageLineSheet") {
                val words = remember(block) { InlineText.read(block.content).text.trim() }
                ShellSheetHeader(LibraryWords.thisLine, note = if (drawn) "" else words.take(80))
                val at = editor.indexOf(sheet.id)
                ShellGroup {
                    if (drawn) ShellActionRow(LibraryWords.editSource, R.drawable.ic_ui_edit, Modifier.testTag("HermesPageLineSource")) { back(sheet.id) }
                    else if (block.hasWords) ShellActionRow(LibraryWords.turnInto, R.drawable.ic_page_text, Modifier.testTag("HermesPageLineTurn")) { onSheet(PageSheet.Turn(sheet.id)) }
                    if (at > 0) ShellActionRow(LibraryWords.up, R.drawable.ic_ui_arrow_up, Modifier.testTag("HermesPageLineUp")) { editor.move(sheet.id, -1) }
                    if (at < editor.blocks.lastIndex) ShellActionRow(LibraryWords.down, R.drawable.ic_ui_arrow_down, Modifier.testTag("HermesPageLineDown")) { editor.move(sheet.id, 1) }
                    ShellActionRow(LibraryWords.duplicate, R.drawable.ic_agent_copy, Modifier.testTag("HermesPageLineCopy")) { close(); editor.duplicate(sheet.id) }
                    if (block.hasWords && !drawn && words.isNotBlank()) ShellActionRow(LibraryWords.toCalendar, R.drawable.ic_tab_calendar, Modifier.testTag("HermesPageLineEvent")) { close(); onAddEvent(words) }
                    if (block.type == NotionBlockType.TABLE) {
                        val rows = block.tableRows
                        if (rows.size > 1) ShellActionRow(LibraryWords.removeRow, R.drawable.ic_ui_minus) { editor.change(sheet.id) { it.copy(tableRows = it.tableRows.dropLast(1)) } }
                        if ((rows.maxOfOrNull { it.size } ?: 0) > 1) ShellActionRow(LibraryWords.removeColumn, R.drawable.ic_ui_minus) {
                            editor.change(sheet.id) { table -> table.copy(tableRows = (table.tableRows.maxOf { it.size } - 1).let { width -> table.tableRows.map { it.take(width) } }) }
                        }
                    }
                    ShellActionRow(LibraryWords.deleteLine, R.drawable.ic_action_trash, Modifier.testTag("HermesPageLineDelete"), destructive = true) { close(); onRemove(sheet.id) }
                }
            }
        }

        is PageSheet.Link -> {
            var address by remember { mutableStateOf("") }
            val done = { if (address.isNotBlank()) { close(); onLink(sheet.after, address.trim()) } }
            ShellEntrySheet(LibraryWords.link, { back(sheet.after) }, "HermesPageLinkSheet", footer = {
                ShellMainButton(LibraryWords.add, Modifier.testTag("HermesPageLinkAdd"), enabled = address.isNotBlank(), onClick = done)
            }) {
                ShellEntryArea { ShellEntryField(address, { address = it }, LibraryWords.linkHint, "HermesPageLinkAddress", primary = true, autoFocus = true, onDone = done) }
            }
        }

        is PageSheet.PageLink -> PickPageSheet(LibraryWords.existingPage, items.filter { it.id != page.id }, onDismiss = { back(sheet.after) }) { picked ->
            close()
            editor.add(pageBlock(picked), sheet.after)
        }
    }
}

private class Choice(val label: String, @DrawableRes val icon: Int, val chosen: Boolean = false, val onClick: () -> Unit)

/** Choices with short names, two in a row. */
@Composable
private fun KindGrid(choices: List<Choice>) = ShellGroup {
    choices.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth()) {
            pair.forEach { choice ->
                val ink = if (choice.chosen) chosenInk() else MaterialTheme.colorScheme.onSurface
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(ShellRowRadius)).clickable(onClick = choice.onClick).padding(horizontal = 16.dp).testTag("HermesPageKind_${choice.label}"),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(choice.icon), contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
                    Text(choice.label, style = MaterialTheme.typography.bodyLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
    }
}
