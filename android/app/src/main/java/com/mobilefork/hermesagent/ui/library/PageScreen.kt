package com.mobilefork.hermesagent.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.library.LibraryDesk
import com.mobilefork.hermesagent.library.PageMarkdown
import com.mobilefork.hermesagent.library.childrenOf
import com.mobilefork.hermesagent.library.edited
import com.mobilefork.hermesagent.library.linkBlock
import com.mobilefork.hermesagent.library.newPage
import com.mobilefork.hermesagent.library.pageBlock
import com.mobilefork.hermesagent.library.pictureBlock
import com.mobilefork.hermesagent.ui.calendar.CalendarWords
import com.mobilefork.hermesagent.ui.calendar.LocalTwentyFourHours
import com.mobilefork.hermesagent.ui.chat.rememberAttachmentPickers
import com.mobilefork.hermesagent.ui.shell.ShellBottomClearance
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellTopVeil
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.chosenInk
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How far the words of a page stand from the edge; the handle of a line fits in front of them. */
private val PageEdge = ShellPageMargin + 8.dp

/** The parts some kinds of page begin with. */
internal val PAGE_STARTS = listOf(
    Triple("Meeting notes", R.drawable.ic_app_people, "## People\n\n- \n\n## Topics\n\n1. \n\n## Decisions\n\n- \n\n## Next steps\n\n- [ ] "),
    Triple("To-do list", R.drawable.ic_page_todo, "- [ ] \n- [ ] \n- [ ] "),
    Triple("Project plan", R.drawable.ic_menu_flag, "## Goal\n\n> 🎯 \n\n## Steps\n\n| Step | Who | When |\n| --- | --- | --- |\n|  |  |  |\n|  |  |  |\n\n## Open questions\n\n- "),
    Triple("Journal", R.drawable.ic_page_book, "## What happened\n\n- \n\n## What I learned\n\n- \n\n## Tomorrow\n\n- [ ] "),
)

/** Where a page leads, and what its own menu and sheets are opened by. */
internal class PageDoors(
    val onBack: () -> Unit,
    /** Another page or file of the library. */
    val onOpen: (String) -> Unit,
    /** A page just made inside this one, which the library may not know yet. */
    val onFresh: (LibraryItem) -> Unit,
    val onMenu: () -> Unit,
    val onLook: () -> Unit,
    val onEvent: (CalendarEvent) -> Unit,
    /** Words of the page that are to become an event. */
    val onAddEvent: (String) -> Unit,
    val onPicture: (String) -> Unit,
    /** Says what happened, with the way back where there is one. */
    val say: (String, (() -> Unit)?) -> Unit,
)

