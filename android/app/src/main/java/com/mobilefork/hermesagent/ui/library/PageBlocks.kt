package com.mobilefork.hermesagent.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.library.InlineText
import com.mobilefork.hermesagent.library.Mark
import com.mobilefork.hermesagent.library.PageMarkdown
import com.mobilefork.hermesagent.library.indent
import com.mobilefork.hermesagent.library.isPicture
import com.mobilefork.hermesagent.library.numberAt
import com.mobilefork.hermesagent.library.settled
import com.mobilefork.hermesagent.ui.chat.rich.ChartParse
import com.mobilefork.hermesagent.ui.chat.rich.ChartSpec
import com.mobilefork.hermesagent.ui.chat.rich.RichChart
import com.mobilefork.hermesagent.ui.chat.rich.RichLanguage
import com.mobilefork.hermesagent.ui.chat.rich.RichUi
import com.mobilefork.hermesagent.ui.chat.rich.UiDocument
import com.mobilefork.hermesagent.ui.chat.rich.UiParse
import com.mobilefork.hermesagent.ui.chat.rich.parseChartSpec
import com.mobilefork.hermesagent.ui.chat.rich.parseUiSpec
import com.mobilefork.hermesagent.ui.shell.ShellRowRadius
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.chosenInk

/** What the blocks of a page can ask for besides being written in. */
internal class BlockActions(
    val page: (String) -> LibraryItem? = { null },
    val onPage: (String) -> Unit = {},
    val onLink: (String) -> Unit = {},
    val onPicture: (NotionBlock) -> Unit = {},
    /** The menu of one block; null where the page is only read. */
    val onMenu: ((String) -> Unit)? = null,
)

/** How the words of each kind of block are written. */
@Composable
internal fun blockStyle(block: NotionBlock): TextStyle {
    val type = MaterialTheme.typography
    val ink = MaterialTheme.colorScheme.onSurface
    return when (block.type.settled) {
        NotionBlockType.HEADING_1 -> type.headlineSmall.copy(color = ink)
        NotionBlockType.HEADING_2 -> type.titleLarge.copy(color = ink)
        NotionBlockType.HEADING_3 -> type.titleMedium.copy(color = ink, fontWeight = FontWeight.SemiBold)
        NotionBlockType.QUOTE -> type.bodyLarge.copy(color = ink, fontStyle = FontStyle.Italic)
        NotionBlockType.CODE -> type.bodyMedium.copy(color = ink, fontFamily = FontFamily.Monospace)
        NotionBlockType.TOGGLE -> type.bodyLarge.copy(color = ink, fontWeight = FontWeight.Medium)
        NotionBlockType.TODO -> if (block.isChecked) type.bodyLarge.copy(color = LocalHermesGlassTokens.current.mutedText, textDecoration = TextDecoration.LineThrough) else type.bodyLarge.copy(color = ink)
        else -> type.bodyLarge.copy(color = ink)
    }
}

/** The air above a block: a heading opens a part of the page, lines of a list hold together. */
internal fun spaceAbove(blocks: List<NotionBlock>, index: Int): Dp {
    if (index == 0) return 0.dp
    val type = blocks[index].type.settled
    val before = blocks[index - 1].type.settled
    return when (type) {
        NotionBlockType.HEADING_1 -> 22.dp
        NotionBlockType.HEADING_2 -> 18.dp
        NotionBlockType.HEADING_3 -> 12.dp
        NotionBlockType.CODE, NotionBlockType.CALLOUT, NotionBlockType.TABLE, NotionBlockType.LINK_BOOKMARK -> 8.dp
        else -> if (before == NotionBlockType.CODE || before == NotionBlockType.CALLOUT || before == NotionBlockType.TABLE || before == NotionBlockType.LINK_BOOKMARK) 8.dp else 0.dp
    }
}

/**
 * The sign, bar or ground a kind of block has, around its [words]. The first line of the words and the sign in
 * front of it stand on one height.
 */
