package com.mobilefork.hermesagent.ui.library

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.LibraryItem
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.library.LibraryFind
import com.mobilefork.hermesagent.library.TrashedItem
import com.mobilefork.hermesagent.library.edited
import com.mobilefork.hermesagent.library.file
import com.mobilefork.hermesagent.library.isNote
import com.mobilefork.hermesagent.library.starred
import com.mobilefork.hermesagent.ui.calendar.LocalTwentyFourHours
import com.mobilefork.hermesagent.ui.shell.ShellEmptyState
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRowBleed
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val RowEdge = ShellPageMargin - ShellRowBleed

/** One page of the tree of pages, as deep as it lies. */
private class Branch(val item: LibraryItem, val depth: Int, val inside: Boolean, val open: Boolean)

private fun branches(items: List<LibraryItem>, open: Set<String>, sort: LibrarySort): List<Branch> {
    val ids = items.map { it.id }.toSet()
    val inside = items.filter { it.parentId in ids }.groupBy { it.parentId }
    val out = ArrayList<Branch>()
    fun walk(level: List<LibraryItem>, depth: Int, above: Set<String>) {
        level.sortedAs(sort).forEach { item ->
            // Two pages that lie in each other would go round for ever.
            if (item.id in above) return@forEach
            val children = inside[item.id].orEmpty()
            out += Branch(item, depth, children.isNotEmpty(), item.id in open)
            if (item.id in open) walk(children, depth + 1, above + item.id)
        }
    }
    walk(items.filter { it.parentId == null || it.parentId !in ids }, 0, emptySet())
    return out
}

/** What scrolls sideways goes on to the edges of the screen, past the margin its list has. */
private fun Modifier.toTheEdges() = layout { measurable, limits ->
    val more = RowEdge.roundToPx()
    val row = measurable.measure(limits.copy(minWidth = 0, maxWidth = limits.maxWidth + 2 * more))
    layout(limits.maxWidth, row.height) { row.place(-more, 0) }
}

/** The pages: those written in lately, the favorites, and all of them in their places. */
@Composable
internal fun NotesShelf(
    notes: List<LibraryItem>, tag: String, sort: LibrarySort, bottom: PaddingValues,
    onOpen: (LibraryItem) -> Unit, onMenu: (LibraryItem) -> Unit, onNew: () -> Unit, templates: @Composable () -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val shown = remember(notes, open, sort) { branches(notes, open.toSet(), sort) }
    LazyColumn(Modifier.fillMaxSize().testTag("HermesLibraryNotes"), contentPadding = PaddingValues(start = RowEdge, end = RowEdge, bottom = bottom.calculateBottomPadding())) {
        if (tag.isNotBlank()) {
            items(notes.sortedAs(sort), key = { it.id }) { PageRow(it, onOpen, onMenu, Modifier.animateItem()) }
            return@LazyColumn
        }
        if (notes.isEmpty()) {
            item("~empty") {
                ShellEmptyState(R.drawable.ic_tab_note, LibraryWords.noPages, note = LibraryWords.noPagesNote) { ShellMainButton(LibraryWords.newPage, Modifier.testTag("HermesLibraryFirstPage"), onClick = onNew) }
            }
        } else {
            val recent = notes.sortedByDescending { it.edited }.take(RECENTS)
            if (notes.size > 3) item("~recent") {
                Label(LibraryWords.recents)
                LazyRow(contentPadding = PaddingValues(horizontal = RowEdge + ShellRowBleed), horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.toTheEdges().padding(top = 6.dp, bottom = 8.dp)) {
                    items(recent, key = { it.id }) { RecentPage(it, onOpen, onMenu, Modifier.animateItem()) }
                }
            }
            val favorites = notes.filter { it.starred }.sortedAs(sort)
            if (favorites.isNotEmpty()) {
                item("~favorites") { Label(LibraryWords.favorites) }
                items(favorites, key = { "star-" + it.id }) { PageRow(it, onOpen, onMenu, Modifier.animateItem()) }
            }
            item("~pages") { Label(LibraryWords.pages) }
            items(shown, key = { it.item.id }) { branch ->
                PageRow(branch.item, onOpen, onMenu, Modifier.animateItem().padding(start = 24.dp * branch.depth), fold = if (!branch.inside) null else ({
                    IconButton(onClick = { open = if (branch.open) open - branch.item.id else open + branch.item.id }, modifier = Modifier.testTag("HermesLibraryFold")) {
                        Icon(painterResource(R.drawable.ic_ui_chevron_right), contentDescription = if (branch.open) LibraryWords.shut else LibraryWords.open, tint = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.size(18.dp).rotate(if (branch.open) 90f else 0f))
                    }
                }))
            }
        }
        item("~templates") { Box(Modifier.padding(horizontal = ShellRowBleed).padding(top = 14.dp)) { templates() } }
    }
}

