package com.mobilefork.hermesagent.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.data.model.LibraryItem
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.calendar.CalendarChange
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.EventPhrases
import com.mobilefork.hermesagent.calendar.EventReminders
import com.mobilefork.hermesagent.calendar.clashesWith
import com.mobilefork.hermesagent.library.LibraryDesk
import com.mobilefork.hermesagent.library.LibraryFiles
import com.mobilefork.hermesagent.library.LibraryFind
import com.mobilefork.hermesagent.library.Shelf
import com.mobilefork.hermesagent.library.insideOf
import com.mobilefork.hermesagent.library.isNote
import com.mobilefork.hermesagent.library.newItemId
import com.mobilefork.hermesagent.library.newPage
import com.mobilefork.hermesagent.library.searchLibrary
import com.mobilefork.hermesagent.library.shelf
import com.mobilefork.hermesagent.library.starred
import com.mobilefork.hermesagent.library.tagCounts
import com.mobilefork.hermesagent.ui.brain.AgentDoor
import com.mobilefork.hermesagent.ui.brain.AskAgentButton
import com.mobilefork.hermesagent.ui.brain.AskAgentSheet
import com.mobilefork.hermesagent.ui.calendar.EventForm
import com.mobilefork.hermesagent.ui.calendar.LocalTwentyFourHours
import com.mobilefork.hermesagent.ui.calendar.nextHour
import com.mobilefork.hermesagent.ui.chat.rememberAttachmentPickers
import com.mobilefork.hermesagent.ui.shell.ShellBottomClearance
import com.mobilefork.hermesagent.ui.shell.ShellChoiceChip
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellPageTitle
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.shell.ShellSearchField
import com.mobilefork.hermesagent.ui.shell.ShellTabContent
import com.mobilefork.hermesagent.ui.shell.ShellTextTabs
import com.mobilefork.hermesagent.ui.shell.ShellUndoBar
import com.mobilefork.hermesagent.ui.shell.rememberShellUndoState
import com.mobilefork.hermesagent.ui.shell.shellAboveBarAndKeyboardInsideSystemBars
import com.mobilefork.hermesagent.ui.shell.shellPageSlide
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The tab after the shelves. */
private val TRASH = Shelf.entries.size

/** What lies over the page, and which item it is about. */
private data class Over(val what: What, val id: String = "")

private enum class What { Menu, Look, Rename, Move, Share, History, Trashed, Options, AddFile, EmptyTrash, Ask }

private val OverSaver = Saver<Over?, String>(save = { over -> over?.let { "${it.what.name} ${it.id}" }.orEmpty() }, restore = { text -> text.takeIf { it.isNotEmpty() }?.let { Over(What.valueOf(it.substringBefore(' ')), it.substringAfter(' ')) } })

/** A page nothing was written in yet is only its name and its place. */
private val FreshSaver = Saver<LibraryItem?, String>(save = { page -> page?.let { "${it.id} ${it.parentId.orEmpty()}" }.orEmpty() }, restore = { text -> text.takeIf { it.isNotEmpty() }?.let { newPage("", parentId = it.substringAfter(' ').ifBlank { null }).copy(id = it.substringBefore(' ')) } })

/** What is on the screen: the shelves, or an item at some depth. */
private data class Shown(val depth: Int, val id: String?, val key: String)

/**
 * The library: pages to write in, and the documents, images and videos kept beside them. Pages can lie in one
 * another, be linked to events of the calendar, and be handed to the agent, which reads and writes the same ones.
 */