@Composable
internal fun BlockFrame(blocks: List<NotionBlock>, index: Int, onCheck: (() -> Unit)?, onOpen: (() -> Unit)?, modifier: Modifier = Modifier, words: @Composable (Modifier) -> Unit) {
    val block = blocks[index]
    val ink = MaterialTheme.colorScheme.onSurface

    @Composable
    fun row(sign: @Composable () -> Unit) = Row(modifier.fillMaxWidth().padding(start = 22.dp * block.indent)) {
        Box(Modifier.width(30.dp).height(32.dp), contentAlignment = Alignment.CenterStart) { sign() }
        words(Modifier.weight(1f).padding(vertical = 4.dp))
    }
    when (block.type.settled) {
        NotionBlockType.BULLET_LIST_ITEM -> row {
            Box(Modifier.padding(start = 6.dp).size(6.dp).then(if (block.indent % 2 == 0) Modifier.background(ink, CircleShape) else Modifier.border(1.2.dp, ink, CircleShape)))
        }
        NotionBlockType.NUMBERED_LIST_ITEM -> row { Text("${blocks.numberAt(index)}.", style = MaterialTheme.typography.bodyLarge, color = ink, maxLines = 1, softWrap = false) }
        NotionBlockType.TODO -> row { TickBox(block.isChecked, onCheck) }
        NotionBlockType.TOGGLE -> row {
            Icon(
                painterResource(R.drawable.ic_ui_chevron_right), contentDescription = if (block.isExpanded) LibraryWords.shut else LibraryWords.open, tint = ink,
                modifier = Modifier.then(if (onOpen == null) Modifier else Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onOpen)).padding(2.dp).size(18.dp).rotate(if (block.isExpanded) 90f else 0f).testTag("HermesPageToggle"),
            )
        }
        NotionBlockType.QUOTE -> Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.padding(vertical = 4.dp).width(3.dp).fillMaxHeight().background(ink.copy(alpha = 0.7f), RoundedCornerShape(2.dp)))
            words(Modifier.weight(1f).padding(start = 14.dp, top = 4.dp, bottom = 4.dp))
        }
        NotionBlockType.CALLOUT -> Row(modifier.fillMaxWidth().background(ink.copy(alpha = 0.05f), RoundedCornerShape(ShellRowRadius)).padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(block.calloutEmoji.ifBlank { PageMarkdown.CALLOUT_SIGN }, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.bodyLarge)
            words(Modifier.weight(1f))
        }
        NotionBlockType.CODE -> Box(modifier.fillMaxWidth().background(ink.copy(alpha = 0.05f), RoundedCornerShape(ShellRowRadius)).padding(horizontal = 14.dp, vertical = 12.dp)) { words(Modifier.fillMaxWidth()) }
        else -> Box(modifier.fillMaxWidth()) { words(Modifier.fillMaxWidth().padding(vertical = 4.dp)) }
    }
}

@Composable
private fun TickBox(done: Boolean, onCheck: (() -> Unit)?) {
    val shape = RoundedCornerShape(6.dp)
    val ink = chosenInk()
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .then(if (onCheck == null) Modifier else Modifier.clickable(role = Role.Checkbox, onClick = onCheck))
            .semantics { stateDescription = if (done) "Done" else "Not done" }
            .testTag("HermesPageTick"),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.size(20.dp).then(if (done) Modifier.background(ink, shape) else Modifier.border(1.6.dp, LocalHermesGlassTokens.current.mutedText, shape)), contentAlignment = Alignment.Center) {
            if (done) Icon(painterResource(R.drawable.ic_ui_check), contentDescription = null, tint = if (LocalHermesGlassTokens.current.lightCanvas) Color.White else Color.Black, modifier = Modifier.size(15.dp))
        }
    }
}

/** Any block of a page that is being written. */
@Composable
internal fun EditableBlock(editor: PageEditor, index: Int, actions: BlockActions, modifier: Modifier = Modifier) {
    val block = editor.blocks[index]
    if (!block.hasWords) {
        FixedBlock(block, actions, modifier, onChange = { how -> editor.change(block.id, typing = true, how) }, onCaption = { text -> editor.change(block.id, typing = true) { it.copy(content = text) } })
        return
    }
    val writing = editor.writing == block.id
    if (!writing && editor.wanted?.id != block.id) drawingOf(block)?.let { drawing ->
        DrawnBlock(drawing, modifier, actions.onMenu?.let { open -> { open(block.id) } })
        return
    }
    val alone = editor.blocks.size == 1
    Column(modifier.fillMaxWidth()) {
        BlockFrame(
            editor.blocks, index,
            onCheck = { editor.change(block.id) { it.copy(isChecked = !it.isChecked) } },
            onOpen = { editor.change(block.id) { it.copy(isExpanded = !it.isExpanded) } },
        ) { room ->
            val hint = when {
                block.type.settled == NotionBlockType.PARAGRAPH -> if (writing || alone) LibraryWords.lineHint else ""
                else -> TEXT_KINDS.firstOrNull { it.type == block.type.settled }?.label.orEmpty()
            }
            PageLine(editor, block, blockStyle(block), hint, actions.onLink, room)
        }
        if (block.type == NotionBlockType.TOGGLE) {
            AnimatedVisibility(block.isExpanded) { ToggleBody(block, actions) { inside -> editor.change(block.id, typing = true) { it.copy(subPageBlocks = inside) } } }
        }
    }
}

