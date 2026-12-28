package com.mobilefork.hermesagent.ui.library

import android.graphics.Bitmap
import android.view.ViewGroup
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.library.DocumentText
import com.mobilefork.hermesagent.library.LibraryFiles
import com.mobilefork.hermesagent.library.PageMarkdown
import com.mobilefork.hermesagent.library.PdfPages
import com.mobilefork.hermesagent.library.Shelf
import com.mobilefork.hermesagent.library.file
import com.mobilefork.hermesagent.library.shelf
import com.mobilefork.hermesagent.ui.shell.ShellBottomClearance
import com.mobilefork.hermesagent.ui.shell.ShellEmptyState
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A file of the library, open: its pages, picture, film or words, as they are in the file. */
@Composable
internal fun FileScreen(
    item: LibraryItem,
    /** The pictures of the shelf it is on; a swipe goes to the next one. */
    pictures: List<LibraryItem>,
    onShown: (String) -> Unit,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    say: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bottom = ShellBottomClearance + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 64.dp
    Column(modifier.fillMaxSize().statusBarsPadding().testTag("HermesLibraryFile")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = ShellPageMargin, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ShellRoundButton(R.drawable.ic_ui_back, LibraryWords.back, onBack, testTag = "HermesPageBack")
            Column(Modifier.weight(1f)) {
                Text(item.title.ifBlank { LibraryWords.untitled }, Modifier.testTag("HermesLibraryFileName"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text((listOf(LibraryWords.fileLine(item)) + item.tags.map { "#$it" }).joinToString("  "), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ShellRoundButton(R.drawable.ic_ui_more_horiz, LibraryWords.more, onMenu, testTag = "HermesPageMenu")
        }
        val openElsewhere = {
            val address = item.mediaUrl.orEmpty()
            if (if (item.file() == null && address.isNotBlank()) !openAddress(context, address) else !LibraryFiles.openElsewhere(context, item)) say(LibraryWords.noApp)
        }
        val file = remember(item.filePath) { item.file() }
        when {
            item.shelf == Shelf.Images && (file != null || !item.mediaUrl.isNullOrBlank()) -> PicturePages(item, pictures.ifEmpty { listOf(item) }, onShown, Modifier.padding(bottom = ShellBottomClearance))
            file == null -> Unreadable(item, if (item.mediaUrl.isNullOrBlank()) LibraryWords.fileGone else item.mediaUrl.orEmpty(), openElsewhere.takeIf { !item.mediaUrl.isNullOrBlank() })
            item.shelf == Shelf.Videos -> Film(file)
            file.extension.lowercase() == "pdf" -> PdfView(file, bottom) { Unreadable(item, "", openElsewhere) }
            else -> Words(item, file, bottom) { Unreadable(item, "", openElsewhere) }
        }
    }
}

@Composable
private fun Unreadable(item: LibraryItem, note: String, onOpen: (() -> Unit)?) = ShellEmptyState(
    fileIcon(item), item.originalFileName.ifBlank { item.title }, Modifier.padding(top = 60.dp).testTag("HermesLibraryUnreadable"), note = note,
    action = onOpen?.let { { ShellMainButton(LibraryWords.openElsewhere, Modifier.testTag("HermesLibraryOpenFile"), onClick = it) } },
)

// ------------------------------------------------------------------------------- words

/** What a document says: a page, a table or plain text, or null while it is being read. */
private class FileWords(val blocks: List<NotionBlock>, val text: String, val code: Boolean)

@Composable
private fun Words(item: LibraryItem, file: File, bottom: androidx.compose.ui.unit.Dp, otherwise: @Composable () -> Unit) {
    val context = LocalContext.current
    val words by produceState<FileWords?>(null, file.path, file.lastModified()) { value = withContext(Dispatchers.IO) { read(file, item.mimeType) } }
    val read = words ?: return
    if (read.blocks.isEmpty() && read.text.isBlank()) return otherwise()
    SelectionContainer {
        if (read.blocks.isNotEmpty()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ShellPageMargin + 8.dp).padding(top = 8.dp, bottom = bottom).testTag("HermesLibraryWords")) {
                ReadingBlocks(read.blocks, BlockActions(onLink = { openAddress(context, it) }))
            }
        } else {
            // A long text is laid out only where it is looked at.
            val parts = remember(read.text) { read.text.split('\n') }
            LazyColumn(Modifier.fillMaxSize().testTag("HermesLibraryWords"), contentPadding = PaddingValues(start = ShellPageMargin + 8.dp, end = ShellPageMargin + 8.dp, top = 8.dp, bottom = bottom)) {
                items(parts.size) { Text(parts[it], style = if (read.code) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}

private const val SHOWN_ROWS = 300

private fun read(file: File, mime: String): FileWords {
    val kind = file.extension.lowercase()
    DocumentText.table(file)?.let { rows ->
        val width = rows.maxOf { it.size }.coerceAtMost(30)
        return FileWords(listOf(NotionBlock(type = NotionBlockType.TABLE, tableRows = rows.take(SHOWN_ROWS).map { row -> List(width) { row.getOrElse(it) { "" } } })), "", false)
    }
    val text = DocumentText.of(file, mime)
    return if (kind == "md" || kind == "markdown") FileWords(PageMarkdown.read(text), text, false)
    else FileWords(emptyList(), text, code = kind !in setOf("txt", "docx", "odt", "pptx", "log", "srt", "vtt"))
}

// --------------------------------------------------------------------------------- PDF

@Composable
private fun PdfView(file: File, bottom: androidx.compose.ui.unit.Dp, otherwise: @Composable () -> Unit) {
    // Null while it opens; a file no reader can open says so.
    val opened by produceState<Result<PdfPages>?>(null, file.path) { value = withContext(Dispatchers.IO) { runCatching { PdfPages(file) } } }
    val pages = (opened ?: return).getOrNull() ?: return otherwise()
    DisposableEffect(pages) { onDispose { Thread { runCatching { pages.close() } }.start() } }
    val turn = remember(pages) { Mutex() }
    var zoom by remember { mutableFloatStateOf(1f) }
    val sideways = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize().testTag("HermesLibraryPdf")) {
        val width = maxWidth - ShellPageMargin * 2
        Box(
            Modifier.fillMaxSize().pointerInput(pages) { pinch { by -> zoom = (zoom * by).coerceIn(1f, 4f) } }
                .pointerInput(pages) { detectTapGestures(onDoubleTap = { zoom = if (zoom > 1.2f) 1f else 2f }) }
                .horizontalScroll(sideways, enabled = zoom > 1f),
        ) {
            LazyColumn(Modifier.width(width * zoom + ShellPageMargin * 2).fillMaxHeight(), contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, top = 4.dp, bottom = bottom), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(pages.count) { index -> PdfPage(pages, turn, index, zoom) }
            }
        }
    }
}

@Composable
private fun PdfPage(pages: PdfPages, turn: Mutex, index: Int, zoom: Float) {
    // Every page first takes the room it needs, so that nothing jumps while they are drawn.
    val shape by produceState(1.414f, pages, index) { value = withContext(Dispatchers.IO) { turn.withLock { runCatching { pages.shape(index) }.getOrDefault(1.414f) } } }
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f / shape).clip(RoundedCornerShape(6.dp)).background(Color.White)) {
        val wanted = with(LocalDensity.current) { (maxWidth / zoom).toPx() } * if (zoom > 1.5f) 2f else 1f
        val drawn by produceState<Bitmap?>(null, pages, index, wanted.toInt()) {
            withContext(Dispatchers.IO) { turn.withLock { runCatching { pages.draw(index, wanted.toInt().coerceIn(200, 2600)) }.getOrNull() } }?.let { value = it }
        }
        drawn?.let { Image(it.asImageBitmap(), contentDescription = "${index + 1}", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth()) }
    }
}

/** Two fingers spread or close; one finger is left to whatever scrolls. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.pinch(onZoom: (Float) -> Unit) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.changes.count { it.pressed } >= 2) {
            val by = event.calculateZoom()
            if (by != 1f) onZoom(by)
            event.changes.forEach { if (it.positionChanged()) it.consume() }
        }
    } while (event.changes.any { it.pressed })
}

// ---------------------------------------------------------------------------- pictures

@Composable
private fun PicturePages(item: LibraryItem, pictures: List<LibraryItem>, onShown: (String) -> Unit, modifier: Modifier) {
    val pager = rememberPagerState(initialPage = pictures.indexOfFirst { it.id == item.id }.coerceAtLeast(0)) { pictures.size }
    LaunchedEffect(pager.settledPage) { pictures.getOrNull(pager.settledPage)?.let { onShown(it.id) } }
    HorizontalPager(pager, modifier.fillMaxSize().testTag("HermesLibraryPicture"), key = { pictures.getOrNull(it)?.id ?: it }) { index ->
        val picture = pictures[index]
        Zoomable { AsyncImage(picture.file() ?: pictureFrom(picture.mediaUrl.orEmpty()), contentDescription = picture.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
    }
}

/** Pinched or tapped twice it grows; while it is larger than the screen one finger moves it. */
@Composable
internal fun Zoomable(modifier: Modifier = Modifier, onTap: (() -> Unit)? = null, content: @Composable () -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var place by remember { mutableStateOf(Offset.Zero) }
    fun held(next: Offset, size: IntSize) = Offset(next.x.coerceIn(-size.width * (zoom - 1) / 2, size.width * (zoom - 1) / 2), next.y.coerceIn(-size.height * (zoom - 1) / 2, size.height * (zoom - 1) / 2))
    Box(
        modifier.fillMaxSize().clipToBounds()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (zoom > 1f || event.changes.count { it.pressed } >= 2) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                            place = held(place + event.calculatePan(), size)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTap?.invoke() }, onDoubleTap = { at ->
                    if (zoom > 1f) { zoom = 1f; place = Offset.Zero } else {
                        zoom = 2.5f
                        place = held(Offset(size.width / 2f - at.x, size.height / 2f - at.y) * (zoom - 1), size)
                    }
                })
            }
            .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = place.x; translationY = place.y },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A picture of a page over the whole screen; a touch closes it. */
@Composable
internal fun PictureViewer(address: String, onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("HermesPictureViewer")) {
        Zoomable(onTap = onDismiss) { AsyncImage(pictureFrom(address), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
    }
}

// ------------------------------------------------------------------------------- films

@Composable
private fun Film(file: File) {
    Box(Modifier.fillMaxSize().padding(bottom = ShellBottomClearance + 24.dp), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                VideoView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    val controls = MediaController(context)
                    controls.setAnchorView(this)
                    setMediaController(controls)
                    setVideoPath(file.path)
                    // It shows its first picture and waits to be started.
                    setOnPreparedListener { seekTo(1); controls.show(0) }
                }
            },
            onRelease = { it.stopPlayback() },
            modifier = Modifier.fillMaxWidth().testTag("HermesLibraryFilm"),
        )
    }
}