@Composable
internal fun LibraryPage(
    desk: LibraryDesk,
    events: List<CalendarEvent>,
    onCalendar: (CalendarChange) -> Unit,
    /** Opens the calendar on an event; closing it comes back to the page with this id. */
    onOpenEvent: (CalendarEvent, String) -> Unit,
    door: AgentDoor,
    templates: @Composable () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    startItemId: String? = null,
    /** [startItemId] was opened from another part of the app, and closing it goes back there. */
    returnsFromStart: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val loaded by desk.items.collectAsState()
    val trash by desk.trash.collectAsState()
    val items = loaded.orEmpty()
    val known = remember(items) { items.tagCounts().map { it.first } }
    val undo = rememberShellUndoState()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.Edited) }
    var tag by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    /** The items opened one from another; the last one is on the screen. */
    var path by rememberSaveable { mutableStateOf(listOfNotNull(startItemId)) }
    var fresh by rememberSaveable(stateSaver = FreshSaver) { mutableStateOf<LibraryItem?>(null) }
    var over by rememberSaveable(stateSaver = OverSaver) { mutableStateOf<Over?>(null) }
    var coverFor by rememberSaveable { mutableStateOf<String?>(null) }
    var viewing by rememberSaveable { mutableStateOf<String?>(null) }
    var event by remember { mutableStateOf<CalendarEvent?>(null) }
    var writing by remember { mutableStateOf(false) }

    /** How each opened item last was: one that is leaving the screen is still drawn when it is gone from the library. */
    val last = remember { HashMap<String, LibraryItem>() }
    fun item(id: String?): LibraryItem? = items.firstOrNull { it.id == id } ?: fresh?.takeIf { it.id == id }
    val top = path.lastOrNull()
    val topItem = item(top)
    if (topItem != null) last[topItem.id] = topItem

    fun open(id: String) { path = path - id + id }
    fun leave() {
        val closing = path.lastOrNull() ?: return
        if (returnsFromStart && path.size == 1 && closing == startItemId) onBack() else path = path.dropLast(1)
    }
    fun write(parentId: String? = null) {
        val page = newPage("", parentId = parentId).let { if (tag.isBlank()) it else it.copy(tags = listOf(tag)) }
        fresh = page
        open(page.id)
    }
    /** Anything done to a page that was never saved needs it to be in the library first. */
    fun settled(id: String): String {
        fresh?.takeIf { it.id == id && items.none { item -> item.id == id } }?.let { desk.add(it) }
        return id
    }
    fun over(what: What, id: String = "") { over = Over(what, id) }

    LaunchedEffect(top, topItem == null, loaded != null) {
        if (top == null || topItem != null || loaded == null) return@LaunchedEffect
        // A page made a moment ago is still on its way; one that was here and is not any more was deleted.
        if (top !in last) delay(NEW_PAGE_WAIT) else undo.show(LibraryWords.pageGone)
        path = path - top
    }

    val several = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val found = desk.bringIn(uris)
            if (found.isEmpty()) undo.show(LibraryWords.fileFailed)
            else {
                tab = found.first().shelf.ordinal
                undo.show(LibraryWords.filesAdded(found.size)) { found.forEach { desk.delete(it.id) } }
            }
        }
    }
    val pickers = rememberAttachmentPickers(
        onImage = { uri ->
            val address = Uri.parse(uri)
            val page = coverFor
            coverFor = null
            scope.launch {
                if (page != null) desk.keepPicture(address)?.let { picture -> desk.edit(page, touch = false) { it.copy(customCoverUri = picture, mediaUrl = null) } } ?: undo.show(LibraryWords.fileFailed)
                else if (desk.bringIn(listOf(address)).isEmpty()) undo.show(LibraryWords.fileFailed)
                else tab = Shelf.Images.ordinal
            }
        },
        onFile = {},
        onProblem = { undo.show(it) },
    )

    fun planEvent(words: String, pageId: String) {
        val read = EventPhrases.read(words, LocalDate.now())
        val start = LocalDate.now().atTime(nextHour())
        val blank = CalendarEvent(title = read.title.ifBlank { words }.take(120), start = start, end = start.plusHours(1), reminders = EventReminders.usual(context), pageId = pageId)
        event = if (read.saysWhen) read.applyTo(blank) else blank
    }

    fun remove(id: String) {
        val title = item(id)?.title.orEmpty()
        path = path - id
        desk.delete(id)
        undo.show(if (title.isBlank()) LibraryWords.deleted else "“${title.take(30)}”: ${LibraryWords.deleted.replaceFirstChar { it.lowercase() }}") { desk.restore(id) }
    }

    BackHandler {
        when {
            top != null -> leave()
            searching -> { searching = false; query = "" }
            tag.isNotBlank() -> tag = ""
            tab != 0 -> tab = 0
            else -> onBack()
        }
    }

    val system = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottom = PaddingValues(bottom = ShellBottomClearance + 64.dp + system)
    val holder = rememberSaveableStateHolder()
    CompositionLocalProvider(LocalTwentyFourHours provides remember { DateFormat.is24HourFormat(context) }) {
        Box(modifier.fillMaxSize().testTag("HermesLibraryPage")) {
            AnimatedContent(
                // Pictures of one shelf are leafed through on one screen.
                targetState = Shown(path.size, top, if (top == null) "shelves" else if (topItem?.shelf == Shelf.Images) "pictures ${path.size}" else top),
                contentKey = { it.key },
                transitionSpec = { shellPageSlide(forward = targetState.depth >= initialState.depth) },
                modifier = Modifier.fillMaxSize(),
                label = "library",
            ) { shown ->
                holder.SaveableStateProvider(shown.key) {
                    val open = shown.id?.let { item(it) ?: last[it] }
                    when {
                        shown.id == null -> Shelves(
                            items, loaded != null, trash, tab, { tab = it }, sort, tag, { tag = "" }, searching, query, { query = it }, bottom,
                            onSearch = { on -> searching = on; if (!on) query = "" },
                            onNew = { if (tab == Shelf.Notes.ordinal) write() else over(What.AddFile) },
                            onOptions = { over(if (tab == TRASH) What.EmptyTrash else What.Options) },
                            onOpen = { open(it.id) },
                            onMenu = { over(What.Menu, it.id) },
                            onTrashed = { over(What.Trashed, it) },
                            templates = templates,
                        )
                        open == null -> Unit
                        open.isNote -> PageScreen(
                            page = open, isDraft = items.none { it.id == open.id }, items = items, events = events, desk = desk,
                            doors = PageDoors(
                                onBack = ::leave,
                                onOpen = ::open,
                                onFresh = { page -> fresh = page; open(page.id) },
                                onMenu = { over(What.Menu, settled(open.id)) },
                                onLook = { over(What.Look, settled(open.id)) },
                                onEvent = { onOpenEvent(it, open.id) },
                                onAddEvent = { planEvent(it, settled(open.id)) },
                                onPicture = { viewing = it },
                                say = undo::show,
                            ),
                            onWriting = { if (shown.id == path.lastOrNull()) writing = it },
                        )
                        else -> FileScreen(
                            item = open,
                            pictures = remember(items, sort) { items.filter { it.shelf == Shelf.Images }.sortedAs(sort) },
                            // Only the page on top may say what is shown; the one sliding away still settles.
                            onShown = { id -> if (path.lastOrNull() == shown.id && id != shown.id) path = path.dropLast(1) + id },
                            onBack = ::leave,
                            onMenu = { over(What.Menu, open.id) },
                            say = { undo.show(it) },
                        )
                    }
                }
            }
            if (top == null || topItem?.isNote != true) LaunchedEffect(top) { writing = false }
            if (!writing && !(top == null && tab == TRASH)) {
                Box(Modifier.align(Alignment.BottomEnd).padding(end = ShellPageMargin, bottom = ShellBottomClearance + system)) {
                    AskAgentButton(LibraryWords.ask) { focus.clearFocus(); over(What.Ask, top?.let(::settled).orEmpty()) }
                }
            }
            ShellUndoBar(
                undo, LibraryWords.undo,
                Modifier.align(Alignment.BottomCenter).padding(horizontal = ShellPageMargin)
                    .then(if (writing) Modifier.shellAboveBarAndKeyboardInsideSystemBars().padding(bottom = PageToolbarHeight + 10.dp) else Modifier.padding(bottom = ShellBottomClearance + system)),
            )
        }

        viewing?.let { PictureViewer(it) { viewing = null } }

        event?.let { draft ->
            EventForm(
                initial = draft, isNew = true, clashes = { clashesWith(it, events) },
                onSave = { written, _ ->
                    event = null
                    val change = CalendarChange(emptyList(), listOf(written))
                    onCalendar(change)
                    undo.show(LibraryWords.eventAdded) { onCalendar(change.undone()) }
                },
                onDismiss = { event = null },
            )
        }

        val close = { over = null }
        val about = over?.id?.let(::item)
        when (over?.what) {
            null -> Unit
            What.Options -> OptionsSheet(sort, tag, items, { sort = it }, { tag = it }, close)
            What.AddFile -> AddFileSheet(
                Shelf.entries[tab.coerceAtMost(Shelf.entries.lastIndex)],
                onChoose = { several.launch(arrayOf(when (tab) { Shelf.Images.ordinal -> "image/*"; Shelf.Videos.ordinal -> "video/*"; else -> "*/*" })) },
                onPhoto = pickers.camera,
                onLink = { address, name -> desk.add(linkedItem(Shelf.entries[tab], address, name)) },
                onDismiss = close,
            )
            What.EmptyTrash -> EmptyTrashSheet({ desk.emptyTrash() }, close)
            What.Trashed -> trash.firstOrNull { it.item.id == over?.id }?.let { gone ->
                TrashSheet(gone, trash.count { it.group == gone.group } - 1, onRestore = { desk.restore(gone.item.id); undo.show(LibraryWords.restored) }, onForGood = { desk.emptyTrash(listOf(gone.item.id)) }, onDismiss = close)
            }
            What.Ask -> AskSheet(about, door, close)
            else -> about?.let { chosen ->
                val id = chosen.id
                when (over?.what) {
                    What.Menu -> ItemMenu(
                        chosen, remember(items, id) { items.insideOf(id).size },
                        ItemActions(
                            onStar = { desk.edit(id, touch = false) { it.starred(!it.starred) } },
                            onPageInside = { write(parentId = id) },
                            onLook = { over(What.Look, id) },
                            onRename = { over(What.Rename, id) },
                            onMove = { over(What.Move, id) },
                            onDuplicate = { desk.duplicate(id) { LibraryWords.copyOf(it) }; undo.show(LibraryWords.duplicated) },
                            onShare = {
                                if (chosen.isNote) over(What.Share, id)
                                else if (!(if (chosen.filePath.isBlank()) shareText(context, chosen.mediaUrl.orEmpty()) else LibraryFiles.share(context, chosen))) undo.show(LibraryWords.shareFailed)
                            },
                            onOpenElsewhere = {
                                if (!(if (chosen.filePath.isBlank()) openAddress(context, chosen.mediaUrl.orEmpty()) else LibraryFiles.openElsewhere(context, chosen))) undo.show(LibraryWords.noApp)
                            },
                            onAddEvent = { planEvent(chosen.title.ifBlank { LibraryWords.untitled }, id) },
                            onHistory = { over(What.History, id) },
                            onDelete = { remove(id) },
                        ),
                        close,
                    )
                    What.Look -> LookSheet(chosen, known, onChange = { how -> desk.edit(id, touch = false, how) }, onPhoneCover = { coverFor = id; pickers.photos() }, onDismiss = close)
                    What.Rename -> RenameSheet(chosen, known, onSave = { name, tags -> desk.edit(id, touch = false) { it.copy(title = name, tags = tags) } }, onDismiss = close)
                    What.Move -> MoveSheet(chosen, items, onMove = { parent ->
                        val before = chosen.parentId
                        desk.moveInto(id, parent)
                        undo.show(LibraryWords.moved) { desk.moveInto(id, before) }
                    }, onDismiss = close)
                    What.Share -> ShareSheet(
                        onWords = { if (!LibraryFiles.shareWords(context, chosen)) undo.show(LibraryWords.shareFailed) },
                        onMarkdown = { if (!LibraryFiles.sharePage(context, chosen)) undo.show(LibraryWords.shareFailed) },
                        onPrint = { if (!printPage(context, chosen)) undo.show(LibraryWords.shareFailed) },
                        onDismiss = close,
                    )
                    What.History -> HistorySheet(chosen, desk, onRestore = { desk.goBackTo(id, it); undo.show(LibraryWords.versionBack) }, onDismiss = close)
                    else -> Unit
                }
            }
        }
    }
}