/** What a toggle hides: read as a page, and written as its text once it is touched. */
@Composable
private fun ToggleBody(block: NotionBlock, actions: BlockActions, onChange: (List<NotionBlock>) -> Unit) {
    val saved = remember(block.subPageBlocks) { PageMarkdown.write(block.subPageBlocks) }
    var text by rememberSaveable(block.id) { mutableStateOf(saved) }
    var writing by remember { mutableStateOf(false) }
    // It was changed from elsewhere, by a step back for one.
    if (PageMarkdown.write(PageMarkdown.read(text)) != saved) text = saved
    Box(Modifier.fillMaxWidth().padding(start = 30.dp, bottom = 6.dp)) {
        BasicTextField(
            value = text,
            onValueChange = { text = it; onChange(PageMarkdown.read(it)) },
            modifier = Modifier.fillMaxWidth().onFocusChanged { writing = it.isFocused }.testTag("HermesPageToggleBody"),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(chosenInk()),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { inner ->
                val reading = !writing && text.isNotBlank()
                if (text.isEmpty()) Text(LibraryWords.toggleBody, style = MaterialTheme.typography.bodyLarge, color = LocalHermesGlassTokens.current.mutedText.copy(alpha = 0.7f))
                Box(if (reading) Modifier.size(0.dp).clipToBounds() else Modifier) { inner() }
                if (reading) ReadingBlocks(block.subPageBlocks, actions)
            },
        )
    }
}

/** A page, or a part of one, only to be read. */
@Composable
internal fun ReadingBlocks(blocks: List<NotionBlock>, actions: BlockActions, modifier: Modifier = Modifier) {
    val ink = lineInk()
    Column(modifier.fillMaxWidth()) {
        blocks.forEachIndexed { index, block ->
            val room = Modifier.padding(top = spaceAbove(blocks, index))
            val drawing = drawingOf(block)
            if (drawing != null) DrawnBlock(drawing, room, onMenu = null)
            else if (!block.hasWords) FixedBlock(block, BlockActions(actions.page, actions.onPage, actions.onLink, actions.onPicture), room)
            else {
                BlockFrame(blocks, index, onCheck = null, onOpen = null, modifier = room) { words ->
                    if (block.type == NotionBlockType.CODE) Text(block.content, words, style = blockStyle(block)) else ReadingLine(block.content, blockStyle(block), ink, actions.onLink, words)
                }
                if (block.type == NotionBlockType.TOGGLE) ReadingBlocks(block.subPageBlocks, actions, Modifier.padding(start = 30.dp))
            }
        }
    }
}

@Composable
internal fun ReadingLine(raw: String, style: TextStyle, ink: LineInk, onLink: (String) -> Unit, modifier: Modifier = Modifier) {
    val line = remember(raw) { InlineText.read(raw) }
    val shown = remember(line, ink) {
        androidx.compose.ui.text.buildAnnotatedString {
            append(line.shown(ink))
            line.spans.filter { it.mark == Mark.Link }.forEach { span ->
                addLink(androidx.compose.ui.text.LinkAnnotation.Clickable("link") { onLink(span.address) }, span.from, span.to)
            }
        }
    }
    Text(shown, modifier, style = style)
}

/** A chart or a set of cards the agent wrote as code: what the chat draws, a page draws as well. */
private sealed interface Drawing {
    class Chart(val spec: ChartSpec) : Drawing
    class Cards(val document: UiDocument) : Drawing
}