/** One page of the library, open to be read and written. */
@Composable
internal fun PageScreen(
    page: LibraryItem,
    /** Not in the library yet: it is saved when something was written in it. */
    isDraft: Boolean,
    items: List<LibraryItem>,
    events: List<CalendarEvent>,
    desk: LibraryDesk,
    doors: PageDoors,
    modifier: Modifier = Modifier,
    /** Says while it is written in, when nothing else should lie over the page. */
    onWriting: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val editor = remember(page.id) { PageEditor(page) }
    val list = rememberLazyListState()
    val drag = remember(page.id) { LineDrag(list, editor) }
    var sheet by remember { mutableStateOf<PageSheet?>(null) }

    // ------------------------------------------------------------ saving
    var kept by remember(page.id) { mutableStateOf(!isDraft) }
    LaunchedEffect(isDraft) { if (!isDraft) kept = true }
    val latest by rememberUpdatedState(page)
    fun save() {
        if (!editor.unsaved || !kept && editor.isBlank) return
        desk.write(latest.id, editor.title.trim(), editor.blocks.toList(), editor.saving(), draft = latest.takeIf { !kept })
        kept = true
    }
    LaunchedEffect(editor.edits) {
        if (editor.unsaved) {
            delay(SAVE_AFTER)
            save()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { save() }
    DisposableEffect(page.id) { onDispose { save() } }
    LaunchedEffect(page.edited) { if (kept) editor.follow(page) }

    // --------------------------------------------------------- the cursor
    val writing = editor.writing != null
    val telling by rememberUpdatedState(onWriting)
    LaunchedEffect(writing) { telling(writing) }
    LaunchedEffect(editor.wanted) {
        val at = editor.indexOf(editor.wanted?.id)
        // A line that is not on the screen cannot take the cursor.
        if (at >= 0 && list.layoutInfo.visibleItemsInfo.none { it.key == editor.blocks[at].id }) list.scrollToItem(at + 1)
    }

    fun open(id: String) {
        save()
        focus.clearFocus()
        doors.onOpen(id)
    }
    fun link(address: String) {
        if (address.startsWith(PageMarkdown.PAGE_ADDRESS)) open(address.removePrefix(PageMarkdown.PAGE_ADDRESS)) else openAddress(context, address)
    }
    val byId = remember(items) { items.associateBy { it.id } }
    val actions = BlockActions(
        page = byId::get, onPage = ::open, onLink = ::link,
        onPicture = { doors.onPicture(it.mediaUrl.orEmpty()) },
        onMenu = { focus.clearFocus(); sheet = PageSheet.Line(it) },
    )
    var pictureAfter by remember { mutableStateOf<String?>(null) }
    val pickers = rememberAttachmentPickers(
        onImage = { uri -> scope.launch { desk.keepPicture(Uri.parse(uri))?.let { editor.add(pictureBlock(it), pictureAfter) } ?: doors.say(LibraryWords.fileFailed, null) } },
        onFile = { uri ->
            scope.launch {
                val file = desk.bringIn(listOf(Uri.parse(uri))).firstOrNull()
                if (file == null) doors.say(LibraryWords.fileFailed, null) else editor.add(pageBlock(file), pictureAfter)
            }
        },
        onProblem = { doors.say(it, null) },
    )

    val system = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    // The cells of a table and the title are written in as well, without the tools of a line.
    val overKeyboard = keyboard > ShellBottomClearance + system
    val tools = if (writing) PageToolbarHeight else 0.dp
    Box(modifier.fillMaxSize().testTag("HermesPage")) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = ShellPageMargin, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ShellRoundButton(R.drawable.ic_ui_back, LibraryWords.back, { save(); focus.clearFocus(); doors.onBack() }, testTag = "HermesPageBack")
                val parent = page.parentId?.let(byId::get)
                Text(
                    parent?.title?.ifBlank { LibraryWords.untitled }.orEmpty(),
                    Modifier.weight(1f).then(if (parent == null) Modifier else Modifier.clip(RoundedCornerShape(10.dp)).clickable { open(parent.id) }.padding(6.dp).testTag("HermesPageParent")),
                    style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                ShellRoundButton(R.drawable.ic_ui_more_horiz, LibraryWords.more, { save(); focus.clearFocus(); doors.onMenu() }, testTag = "HermesPageMenu")
            }
            Box(Modifier.fillMaxSize().padding(bottom = if (overKeyboard) keyboard + tools else 0.dp)) {
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = if (overKeyboard) 24.dp else ShellBottomClearance + system + 80.dp),
                ) {
                    item("~head") {
                        PageHead(page, editor, events, autoFocus = page.title.isBlank() && editor.isBlank, onLook = { save(); focus.clearFocus(); doors.onLook() }, onEvent = { save(); doors.onEvent(it) })
                    }
                    itemsIndexed(editor.blocks, key = { _, block -> block.id }, contentType = { _, block -> block.type }) { index, block ->
                        val moving = drag.id == block.id
                        Row(
                            Modifier.then(if (moving) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offset; alpha = 0.9f } else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                                .padding(top = spaceAbove(editor.blocks, index)),
                        ) {
                            Box(Modifier.width(PageEdge).height(32.dp), contentAlignment = Alignment.CenterEnd) {
                                if (editor.writing == block.id || moving) LineHandle(drag, block.id) { focus.clearFocus(); sheet = PageSheet.Line(block.id) }
                            }
                            EditableBlock(editor, index, actions, Modifier.weight(1f))
                            Box(Modifier.width(PageEdge))
                        }
                    }
                    item("~tail") {
                        PageTail(page, editor, items, onStart = { editor.fill(it) }, onOpen = ::open, twentyFour = LocalTwentyFourHours.current)
                    }
                }
                ShellTopVeil(list.canScrollBackward)
            }
        }
        AnimatedVisibility(writing, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(140)), exit = fadeOut(tween(90))) {
            PageToolbar(
                editor,
                onAdd = { sheet = PageSheet.Add(editor.writing); focus.clearFocus() },
                onTurn = { sheet = editor.writing?.let { PageSheet.Turn(it) }; focus.clearFocus() },
                onLine = { sheet = editor.writing?.let { PageSheet.Line(it) }; focus.clearFocus() },
                onHide = { focus.clearFocus() },
            )
        }
    }
    drag.id?.let { LaunchedEffect(it) { drag.followEdges(with(density) { 72.dp.toPx() }) } }

    PageSheets(
        sheet = sheet, editor = editor, items = items, page = page,
        onSheet = { sheet = it },
        onPicture = { after -> pictureAfter = after; pickers.photos() },
        onPhoto = { after -> pictureAfter = after; pickers.camera() },
        onFile = { after -> pictureAfter = after; pickers.files() },
        onNewPage = { after ->
            val inside = newPage("", parentId = page.id)
            desk.add(inside)
            editor.add(pageBlock(inside), after)
            save()
            focus.clearFocus()
            doors.onFresh(inside)
        },
        onLink = { after, address -> editor.add(linkBlock(address), after) },
        onAddEvent = { words -> save(); doors.onAddEvent(words) },
        onRemove = { id -> editor.remove(id); doors.say(LibraryWords.lineDeleted, editor::undo) },
    )
}

