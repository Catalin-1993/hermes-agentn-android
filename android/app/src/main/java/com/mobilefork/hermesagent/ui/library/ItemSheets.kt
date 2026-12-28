package com.mobilefork.hermesagent.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.LibraryItem
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.library.LibraryDesk
import com.mobilefork.hermesagent.library.PageVersion
import com.mobilefork.hermesagent.library.Shelf
import com.mobilefork.hermesagent.library.TrashedItem
import com.mobilefork.hermesagent.library.edited
import com.mobilefork.hermesagent.library.file
import com.mobilefork.hermesagent.library.insideOf
import com.mobilefork.hermesagent.library.isNote
import com.mobilefork.hermesagent.library.pageBlocks
import com.mobilefork.hermesagent.library.pathTo
import com.mobilefork.hermesagent.library.plainLetters
import com.mobilefork.hermesagent.library.starred
import com.mobilefork.hermesagent.library.tagCounts
import com.mobilefork.hermesagent.ui.calendar.LocalTwentyFourHours
import com.mobilefork.hermesagent.ui.shell.ShellActionRow
import com.mobilefork.hermesagent.ui.shell.ShellChoiceChip
import com.mobilefork.hermesagent.ui.shell.ShellChoiceRow
import com.mobilefork.hermesagent.ui.shell.ShellEntryArea
import com.mobilefork.hermesagent.ui.shell.ShellEntryField
import com.mobilefork.hermesagent.ui.shell.ShellFormLabel
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSearchField
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellSheetPages
import com.mobilefork.hermesagent.ui.shell.ShellTextTabs
import com.mobilefork.hermesagent.ui.shell.bleed
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.chosenInk

/** What can be done with a page or a file, from its row or from the page itself. */
internal class ItemActions(
    val onStar: () -> Unit,
    val onPageInside: () -> Unit,
    val onLook: () -> Unit,
    val onRename: () -> Unit,
    val onMove: () -> Unit,
    val onDuplicate: () -> Unit,
    val onShare: () -> Unit,
    val onOpenElsewhere: () -> Unit,
    val onAddEvent: () -> Unit,
    val onHistory: () -> Unit,
    val onDelete: () -> Unit,
)

@Composable
internal fun ItemMenu(item: LibraryItem, inside: Int, actions: ItemActions, onDismiss: () -> Unit) {
    fun then(action: () -> Unit) = { onDismiss(); action() }
    val note = if (item.isNote) {
        listOfNotNull(LibraryWords.time(item.edited, LocalTwentyFourHours.current), remember(item) { LibraryWords.words(item) }.takeIf { it > 0 }?.let(LibraryWords::wordCount), inside.takeIf { it > 0 }?.let(LibraryWords::inside)).joinToString(" · ")
    } else LibraryWords.fileLine(item)
    ShellSheet(onDismiss, "HermesLibraryMenu") {
        ShellSheetHeader(item.title.ifBlank { LibraryWords.untitled }, note = note)
        ShellGroup {
            ShellActionRow(if (item.starred) LibraryWords.unfavorite else LibraryWords.favorite, if (item.starred) R.drawable.ic_page_star_on else R.drawable.ic_page_star, Modifier.testTag("HermesLibraryStar"), onClick = then(actions.onStar))
            if (item.isNote) {
                ShellActionRow(LibraryWords.pageInside, R.drawable.ic_ui_plus, Modifier.testTag("HermesLibraryPageInside"), onClick = then(actions.onPageInside))
                ShellActionRow(LibraryWords.look, R.drawable.ic_set_palette, Modifier.testTag("HermesLibraryLook"), onClick = then(actions.onLook))
                ShellActionRow(LibraryWords.moveTo, R.drawable.ic_page_move, Modifier.testTag("HermesLibraryMove"), onClick = then(actions.onMove))
                ShellActionRow(LibraryWords.duplicate, R.drawable.ic_agent_copy, Modifier.testTag("HermesLibraryDuplicate"), onClick = then(actions.onDuplicate))
            } else {
                ShellActionRow(LibraryWords.rename, R.drawable.ic_ui_edit, Modifier.testTag("HermesLibraryRename"), onClick = then(actions.onRename))
                ShellActionRow(LibraryWords.openElsewhere, R.drawable.ic_action_external, Modifier.testTag("HermesLibraryOpenElsewhere"), onClick = then(actions.onOpenElsewhere))
            }
            ShellActionRow(LibraryWords.share, R.drawable.ic_agent_share, Modifier.testTag("HermesLibraryShare"), onClick = then(actions.onShare))
            if (item.isNote) {
                ShellActionRow(LibraryWords.toCalendar, R.drawable.ic_tab_calendar, Modifier.testTag("HermesLibraryEvent"), onClick = then(actions.onAddEvent))
                ShellActionRow(LibraryWords.history, R.drawable.ic_action_history, Modifier.testTag("HermesLibraryHistory"), onClick = then(actions.onHistory))
            }
            ShellActionRow(LibraryWords.delete, R.drawable.ic_action_trash, Modifier.testTag("HermesLibraryDelete"), destructive = true, onClick = then(actions.onDelete))
        }
    }
}