private const val NEW_PAGE_WAIT = 2_500L

private fun linkedItem(shelf: Shelf, address: String, name: String): LibraryItem {
    val full = if ("://" in address) address else "https://$address"
    val now = System.currentTimeMillis()
    return LibraryItem(
        id = newItemId(), title = name.ifBlank { full.substringAfter("://").removePrefix("www.").trimEnd('/').take(80) }, category = shelf.category,
        dateAdded = now, lastModified = now, isRecent = true, section = "Privat", iconEmoji = "", mediaUrl = full,
    )
}

private fun shareText(context: Context, text: String): Boolean = runCatching {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)

/** The title, the shelves and what stands on the one chosen; or, while searching, what was found on all of them. */
@Composable
private fun Shelves(
    items: List<LibraryItem>, loaded: Boolean, trash: List<com.mobilefork.hermesagent.library.TrashedItem>,
    tab: Int, onTab: (Int) -> Unit, sort: LibrarySort, tag: String, onClearTag: () -> Unit,
    searching: Boolean, query: String, onQuery: (String) -> Unit, bottom: PaddingValues,
    onSearch: (Boolean) -> Unit, onNew: () -> Unit, onOptions: () -> Unit,
    onOpen: (LibraryItem) -> Unit, onMenu: (LibraryItem) -> Unit, onTrashed: (String) -> Unit, templates: @Composable () -> Unit,
) = Column(Modifier.fillMaxSize().statusBarsPadding()) {
    if (searching) {
        Row(Modifier.fillMaxWidth().padding(horizontal = ShellPageMargin, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ShellSearchField(query, onQuery, LibraryWords.search, "HermesLibrarySearch", Modifier.weight(1f), autoFocus = query.isBlank())
            ShellRoundButton(R.drawable.ic_action_close, LibraryWords.close, { onSearch(false) }, testTag = "HermesLibrarySearchClose")
        }
        // What was found last stays until the next words were looked up.
        var found by remember { mutableStateOf<List<LibraryFind>?>(null) }
        LaunchedEffect(query, items) { found = withContext(Dispatchers.Default) { searchLibrary(items, query) } }
        found?.let { FoundShelf(query, it, bottom, onOpen, onMenu) }
        return@Column
    }
    ShellPageTitle(LibraryWords.title, Modifier.padding(horizontal = ShellPageMargin)) {
        ShellRoundButton(R.drawable.ic_ui_search, LibraryWords.search, { onSearch(true) }, testTag = "HermesLibrarySearchOpen")
        if (tab != TRASH) ShellRoundButton(R.drawable.ic_ui_plus, if (tab == 0) LibraryWords.newPage else LibraryWords.addFile, onNew, testTag = "HermesLibraryAdd")
    }
    Row(Modifier.fillMaxWidth().padding(start = ShellPageMargin, end = ShellPageMargin - 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ShellTextTabs(LibraryWords.shelves, tab, onTab, Modifier.weight(1f), testTagPrefix = "HermesLibraryShelf")
        if (tab != TRASH) IconButton(onClick = onOptions, modifier = Modifier.testTag("HermesLibraryMore")) {
            Icon(painterResource(R.drawable.ic_ui_more_horiz), contentDescription = LibraryWords.options, tint = LocalHermesGlassTokens.current.mutedText)
        } else if (trash.isNotEmpty()) TextButton(onClick = onOptions, modifier = Modifier.testTag("HermesLibraryMore")) { Text(LibraryWords.empty) }
    }
    if (tag.isNotBlank() && tab != TRASH) {
        Box(Modifier.padding(start = ShellPageMargin, top = 8.dp)) { ShellChoiceChip("#$tag  ×", true, onClearTag, "HermesLibraryTagClear") }
    }
    if (!loaded) return@Column
    val shelves = rememberSaveableStateHolder()
    ShellTabContent(tab, Modifier.fillMaxSize()) { index ->
        shelves.SaveableStateProvider(index) {
            if (index == TRASH) return@SaveableStateProvider TrashShelf(trash, bottom) { onTrashed(it.item.id) }
            val here = remember(items, tag, index) { items.filter { it.shelf.ordinal == index && (tag.isBlank() || it.tags.any { own -> own.equals(tag, ignoreCase = true) }) } }
            when (Shelf.entries[index]) {
                Shelf.Notes -> NotesShelf(here, tag, sort, bottom, onOpen, onMenu, onNew, templates)
                Shelf.Documents -> DocumentsShelf(here, sort, bottom, onOpen, onMenu, onNew)
                Shelf.Images -> ImagesShelf(here, sort, bottom, onOpen, onMenu, onNew)
                Shelf.Videos -> VideosShelf(here, sort, bottom, onOpen, onMenu, onNew)
            }
        }
    }
}

@Composable
private fun AskSheet(item: LibraryItem?, door: AgentDoor, onDismiss: () -> Unit) {
    val ask = remember(item?.id) { libraryAsk(item) }
    AskAgentSheet(ask.title, item?.title.orEmpty(), ask.context, LibraryWords.askHint, ask.suggestions, door, onDismiss, attach = ask.attach)
}