private const val RECENTS = 8

@Composable
private fun Label(text: String) = ShellSectionLabel(text, Modifier.padding(start = ShellRowBleed))

@Composable
private fun PageRow(item: LibraryItem, onOpen: (LibraryItem) -> Unit, onMenu: (LibraryItem) -> Unit, modifier: Modifier = Modifier, note: String = "", fold: (@Composable () -> Unit)? = null) = ShellListRow(
    title = item.title.ifBlank { LibraryWords.untitled },
    subtitle = note,
    titleLines = 1,
    modifier = modifier.testTag("HermesLibraryRow"),
    onClick = { onOpen(item) },
    onLongClick = { onMenu(item) },
    contentPadding = PaddingValues(start = ShellRowBleed + 4.dp, end = 4.dp),
    leading = { ItemIcon(item) },
    trailing = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            fold?.invoke()
            RowMenu(item, onMenu)
        }
    },
)

@Composable
private fun RowMenu(item: LibraryItem, onMenu: (LibraryItem) -> Unit) = IconButton(onClick = { onMenu(item) }, modifier = Modifier.testTag("HermesLibraryRowMenu")) {
    Icon(painterResource(R.drawable.ic_ui_more_horiz), contentDescription = LibraryWords.more, tint = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.size(20.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentPage(item: LibraryItem, onOpen: (LibraryItem) -> Unit, onMenu: (LibraryItem) -> Unit, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    Column(
        modifier.width(144.dp).height(132.dp).clip(RoundedCornerShape(18.dp)).background(ink.copy(alpha = 0.05f))
            .combinedClickable(onLongClickLabel = LibraryWords.more, onLongClick = { onMenu(item) }) { onOpen(item) }.testTag("HermesLibraryRecent"),
    ) {
        if (item.hasCover) PageCover(item, Modifier.fillMaxWidth().height(40.dp))
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (!item.hasCover) PageIcon(item.iconEmoji, size = 22.dp)
            Spacer(Modifier.weight(1f))
            Text(item.title.ifBlank { LibraryWords.untitled }, style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(LibraryWords.day(item.edited), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1)
        }
    }
}

@Composable
internal fun DocumentsShelf(files: List<LibraryItem>, sort: LibrarySort, bottom: PaddingValues, onOpen: (LibraryItem) -> Unit, onMenu: (LibraryItem) -> Unit, onAdd: () -> Unit) {
    if (files.isEmpty()) return ShellEmptyState(R.drawable.ic_action_file, LibraryWords.noDocuments, note = LibraryWords.noDocumentsNote) { ShellMainButton(LibraryWords.addFile, Modifier.testTag("HermesLibraryFirstFile"), onClick = onAdd) }
    LazyColumn(Modifier.fillMaxSize().testTag("HermesLibraryDocuments"), contentPadding = PaddingValues(start = RowEdge, end = RowEdge, top = 6.dp, bottom = bottom.calculateBottomPadding())) {
        items(files.sortedAs(sort), key = { it.id }) { item ->
            PageRow(item, onOpen, onMenu, Modifier.animateItem(), note = LibraryWords.fileLine(item))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ImagesShelf(files: List<LibraryItem>, sort: LibrarySort, bottom: PaddingValues, onOpen: (LibraryItem) -> Unit, onMenu: (LibraryItem) -> Unit, onAdd: () -> Unit) {
    if (files.isEmpty()) return ShellEmptyState(R.drawable.ic_action_image, LibraryWords.noImages) { ShellMainButton(LibraryWords.addFile, Modifier.testTag("HermesLibraryFirstFile"), onClick = onAdd) }
    LazyVerticalGrid(
        GridCells.Adaptive(108.dp), Modifier.fillMaxSize().testTag("HermesLibraryImages"), contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, top = 8.dp, bottom = bottom.calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(files.sortedAs(sort), key = { it.id }) { item ->
            AsyncImage(
                item.file() ?: pictureFrom(item.mediaUrl.orEmpty()), contentDescription = item.title, contentScale = ContentScale.Crop,
                modifier = Modifier.animateItem().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    .combinedClickable(onLongClickLabel = LibraryWords.more, onLongClick = { onMenu(item) }) { onOpen(item) }.testTag("HermesLibraryImage"),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideosShelf(files: List<LibraryItem>, sort: LibrarySort, bottom: PaddingValues, onOpen: (LibraryItem) -> Unit, onMenu: (LibraryItem) -> Unit, onAdd: () -> Unit) {
    if (files.isEmpty()) return ShellEmptyState(R.drawable.ic_topic_video, LibraryWords.noVideos) { ShellMainButton(LibraryWords.addFile, Modifier.testTag("HermesLibraryFirstFile"), onClick = onAdd) }
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), Modifier.fillMaxSize().testTag("HermesLibraryVideos"), contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, top = 8.dp, bottom = bottom.calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(files.sortedAs(sort), key = { it.id }) { item ->
            Column(Modifier.animateItem().clip(RoundedCornerShape(14.dp)).combinedClickable(onLongClickLabel = LibraryWords.more, onLongClick = { onMenu(item) }) { onOpen(item) }.testTag("HermesLibraryVideo")) {
                val film by produceState<Film?>(null, item.filePath) { value = withContext(Dispatchers.IO) { item.file()?.let { firstPicture(it.path) } } }
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                    film?.picture?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    Box(Modifier.size(38.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_page_play), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                }
                Text(item.title, Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(film?.length ?: LibraryWords.fileLine(item), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1)
            }
        }
    }
}

private class Film(val picture: Bitmap?, val length: String?)

private fun firstPicture(path: String): Film {
    val reader = MediaMetadataRetriever()
    return try {
        reader.setDataSource(path)
        val seconds = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.div(1000)
        Film(reader.getFrameAtTime(0)?.let { Bitmap.createScaledBitmap(it, 480, 480 * it.height / it.width.coerceAtLeast(1), true) }, seconds?.let { "%d:%02d".format(java.util.Locale.ROOT, it / 60, it % 60) })
    } catch (_: Exception) {
        Film(null, null)
    } finally {
        runCatching { reader.release() }
    }
}

/** What was deleted; each page stands for those that went with it. */
@Composable
internal fun TrashShelf(trash: List<TrashedItem>, bottom: PaddingValues, onOpen: (TrashedItem) -> Unit) {
    val heads = trash.filter { it.item.id == it.group }
    if (heads.isEmpty()) return ShellEmptyState(R.drawable.ic_action_trash, LibraryWords.trashEmpty, note = LibraryWords.trashNote)
    LazyColumn(Modifier.fillMaxSize().testTag("HermesLibraryTrash"), contentPadding = PaddingValues(start = RowEdge, end = RowEdge, top = 6.dp, bottom = bottom.calculateBottomPadding())) {
        item("~note") { Text(LibraryWords.trashNote, Modifier.padding(horizontal = ShellRowBleed + 4.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText) }
        items(heads, key = { it.item.id }) { trashed ->
            ShellListRow(
                trashed.item.title.ifBlank { LibraryWords.untitled }, Modifier.animateItem().testTag("HermesLibraryTrashed"), titleLines = 1,
                subtitle = listOfNotNull(LibraryWords.daysLeft(trashed.deletedAt), (trash.count { it.group == trashed.group } - 1).takeIf { it > 0 }?.let(LibraryWords::inside)).joinToString(" · "),
                onClick = { onOpen(trashed) }, leading = { ItemIcon(trashed.item) },
            )
        }
    }
}

@Composable
internal fun FoundShelf(query: String, found: List<LibraryFind>, bottom: PaddingValues, onOpen: (LibraryItem) -> Unit, onMenu: (LibraryItem) -> Unit) {
    if (query.isBlank() || found.isEmpty()) return ShellEmptyState(R.drawable.ic_ui_search, if (query.isBlank()) LibraryWords.searchHint else LibraryWords.nothingFound)
    LazyColumn(Modifier.fillMaxSize().testTag("HermesLibraryFound"), contentPadding = PaddingValues(start = RowEdge, end = RowEdge, bottom = bottom.calculateBottomPadding())) {
        items(found, key = { it.item.id }) { (item, around) -> PageRow(item, onOpen, onMenu, Modifier.animateItem().padding(vertical = 2.dp), note = around.ifBlank { if (item.isNote) LibraryWords.time(item.edited, LocalTwentyFourHours.current) else LibraryWords.fileLine(item) }) }
    }
}