@Composable
internal fun ShareSheet(onWords: () -> Unit, onMarkdown: () -> Unit, onPrint: () -> Unit, onDismiss: () -> Unit) = ShellSheet(onDismiss, "HermesLibraryShareSheet") {
    ShellSheetHeader(LibraryWords.share)
    ShellGroup {
        ShellActionRow(LibraryWords.shareWords, R.drawable.ic_page_text, Modifier.testTag("HermesLibraryShareWords")) { onDismiss(); onWords() }
        ShellActionRow(LibraryWords.shareMarkdown, R.drawable.ic_action_file, Modifier.testTag("HermesLibraryShareFile")) { onDismiss(); onMarkdown() }
        ShellActionRow(LibraryWords.sharePdf, R.drawable.ic_agent_share, Modifier.testTag("HermesLibrarySharePdf")) { onDismiss(); onPrint() }
    }
}

/** Finds one page among all of them; the way down to it tells pages of one name apart. */
@Composable
internal fun PickPageSheet(title: String, items: List<LibraryItem>, onDismiss: () -> Unit, first: (@Composable () -> Unit)? = null, onPick: (LibraryItem) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(items, query) {
        val wanted = plainLetters(query.trim())
        items.filter { wanted.isEmpty() || wanted in plainLetters(it.title) }.sortedByDescending { it.edited }.take(40)
    }
    ShellSheet(onDismiss, "HermesLibraryPickPage") {
        ShellSheetHeader(title)
        if (items.size > 6) ShellSearchField(query, { query = it }, LibraryWords.search, "HermesLibraryPickSearch")
        ShellGroup {
            if (query.isBlank()) first?.invoke()
            found.forEach { item ->
                ShellListRow(
                    item.title.ifBlank { LibraryWords.untitled }, Modifier.testTag("HermesLibraryPick"), titleLines = 1,
                    subtitle = if (item.isNote) remember(items, item.id) { items.pathTo(item.id).dropLast(1).joinToString(" / ") { it.title.ifBlank { LibraryWords.untitled } } } else LibraryWords.fileLine(item),
                    onClick = { onPick(item) }, leading = { ItemIcon(item) },
                )
            }
        }
    }
}

@Composable
internal fun MoveSheet(item: LibraryItem, items: List<LibraryItem>, onMove: (String?) -> Unit, onDismiss: () -> Unit) {
    val places = remember(items, item.id) { (items.insideOf(item.id) + item.id).let { own -> items.filter { it.isNote && it.id !in own && it.id != item.parentId } } }
    PickPageSheet(
        LibraryWords.moveTitle, places, onDismiss,
        first = if (item.parentId == null) null else ({ ShellListRow(LibraryWords.topOfLibrary, Modifier.testTag("HermesLibraryMoveTop"), onClick = { onDismiss(); onMove(null) }, leading = { ShellRowIcon(R.drawable.ic_tab_library) }) }),
    ) { onDismiss(); onMove(it.id) }
}