private const val SAVE_AFTER = 800L

/** The cover, the icon, the name, the tags and the events of a page. */
@Composable
private fun PageHead(page: LibraryItem, editor: PageEditor, events: List<CalendarEvent>, autoFocus: Boolean, onLook: () -> Unit, onEvent: (CalendarEvent) -> Unit) {
    val muted = LocalHermesGlassTokens.current.mutedText
    val title = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { title.requestFocus() }
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        if (page.hasCover) {
            PageCover(page, Modifier.padding(horizontal = ShellPageMargin).fillMaxWidth().height(148.dp).clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = LibraryWords.look, onClick = onLook).testTag("HermesPageCover"))
        }
        Column(Modifier.padding(horizontal = PageEdge), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (page.hasOwnIcon) {
                Box(Modifier.padding(top = 14.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = LibraryWords.look, onClick = onLook).testTag("HermesPageIcon")) { PageIcon(page.iconEmoji, size = 44.dp) }
            }
            val style = MaterialTheme.typography.headlineMedium.copy(color = MaterialTheme.colorScheme.onSurface)
            BasicTextField(
                value = editor.title,
                onValueChange = { if ('\n' in it) { editor.name(it.replace("\n", "")); editor.leaveTitle() } else editor.name(it) },
                modifier = Modifier.fillMaxWidth().padding(top = if (page.hasOwnIcon) 0.dp else 10.dp).focusRequester(title).semantics { heading() }.testTag("HermesPageTitle"),
                textStyle = style,
                cursorBrush = SolidColor(chosenInk()),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { editor.leaveTitle() }),
                decorationBox = { inner ->
                    if (editor.title.isEmpty()) Text(LibraryWords.titleHint, style = style.copy(color = muted.copy(alpha = 0.6f)))
                    inner()
                },
            )
            if (page.tags.isNotEmpty()) {
                Text(page.tags.joinToString("  ") { "#$it" }, Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = LibraryWords.look, onClick = onLook).testTag("HermesPageTags"), style = MaterialTheme.typography.bodyMedium, color = muted)
            }
        }
        val linked = remember(events, page.id) { events.filter { it.pageId == page.id }.sortedBy { it.start }.takeLast(3) }
        if (linked.isNotEmpty()) {
            Column(Modifier.padding(horizontal = PageEdge).padding(top = 4.dp)) {
                ShellGroup {
                    linked.forEach { event ->
                        ShellListRow(
                            event.title, Modifier.testTag("HermesPageEvent"), subtitle = CalendarWords.whenLine(event, LocalTwentyFourHours.current), titleLines = 1,
                            onClick = { onEvent(event) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), leading = { ShellRowIcon(R.drawable.ic_tab_calendar) },
                        )
                    }
                }
            }
        }
    }
}