@Composable
private fun drawingOf(block: NotionBlock): Drawing? {
    if (block.type != NotionBlockType.CODE) return null
    return remember(block.content, block.codeLanguage) {
        when (RichLanguage.fromFence(block.codeLanguage.orEmpty())) {
            RichLanguage.Chart -> (parseChartSpec(block.content) as? ChartParse.Ok)?.let { Drawing.Chart(it.spec) }
            RichLanguage.Ui -> (parseUiSpec(block.content) as? UiParse.Ok)?.let { Drawing.Cards(it.document) }
            else -> null
        }
    }
}

@Composable
private fun DrawnBlock(drawing: Drawing, modifier: Modifier, onMenu: (() -> Unit)?) = Column(modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("HermesPageDrawing")) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        when (drawing) {
            is Drawing.Chart -> RichChart(drawing.spec)
            is Drawing.Cards -> RichUi(drawing.document, onSendPrompt = {})
        }
    }
    if (onMenu != null) Box(Modifier.align(Alignment.End)) { BlockMenuButton(onMenu) }
}

/** A block with nothing to write a line in: a picture, a table, a link, another page, a line across. */
@Composable
private fun FixedBlock(block: NotionBlock, actions: BlockActions, modifier: Modifier = Modifier, onChange: (((NotionBlock) -> NotionBlock) -> Unit)? = null, onCaption: ((String) -> Unit)? = null) {
    val menu = actions.onMenu?.let { open -> { open(block.id) } }
    when {
        block.type == NotionBlockType.DIVIDER -> {
            val touch = remember { MutableInteractionSource() }
            Box(modifier.fillMaxWidth().height(28.dp).then(if (menu == null) Modifier else Modifier.clickable(touch, null, onClickLabel = LibraryWords.thisLine, onClick = menu)).testTag("HermesPageDivider"), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)))
            }
        }
        block.type == NotionBlockType.TABLE -> PageTable(block, modifier, onChange, menu)
        block.isPicture -> PagePicture(block, actions, modifier, menu, onCaption)
        block.type == NotionBlockType.PAGE -> {
            val page = block.subPageId?.let(actions.page)
            ThingRow(
                title = page?.title?.ifBlank { LibraryWords.untitled } ?: block.content.ifBlank { LibraryWords.untitled },
                note = if (page == null) LibraryWords.pageGone else "",
                icon = { PageIcon(page?.iconEmoji.orEmpty(), size = 22.dp) },
                modifier = modifier.testTag("HermesPageSubpage"), onMenu = menu,
            ) { page?.let { actions.onPage(it.id) } }
        }
        else -> {
            val address = block.mediaUrl.orEmpty().ifBlank { block.content }
            ThingRow(
                title = block.content.ifBlank { address.substringAfter("://").removePrefix("www.").trimEnd('/') },
                note = if (block.content.isBlank()) "" else address.substringAfter("://").removePrefix("www.").substringBefore('/'),
                icon = { Icon(painterResource(R.drawable.ic_page_link), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) },
                modifier = modifier.testTag("HermesPageLink"), onMenu = menu,
            ) { actions.onLink(address) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThingRow(title: String, note: String, icon: @Composable () -> Unit, modifier: Modifier, onMenu: (() -> Unit)?, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).combinedClickable(onLongClick = onMenu, onLongClickLabel = LibraryWords.more, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) { icon() }
        Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge.copy(textDecoration = TextDecoration.Underline), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (note.isNotBlank()) Text(note, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        else androidx.compose.foundation.layout.Spacer(Modifier.weight(0.01f))
        if (onMenu != null) BlockMenuButton(onMenu)
    }
}

@Composable
private fun BlockMenuButton(onClick: () -> Unit, tint: Color = LocalHermesGlassTokens.current.mutedText) =
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp).testTag("HermesPageBlockMenu")) { Icon(painterResource(R.drawable.ic_ui_more_horiz), contentDescription = LibraryWords.thisLine, tint = tint, modifier = Modifier.size(20.dp)) }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PagePicture(block: NotionBlock, actions: BlockActions, modifier: Modifier, onMenu: (() -> Unit)?, onCaption: ((String) -> Unit)?) {
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        AsyncImage(
            pictureFrom(block.mediaUrl.orEmpty()), contentDescription = block.content.ifBlank { null }, contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 460.dp).clip(RoundedCornerShape(ShellRowRadius)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                .combinedClickable(onLongClick = onMenu, onLongClickLabel = LibraryWords.more) { actions.onPicture(block) }.testTag("HermesPagePicture"),
        )
        if (onCaption != null || block.content.isNotBlank()) {
            val style = MaterialTheme.typography.bodySmall.copy(color = LocalHermesGlassTokens.current.mutedText)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onCaption == null) Text(block.content, Modifier.weight(1f).padding(top = 6.dp), style = style)
                else BasicTextField(block.content, onCaption, Modifier.weight(1f), textStyle = style, cursorBrush = SolidColor(chosenInk()), decorationBox = { inner ->
                    if (block.content.isEmpty()) Text(LibraryWords.caption, style = style.copy(color = style.color.copy(alpha = 0.6f)))
                    inner()
                })
                if (onMenu != null) BlockMenuButton(onMenu)
            }
        }
    }
}