/** How the page was before, each readable before it is brought back. */
@Composable
internal fun HistorySheet(item: LibraryItem, desk: LibraryDesk, onRestore: (PageVersion) -> Unit, onDismiss: () -> Unit) {
    val versions by produceState<List<PageVersion>?>(null, item.id) { value = desk.versions(item.id) }
    var shown by remember { mutableStateOf<PageVersion?>(null) }
    val twentyFour = LocalTwentyFourHours.current
    ShellSheet(onDismiss, "HermesLibraryHistorySheet", footer = shown?.let { version ->
        { ShellMainButton(LibraryWords.historyRestore, Modifier.testTag("HermesLibraryVersionBack")) { onDismiss(); onRestore(version) } }
    }) {
        ShellSheetPages(shown, depth = { if (it == null) 0 else 1 }) { version ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (version == null) {
                    ShellSheetHeader(LibraryWords.history, note = if (versions?.isEmpty() == true) LibraryWords.historyNote else "")
                    ShellGroup {
                        versions?.forEach { ShellListRow(LibraryWords.time(it.at, twentyFour), Modifier.testTag("HermesLibraryVersion"), subtitle = it.item.snippet, subtitleLines = 1, onClick = { shown = it }) }
                        if (versions?.isEmpty() == true) ShellListRow(LibraryWords.historyNone, titleColor = LocalHermesGlassTokens.current.mutedText)
                    }
                } else {
                    ShellSheetHeader(LibraryWords.time(version.at, twentyFour), onBack = { shown = null })
                    Column(Modifier.padding(horizontal = 4.dp)) {
                        Text(version.item.title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                        ReadingBlocks(remember(version) { version.item.pageBlocks() }, BlockActions(), Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}

/** How a shelf is ordered, and which tag it is narrowed to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OptionsSheet(sort: LibrarySort, tag: String, items: List<LibraryItem>, onSort: (LibrarySort) -> Unit, onTag: (String) -> Unit, onDismiss: () -> Unit) = ShellSheet(onDismiss, "HermesLibraryOptions") {
    ShellSheetHeader(LibraryWords.sort)
    ShellGroup {
        LibrarySort.entries.forEach { ShellChoiceRow(LibraryWords.sorts[it.ordinal], sort == it, { onSort(it) }, Modifier.testTag("HermesLibrarySort_${it.name}")) }
    }
    val tags = remember(items) { items.tagCounts().take(24) }
    if (tags.isNotEmpty()) {
        ShellSectionLabel(LibraryWords.tags)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShellChoiceChip(LibraryWords.allTags, tag.isBlank(), { onTag("") }, "HermesLibraryTag_all")
            tags.forEach { (name, count) -> ShellChoiceChip("$name  $count", tag.equals(name, ignoreCase = true), { onTag(name) }, "HermesLibraryTag_$name") }
        }
    }
}

internal enum class LibrarySort { Edited, Name, Added }

internal fun List<LibraryItem>.sortedAs(sort: LibrarySort): List<LibraryItem> = when (sort) {
    LibrarySort.Edited -> sortedByDescending { it.edited }
    LibrarySort.Name -> sortedBy { plainLetters(it.title) }
    LibrarySort.Added -> sortedByDescending { it.dateAdded }
}

/** Where a new file comes from. */
@Composable
internal fun AddFileSheet(shelf: Shelf, onChoose: () -> Unit, onPhoto: () -> Unit, onLink: (String, String) -> Unit, onDismiss: () -> Unit) {
    var link by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    val ready = '.' in address && ' ' !in address.trim()
    val done = { if (ready) { onDismiss(); onLink(address.trim(), name.trim()) } }
    ShellSheet(onDismiss, "HermesLibraryAddSheet", footer = if (!link) null else ({
        ShellMainButton(LibraryWords.add, Modifier.testTag("HermesLibraryLinkAdd"), enabled = ready, onClick = done)
    })) {
        ShellSheetPages(link, depth = { if (it) 1 else 0 }) { onLinkPage ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!onLinkPage) {
                    ShellSheetHeader(LibraryWords.addFile)
                    ShellGroup {
                        val (label, icon) = when (shelf) {
                            Shelf.Images -> LibraryWords.chooseImages to R.drawable.ic_action_image
                            Shelf.Videos -> LibraryWords.chooseVideos to R.drawable.ic_topic_video
                            else -> LibraryWords.chooseFiles to R.drawable.ic_action_file
                        }
                        ShellActionRow(label, icon, Modifier.testTag("HermesLibraryChoose")) { onDismiss(); onChoose() }
                        if (shelf != Shelf.Videos) ShellActionRow(LibraryWords.takePhoto, R.drawable.ic_action_camera, Modifier.testTag("HermesLibraryPhoto")) { onDismiss(); onPhoto() }
                        ShellActionRow(LibraryWords.fromLink, R.drawable.ic_page_link, Modifier.testTag("HermesLibraryFromLink")) { link = true }
                    }
                } else {
                    ShellSheetHeader(LibraryWords.fromLink, onBack = { link = false })
                    ShellEntryArea {
                        ShellEntryField(address, { address = it }, LibraryWords.linkHint, "HermesLibraryLinkAddress", primary = true, autoFocus = true)
                        ShellEntryField(name, { name = it }, LibraryWords.nameHint, "HermesLibraryLinkName", minLines = 1, maxLines = 1, onDone = done)
                    }
                }
            }
        }
    }
}

/** The name and the tags of a file. */
@Composable
internal fun RenameSheet(item: LibraryItem, known: List<String>, onSave: (String, List<String>) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(item.title) }
    var tags by rememberSaveable { mutableStateOf(item.tags) }
    ShellSheet(onDismiss, "HermesLibraryRenameSheet", footer = {
        ShellMainButton(LibraryWords.save, Modifier.testTag("HermesLibraryNameSave"), enabled = name.isNotBlank()) { onDismiss(); onSave(name.trim(), tags) }
    }) {
        ShellSheetHeader(LibraryWords.rename)
        ShellEntryArea { ShellEntryField(name, { name = it }, LibraryWords.nameHint, "HermesLibraryName", primary = true) }
        TagChoice(tags, known) { tags = it }
    }
}

/** The tags something has, first, then those it could have, and a line for one that is new. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagChoice(tags: List<String>, known: List<String>, onTags: (List<String>) -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    fun has(name: String) = tags.any { it.equals(name, ignoreCase = true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ShellFormLabel(LibraryWords.tags)
        val offered = tags + known.filter { !has(it) }.take(12)
        if (offered.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            offered.forEach { name -> ShellChoiceChip(name, has(name), { onTags(if (has(name)) tags.filter { !it.equals(name, ignoreCase = true) } else tags + name) }, "HermesLibraryTagChoice_$name") }
        }
        ShellEntryArea {
            ShellEntryField(typed, { typed = it }, LibraryWords.tagHint, "HermesLibraryTagNew", minLines = 1, maxLines = 1, onDone = {
                val added = typed.split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() && !has(it) }
                if (added.isNotEmpty()) onTags((tags + added).distinctBy { it.lowercase() }.take(12))
                typed = ""
            })
        }
    }
}

/** Something deleted: brought back, or gone for good. */
@Composable
internal fun TrashSheet(trashed: TrashedItem, inside: Int, onRestore: () -> Unit, onForGood: () -> Unit, onDismiss: () -> Unit) = ShellSheet(onDismiss, "HermesLibraryTrashSheet") {
    ShellSheetHeader(trashed.item.title.ifBlank { LibraryWords.untitled }, note = listOfNotNull(LibraryWords.daysLeft(trashed.deletedAt), inside.takeIf { it > 0 }?.let(LibraryWords::inside)).joinToString(" · "))
    ShellGroup {
        ShellActionRow(LibraryWords.restore, R.drawable.ic_page_undo, Modifier.testTag("HermesLibraryRestore")) { onDismiss(); onRestore() }
        ShellActionRow(LibraryWords.deleteForGood, R.drawable.ic_action_trash, Modifier.testTag("HermesLibraryForGood"), destructive = true) { onDismiss(); onForGood() }
    }
}

@Composable
internal fun EmptyTrashSheet(onEmpty: () -> Unit, onDismiss: () -> Unit) = ShellSheet(onDismiss, "HermesLibraryEmptyTrashSheet") {
    ShellSheetHeader(LibraryWords.emptyTrash, note = LibraryWords.emptyTrashAsk)
    ShellGroup { ShellActionRow(LibraryWords.deleteForGood, R.drawable.ic_action_trash, Modifier.testTag("HermesLibraryEmptyTrash"), destructive = true) { onDismiss(); onEmpty() } }
}

// ---------------------------------------------------------------- cover, icon and tags

/** Pictures of Unsplash that suit the top of a page. */
private val COVER_PICTURES = listOf(
    "1506744038136-46273834b3fb", "1448375240586-882707db888b", "1507525428034-b723cf961d3e", "1470071459604-3b5ec3a7fe05", "1503899036084-c55cdd92da26",
    "1618005182384-a83a8bd57fbe", "1579546929518-9e396f3cc809", "1541701494587-cb58502866ab", "1519501025264-65ba15a82390", "1506703719100-a0f3a48c0f86",
    "1495616811223-4d98c6e9c869", "1513694203232-719a280e022f", "1499750310107-5fef28a66643",
).map { "https://images.unsplash.com/photo-$it?q=80&w=" }

/** How a page looks and what it is filed under. Every choice is seen on the page at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LookSheet(item: LibraryItem, known: List<String>, onChange: ((LibraryItem) -> LibraryItem) -> Unit, onPhoneCover: () -> Unit, onDismiss: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ShellSheet(onDismiss, "HermesLibraryLookSheet") {
        ShellTextTabs(listOf(LibraryWords.cover, LibraryWords.icon, LibraryWords.tags), tab, { tab = it }, testTagPrefix = "HermesLibraryLookTab")
        when (tab) {
            0 -> {
                ShellGroup { ShellActionRow(LibraryWords.fromPhone, R.drawable.ic_action_image, Modifier.testTag("HermesLibraryCoverPhone"), onClick = onPhoneCover) }
                Row(Modifier.bleed(ShellPageMargin).horizontalScroll(rememberScrollState()).padding(horizontal = ShellPageMargin), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    COVER_COLORS.forEachIndexed { index, colors ->
                        CoverChoice(item.customCoverUri == null && item.coverGradientIndex == index + 1, "HermesLibraryCoverColor$index", { onChange { it.copy(customCoverUri = null, mediaUrl = null, coverGradientIndex = index + 1) } }) {
                            Box(Modifier.fillMaxSize().background(Brush.linearGradient(colors)))
                        }
                    }
                }
                Row(Modifier.bleed(ShellPageMargin).horizontalScroll(rememberScrollState()).padding(horizontal = ShellPageMargin), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    COVER_PICTURES.forEachIndexed { index, address ->
                        CoverChoice(item.customCoverUri == address + 1200, "HermesLibraryCoverPicture$index", { onChange { it.copy(customCoverUri = address + 1200, mediaUrl = null) } }) {
                            AsyncImage(address + 320, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)))
                        }
                    }
                }
                if (item.hasCover) ShellGroup { ShellActionRow(LibraryWords.noCover, R.drawable.ic_action_close, Modifier.testTag("HermesLibraryCoverNone")) { onChange { it.copy(customCoverUri = null, mediaUrl = null, coverGradientIndex = 0) } } }
            }
            1 -> {
                FlowRow(maxItemsInEachRow = 7) { PAGE_ICONS.forEach { (name, label, icon) -> IconChoice(item.iconEmoji == ICON_NAME + name, label, { onChange { it.copy(iconEmoji = ICON_NAME + name) } }) { Icon(painterResource(icon), contentDescription = label, tint = it, modifier = Modifier.size(22.dp)) } } }
                FlowRow(maxItemsInEachRow = 7) { PAGE_EMOJI.forEach { sign -> IconChoice(item.iconEmoji == sign, sign, { onChange { it.copy(iconEmoji = sign) } }) { Text(sign, style = MaterialTheme.typography.titleLarge) } } }
                if (item.hasOwnIcon) ShellGroup { ShellActionRow(LibraryWords.noIcon, R.drawable.ic_action_close, Modifier.testTag("HermesLibraryIconNone")) { onChange { it.copy(iconEmoji = "") } } }
            }
            else -> TagChoice(item.tags, known) { tags -> onChange { it.copy(tags = tags) } }
        }
    }
}

@Composable
private fun CoverChoice(chosen: Boolean, tag: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.width(112.dp).height(64.dp).then(if (chosen) Modifier.border(2.dp, chosenInk(), shape) else Modifier).clip(shape).clickable(onClick = onClick).testTag(tag)) { content() }
}

@Composable
private fun androidx.compose.foundation.layout.FlowRowScope.IconChoice(chosen: Boolean, label: String, onClick: () -> Unit, content: @Composable (androidx.compose.ui.graphics.Color) -> Unit) {
    Box(
        Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).then(if (chosen) Modifier.background(chosenInk().copy(alpha = 0.14f)) else Modifier).clickable(onClickLabel = label, onClick = onClick).testTag("HermesLibraryIcon_$label"),
        contentAlignment = Alignment.Center,
    ) { content(if (chosen) chosenInk() else MaterialTheme.colorScheme.onSurface) }
}