/** What stands under the last line: how to begin an empty page, the pages inside this one, and its size. */
@Composable
private fun PageTail(page: LibraryItem, editor: PageEditor, items: List<LibraryItem>, onStart: (String) -> Unit, onOpen: (String) -> Unit, twentyFour: Boolean) {
    val linked = editor.blocks.mapNotNull { it.subPageId }.toSet()
    val inside = items.childrenOf(page.id).filter { it.id !in linked }
    val untouched = editor.blocks.all { it.type == NotionBlockType.PARAGRAPH && it.content.isBlank() }
    Column(Modifier.fillMaxWidth()) {
        // The room under the page belongs to its last line.
        Box(Modifier.fillMaxWidth().height(if (untouched) 12.dp else 88.dp).clickable(remember { MutableInteractionSource() }, null) { editor.writeAtEnd() }.testTag("HermesPageEnd"))
        Column(Modifier.padding(horizontal = PageEdge)) {
            if (untouched && inside.isEmpty()) {
                ShellSectionLabel(LibraryWords.startWith, Modifier.padding(start = 0.dp))
                ShellGroup {
                    PAGE_STARTS.forEach { (name, icon, text) ->
                        ShellListRow(name, Modifier.testTag("HermesPageStart_$name"), onClick = { onStart(text) }, contentPadding = PaddingValues(horizontal = 12.dp), leading = { ShellRowIcon(icon) })
                    }
                }
            }
            if (inside.isNotEmpty()) {
                ShellSectionLabel(LibraryWords.pagesInside)
                ShellGroup {
                    inside.forEach { child ->
                        ShellListRow(child.title.ifBlank { LibraryWords.untitled }, Modifier.testTag("HermesPageChild"), titleLines = 1, onClick = { onOpen(child.id) }, contentPadding = PaddingValues(horizontal = 12.dp), leading = { ItemIcon(child) })
                    }
                }
            }
            val words = remember(editor.edits, page.id, page.edited) { PageMarkdown.plain(editor.blocks).split(Regex("\\s+")).count { it.isNotBlank() } }
            if (words > 0) {
                Text(
                    LibraryWords.wordCount(words) + " · " + LibraryWords.time(page.edited, twentyFour), Modifier.padding(top = 16.dp).testTag("HermesPageSize"),
                    style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText,
                )
            }
        }
    }
}

// ------------------------------------------------------------------------- moving a line

/** The six dots in front of the line written in: a touch opens the line's menu, a drag moves the line. */
@Composable
private fun LineHandle(drag: LineDrag, id: String, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 24.dp, height = 32.dp).clip(RoundedCornerShape(8.dp))
            .pointerInput(id) {
                detectDragGestures(onDragStart = { drag.start(id) }, onDragEnd = drag::end, onDragCancel = drag::end) { change, by ->
                    change.consume()
                    drag.by(by.y)
                }
            }
            .clickable(onClickLabel = LibraryWords.thisLine, onClick = onClick).testTag("HermesPageHandle"),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_page_grip), contentDescription = LibraryWords.moveLine, tint = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.size(18.dp)) }
}

/** A line under the finger: it changes places with the lines whose middle it passes. */
@Stable
private class LineDrag(private val list: LazyListState, private val editor: PageEditor) {
    var id by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    private var moved = false

    fun start(id: String) {
        this.id = id
        offset = 0f
        moved = false
    }

    fun end() {
        id = null
        offset = 0f
    }

    fun by(amount: Float) {
        offset += amount
        swap()
    }

    private fun swap() {
        val id = id ?: return
        val shown = list.layoutInfo.visibleItemsInfo
        val here = shown.firstOrNull { it.key == id } ?: return
        val from = editor.indexOf(id)
        // The screen has not caught up with the last change of places yet.
        if (here.index != from + 1) return
        val middle = here.offset + offset + here.size / 2f
        val other = shown.firstOrNull { it.key != id && editor.indexOf(it.key as? String) >= 0 && middle >= it.offset && middle <= it.offset + it.size } ?: return
        // A tall line passes a small one only once it is all behind it.
        val lands = if (other.index > here.index) other.offset + other.size - here.size else other.offset
        if (abs(lands - here.offset) < 1) return
        if (list.firstVisibleItemIndex == here.index || list.firstVisibleItemIndex == other.index) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        editor.moveTo(from, editor.indexOf(other.key as String), first = !moved)
        moved = true
        offset += here.offset - lands
    }

    /** Near the top or the bottom the page scrolls along. */
    suspend fun followEdges(edge: Float) {
        while (true) {
            withFrameNanos { }
            val here = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: continue
            val top = here.offset + offset
            val bottom = top + here.size
            val end = list.layoutInfo.viewportEndOffset.toFloat()
            val step = when {
                top < edge / 2 -> (top - edge / 2) / 8
                bottom > end - edge -> (bottom - end + edge) / 8
                else -> 0f
            }
            if (step != 0f) {
                offset += list.scrollBy(step.coerceIn(-24f, 24f))
                swap()
            }
        }
    }
}

/** Opens an address outside the app; one written without its beginning is taken for one of the web. */
internal fun openAddress(context: Context, address: String): Boolean = runCatching {
    val uri = Uri.parse(if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(address)) address else "https://$address")
    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)