/** A table whose cells are written in where they stand. Its first row is its head. */
@Composable
private fun PageTable(block: NotionBlock, modifier: Modifier, onChange: (((NotionBlock) -> NotionBlock) -> Unit)?, onMenu: (() -> Unit)?) {
    val rows = block.tableRows
    val columns = rows.maxOfOrNull { it.size } ?: 0
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    fun cell(rowAt: Int, columnAt: Int, text: String) = onChange?.invoke { table ->
        table.copy(tableRows = table.tableRows.mapIndexed { r, row -> if (r != rowAt) row else List(maxOf(row.size, columnAt + 1)) { c -> if (c == columnAt) text else row.getOrElse(c) { "" } } })
    }
    var writing by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp).onFocusChanged { writing = it.hasFocus }.testTag("HermesPageTable")) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = (maxWidth / columns.coerceAtLeast(1)).coerceAtLeast(112.dp)
            Column(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, line, RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp))) {
                rows.forEachIndexed { r, row ->
                    Row(Modifier.height(IntrinsicSize.Min).then(if (r == 0) Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)) else Modifier)) {
                        for (c in 0 until columns) {
                            val style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal)
                            Box(
                                Modifier.width(width).fillMaxHeight().heightIn(min = 40.dp).edges(line, right = c < columns - 1, bottom = r < rows.lastIndex).padding(horizontal = 10.dp, vertical = 9.dp),
                            ) {
                                val text = row.getOrElse(c) { "" }
                                if (onChange == null) ReadingLine(text, style, lineInk(), {}) else BasicTextField(
                                    text, { cell(r, c, it.replace('\n', ' ')) }, Modifier.fillMaxWidth().testTag("HermesPageCell"), textStyle = style, cursorBrush = SolidColor(chosenInk()),
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                )
                            }
                        }
                    }
                }
            }
        }
        // Its tools come with the cursor, so a table that is only read stays a table.
        if (onChange != null) AnimatedVisibility(writing) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SmallAdd(LibraryWords.addRow, "HermesPageAddRow") { onChange { it.copy(tableRows = it.tableRows + listOf(List(columns.coerceAtLeast(1)) { "" })) } }
                SmallAdd(LibraryWords.addColumn, "HermesPageAddColumn") { onChange { table -> table.copy(tableRows = table.tableRows.map { row -> List(columns) { row.getOrElse(it) { "" } } + "" }) } }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                if (onMenu != null) BlockMenuButton(onMenu)
            }
        }
    }
}

@Composable
private fun SmallAdd(label: String, tag: String, onClick: () -> Unit) {
    val muted = LocalHermesGlassTokens.current.mutedText
    TextButton(onClick = onClick, modifier = Modifier.widthIn(min = 48.dp).testTag(tag), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) {
        Icon(painterResource(R.drawable.ic_ui_plus), contentDescription = null, tint = muted, modifier = Modifier.size(16.dp))
        Text(label, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, color = muted)
    }
}

/** The lines between a cell and the next ones. */
private fun Modifier.edges(color: Color, right: Boolean, bottom: Boolean): Modifier = drawBehind {
    val thin = 1.dp.toPx()
    if (right) drawRect(color, topLeft = Offset(size.width - thin, 0f), size = Size(thin, size.height))
    if (bottom) drawRect(color, topLeft = Offset(0f, size.height - thin), size = Size(size.width, thin))
}
