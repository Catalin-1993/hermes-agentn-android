package com.mobilefork.hermesagent.ui.hub

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.occurrencesOf
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.ui.agents.AgentAvatar
import com.mobilefork.hermesagent.ui.chat.ChatConversationSummary
import com.mobilefork.hermesagent.ui.i18n.LocalHubStrings
import com.mobilefork.hermesagent.ui.shell.ShellAddMark
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellPageTitle
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowDividerInset
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSearchField
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSheetBody
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellTile
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.HermesTileColors
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.ModalBottomSheet
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import com.mobilefork.hermesagent.ui.theme.hermesPressScale
import java.text.Collator
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The apps worth pinning, when they are on the phone. */
internal val PinnableApps = listOf(
    "WhatsApp" to "com.whatsapp",
    "Instagram" to "com.instagram.android",
    "Facebook" to "com.facebook.katana",
    "Messenger" to "com.facebook.orca",
    "Telegram" to "org.telegram.messenger",
    "Gmail" to "com.google.android.gm",
    "YouTube" to "com.google.android.youtube",
    "TikTok" to "com.zhiliaoapp.musically",
    "X" to "com.twitter.android",
    "LinkedIn" to "com.linkedin.android",
    "Maps" to "com.google.android.apps.maps",
    "Chrome" to "com.android.chrome",
)

/** Opens another app by its package name; false when it is not installed. */
internal fun launchApp(context: Context, packageName: String): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    return runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}

/** Opens the store page of an app that is not installed. */
internal fun openStorePage(context: Context, packageName: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** One icon of the drawer: a page of Hermes, an agent, a pinned chat or an app on the phone. */
private data class DrawerEntry(
    val kind: ShortcutKind,
    val target: String,
    val label: String,
    val item: DockItem? = null,
    val agent: AgentProfile? = null,
) {
    val key: String get() = kind.key + ":" + target
}

/** The apps on the phone that show in its launcher, by name; read once per visit, off the main thread. */
private fun loadLauncherApps(context: Context): List<Pair<String, String>> {
    val pm = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val collator = Collator.getInstance(Locale.getDefault())
    return runCatching { pm.queryIntentActivities(launcher, 0) }.getOrDefault(emptyList())
        .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) null else info.loadLabel(pm).toString().trim() to pkg
        }
        .distinctBy { it.second }
        .sortedWith { a, b -> collator.compare(a.first, b.first) }
}

private val iconCache = LruCache<String, ImageBitmap>(96)

/** The app's own icon, read off the main thread and kept for the next visit. */
@Composable
private fun rememberAppBitmap(packageName: String): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState(initialValue = iconCache.get(packageName), packageName) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(144, 144).asImageBitmap() }
                    .getOrNull()
                    ?.also { iconCache.put(packageName, it) }
            }
        }
    }
    return bitmap
}

@Composable
private fun DrawerIcon(entry: DrawerEntry, size: Dp) {
    when (entry.kind) {
        ShortcutKind.Page -> entry.item?.let { ShellTile(it.iconRes, size, raised = true) }
        ShortcutKind.Agent -> entry.agent?.let {
            AgentAvatar(
                agent = it,
                size = size,
                modifier = Modifier.shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.22f)),
            )
        }
        ShortcutKind.Chat -> ShellTile(R.drawable.ic_tab_chat, size, raised = true)
        ShortcutKind.App -> AppIcon(LocalContext.current, entry.target, size)
    }
}

/**
 * The shortcuts page, laid out as a phone's app drawer: a search field, today's plan as a widget, the
 * icons the person pinned, then every page and agent of Hermes and every app on the phone, A to Z.
 * Holding a pinned icon starts editing: icons wiggle, a minus removes one and dragging reorders them.
 * Holding any other icon offers to pin it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShortcutsScreen(
    shortcuts: List<Shortcut>,
    templates: Map<LibraryTemplate, TemplateState>,
    agents: List<AgentProfile>,
    conversations: List<ChatConversationSummary>,
    events: List<CalendarEvent>,
    bottomClearance: Dp,
    onOpen: (Shortcut) -> Unit,
    onChange: (List<Shortcut>) -> Unit,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val words = LocalHubStrings.current
    val glass = LocalHermesGlassTokens.current
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val phoneApps by produceState(initialValue = emptyList<Pair<String, String>>(), context) {
        value = withContext(Dispatchers.IO) { loadLauncherApps(context) }
    }
    BackHandler(enabled = editing || query.isNotEmpty()) {
        if (editing) editing = false else query = ""
    }

    fun entryOf(shortcut: Shortcut): DrawerEntry? = when (shortcut.kind) {
        ShortcutKind.Page -> DockItem.fromKey(shortcut.target)?.takeIf { it.isAvailable(templates) }
            ?.let { DrawerEntry(ShortcutKind.Page, it.key, it.title(words), item = it) }
        ShortcutKind.Agent -> agents.firstOrNull { it.id == shortcut.target }
            ?.let { DrawerEntry(ShortcutKind.Agent, it.id, it.name, agent = it) }
        ShortcutKind.Chat -> DrawerEntry(
            ShortcutKind.Chat,
            shortcut.target,
            conversations.firstOrNull { it.id == shortcut.target }?.title?.ifBlank { shortcut.label } ?: shortcut.label,
        )
        ShortcutKind.App -> DrawerEntry(ShortcutKind.App, shortcut.target, shortcut.label)
    }
    val pinned = shortcuts.mapNotNull { s -> entryOf(s)?.let { s to it } }
    val hermes = DockItem.entries.filter { it != DockItem.Shortcuts && it.isAvailable(templates) }
        .map { DrawerEntry(ShortcutKind.Page, it.key, it.title(words), item = it) } +
        agents.map { DrawerEntry(ShortcutKind.Agent, it.id, it.name, agent = it) }
    val phone = phoneApps.map { (name, pkg) -> DrawerEntry(ShortcutKind.App, pkg, name) }
    val pinnedKeys = pinned.map { it.second.key }.toSet()
    val searching = query.isNotBlank()
    val results = if (searching) {
        val needle = query.trim()
        (hermes + pinned.map { it.second }.filter { it.kind == ShortcutKind.Chat } + phone)
            .distinctBy { it.key }
            .filter { it.label.contains(needle, ignoreCase = true) }
    } else emptyList()

    fun open(entry: DrawerEntry) = onOpen(Shortcut("", entry.kind, entry.target, entry.label))
    fun pin(entry: DrawerEntry) {
        if (entry.key !in pinnedKeys) onChange(shortcuts + Shortcut(UUID.randomUUID().toString(), entry.kind, entry.target, entry.label))
    }
    fun unpin(entry: DrawerEntry) = onChange(shortcuts.filterNot { it.kind == entry.kind && it.target == entry.target })

    // The icon being dragged in edit mode, and how far it has travelled.
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var cell by remember { mutableStateOf(IntSize.Zero) }
    val rowGapPx = with(LocalDensity.current) { DRAWER_ROW_GAP.toPx() }

    LazyVerticalGrid(
        columns = GridCells.Fixed(DRAWER_COLUMNS),
        modifier = modifier
            .fillMaxSize()
            .testTag("HermesShortcutsScreen"),
        contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, top = 8.dp, bottom = bottomClearance + 8.dp),
        verticalArrangement = Arrangement.spacedBy(DRAWER_ROW_GAP),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "title") {
            ShellPageTitle(title = words.shortcutsTitle) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShellRoundButton(
                        iconRes = if (editing) R.drawable.ic_ui_check else R.drawable.ic_ui_edit,
                        contentDescription = if (editing) words.shortcutsDone else words.shortcutsEdit,
                        onClick = { editing = !editing },
                        testTag = "HermesShortcutsEdit",
                    )
                    ShellRoundButton(
                        iconRes = R.drawable.ic_ui_plus,
                        contentDescription = words.shortcutsAdd,
                        onClick = { adding = true },
                        testTag = "HermesShortcutsAdd",
                    )
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
            ShellSearchField(query = query, onQuery = { query = it }, placeholder = words.shortcutsSearch, testTag = "HermesShortcutsSearch")
        }
        if (searching) {
            if (results.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                    Text(
                        text = words.shortcutsNoResults,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.mutedText,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            items(results, key = { "r-" + it.key }) { entry ->
                DrawerCell(
                    entry = entry,
                    pinned = entry.key in pinnedKeys,
                    onOpen = { open(entry) },
                    onPin = { pin(entry) },
                    onUnpin = { unpin(entry) },
                    modifier = Modifier.animateItem(),
                )
            }
            return@LazyVerticalGrid
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "today") {
            TodayWidget(events = events, onClick = onOpenCalendar)
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "pinnedHeader") {
            DrawerHeader(words.shortcutsPinned, hint = if (editing) words.shortcutsDragHint else null)
        }
        if (pinned.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "pinnedEmpty") {
                Text(
                    text = words.shortcutsEmpty,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.mutedText,
                    textAlign = TextAlign.Center,
                )
            }
        }
        itemsIndexed(pinned, key = { _, (s, _) -> "p-" + s.id }) { index, (shortcut, entry) ->
            val dragging = dragId == shortcut.id
            PinnedCell(
                shortcut = shortcut,
                entry = entry,
                index = index,
                editing = editing,
                dragging = dragging,
                dragOffset = if (dragging) dragOffset else Offset.Zero,
                onOpen = { onOpen(shortcut) },
                onStartEditing = { editing = true },
                onRemove = { onChange(shortcuts.filterNot { it.id == shortcut.id }) },
                onDragStart = { dragId = shortcut.id; dragOffset = Offset.Zero },
                onDrag = { dragOffset += it },
                onDragEnd = {
                    val w = cell.width.toFloat().coerceAtLeast(1f)
                    val h = (cell.height + rowGapPx).coerceAtLeast(1f)
                    val moved = (dragOffset.x / w).roundToInt() + (dragOffset.y / h).roundToInt() * DRAWER_COLUMNS
                    val to = (index + moved).coerceIn(0, pinned.lastIndex)
                    if (to != index) {
                        val from = shortcuts.indexOfFirst { it.id == shortcut.id }
                        val target = shortcuts.indexOfFirst { it.id == pinned[to].first.id }
                        if (from >= 0 && target >= 0) onChange(shortcuts.toMutableList().also { it.add(target, it.removeAt(from)) })
                    }
                    dragId = null
                    dragOffset = Offset.Zero
                },
                modifier = Modifier
                    .then(if (dragging) Modifier.zIndex(2f) else Modifier.animateItem())
                    .onSizeChanged { cell = it },
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "hermesHeader") {
            DrawerHeader(words.shortcutsHermes)
        }
        items(hermes, key = { "h-" + it.key }) { entry ->
            DrawerCell(entry, entry.key in pinnedKeys, onOpen = { open(entry) }, onPin = { pin(entry) }, onUnpin = { unpin(entry) })
        }
        if (phone.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "phoneHeader") {
                DrawerHeader(words.shortcutsPhone)
            }
            items(phone, key = { "a-" + it.key }) { entry ->
                DrawerCell(entry, entry.key in pinnedKeys, onOpen = { open(entry) }, onPin = { pin(entry) }, onUnpin = { unpin(entry) })
            }
        }
    }
    if (adding) {
        AddShortcutSheet(
            templates = templates,
            agents = agents,
            conversations = conversations,
            existing = shortcuts,
            onAdd = { onChange(shortcuts + it); adding = false },
            onDismiss = { adding = false },
        )
    }
}

private const val DRAWER_COLUMNS = 4
private val DRAWER_ROW_GAP = 18.dp
private val DRAWER_ICON = 58.dp

@Composable
private fun DrawerHeader(text: String, hint: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.labelMedium, color = LocalHermesGlassTokens.current.mutedText)
        }
    }
}

@Composable
private fun CellLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 15.sp),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** An icon of the drawer: a tap opens it, holding it offers to pin or unpin it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerCell(
    entry: DrawerEntry,
    pinned: Boolean,
    onOpen: () -> Unit,
    onPin: () -> Unit,
    onUnpin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val words = LocalHubStrings.current
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onOpen,
                    onLongClick = { menu = true },
                    onLongClickLabel = if (pinned) words.shortcutsUnpin else words.shortcutsPin,
                )
                .semantics { contentDescription = entry.label }
                .padding(vertical = 4.dp)
                .testTag("HermesDrawer-${entry.key}"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.hermesPressScale(interaction, pressedScale = 0.88f)) { DrawerIcon(entry, DRAWER_ICON) }
            CellLabel(entry.label)
        }
        DropdownMenu(
            expanded = menu,
            onDismissRequest = { menu = false },
            shape = RoundedCornerShape(18.dp),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            DropdownMenuItem(
                text = { Text(if (pinned) words.shortcutsUnpin else words.shortcutsPin) },
                leadingIcon = { Icon(painterResource(if (pinned) R.drawable.ic_ui_minus else R.drawable.ic_ui_plus), contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = { menu = false; if (pinned) onUnpin() else onPin() },
            )
            if (entry.kind == ShortcutKind.App) {
                DropdownMenuItem(
                    text = { Text(words.shortcutsAppInfo) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_action_cog), contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menu = false
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + entry.target))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
            }
        }
    }
}

/** A pinned icon. In edit mode it wiggles, wears a minus to remove it, and can be dragged to a new place. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinnedCell(
    shortcut: Shortcut,
    entry: DrawerEntry,
    index: Int,
    editing: Boolean,
    dragging: Boolean,
    dragOffset: Offset,
    onOpen: () -> Unit,
    onStartEditing: () -> Unit,
    onRemove: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val words = LocalHubStrings.current
    val interaction = remember { MutableInteractionSource() }
    val wiggle = rememberInfiniteTransition(label = "wiggle")
    val angle by wiggle.animateFloat(
        initialValue = -1.8f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 130 + (index % 3) * 14), RepeatMode.Reverse),
        label = "angle",
    )
    val lift by animateFloatAsState(if (dragging) 1.12f else 1f, label = "lift")
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .graphicsLayer {
                translationX = dragOffset.x
                translationY = dragOffset.y
                scaleX = lift
                scaleY = lift
                rotationZ = if (editing && !dragging) angle else 0f
            }
            .pointerInput(editing) {
                if (editing) {
                    detectDragGestures(
                        onDragStart = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onDragStart() },
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragEnd,
                        onDrag = { change, amount -> change.consume(); onDrag(amount) },
                    )
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = !editing,
                    role = Role.Button,
                    onClick = onOpen,
                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onStartEditing() },
                    onLongClickLabel = words.shortcutsEdit,
                )
                .semantics { contentDescription = entry.label }
                .padding(vertical = 4.dp)
                .testTag("HermesShortcut-${shortcut.id}"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.hermesPressScale(interaction, pressedScale = 0.88f)) { DrawerIcon(entry, DRAWER_ICON) }
            CellLabel(entry.label)
        }
        if (editing) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(x = -(DRAWER_ICON / 2) + 2.dp, y = (-2).dp)
                    .size(24.dp)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(if (LocalHermesGlassTokens.current.lightCanvas) MaterialTheme.colorScheme.surface else Color(0xFF4A4E57))
                    .clickable(role = Role.Button, onClick = onRemove)
                    .semantics { contentDescription = words.remove + " " + entry.label }
                    .testTag("HermesShortcutRemove-${shortcut.id}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_ui_minus), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(13.dp))
            }
        }
    }
}

/** Today's plan as a home-screen widget: the date large on the left, the next events beside it. */
@Composable
private fun TodayWidget(events: List<CalendarEvent>, onClick: () -> Unit) {
    val words = LocalHubStrings.current
    val glass = LocalHermesGlassTokens.current
    val now = remember { Date() }
    val today = remember { LocalDate.now() }
    val weekday = remember { SimpleDateFormat("EEEE", Locale.getDefault()).format(now) }
    val day = remember { SimpleDateFormat("d", Locale.getDefault()).format(now) }
    val upcoming = remember(events, today) {
        // What is already over makes room for what comes.
        val clock = LocalDateTime.now()
        occurrencesOf(events, today, today).map { it.event }.filter { it.allDay || it.end > clock }.take(3)
    }
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .hermesGlassSurface(shape, shadowRadius = 14.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("HermesShortcutsToday"),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.width(76.dp)) {
            Text(
                text = weekday.uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
                color = HermesTileColors.red,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = day,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Light),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (upcoming.isEmpty()) {
                Text(words.shortcutsToday, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(words.shortcutsNoEvents, style = MaterialTheme.typography.bodySmall, color = glass.mutedText, maxLines = 2)
            }
            upcoming.forEach { event ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.width(3.dp).height(30.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary))
                    Column(Modifier.weight(1f)) {
                        Text(event.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(event.clock(words.shortcutsAllDay), style = MaterialTheme.typography.labelSmall, color = glass.mutedText, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** The app's own icon from the phone, or a plain mark when it cannot be read. */
@Composable
internal fun AppIcon(context: Context, packageName: String, size: Dp) {
    val bitmap = rememberAppBitmap(packageName)
    if (bitmap != null) {
        Image(bitmap = bitmap, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Box(
            modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(LocalHermesGlassTokens.current.accentContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_tab_apps), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size / 2))
        }
    }
}

@Composable
private fun AddShortcutSheet(
    templates: Map<LibraryTemplate, TemplateState>,
    agents: List<AgentProfile>,
    conversations: List<ChatConversationSummary>,
    existing: List<Shortcut>,
    onAdd: (Shortcut) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        AddShortcutContent(templates, agents, conversations, existing, onAdd)
    }
}

/** What the sheet shows; apart from the sheet so it can be drawn and tested on its own. */
@Composable
internal fun AddShortcutContent(
    templates: Map<LibraryTemplate, TemplateState>,
    agents: List<AgentProfile>,
    conversations: List<ChatConversationSummary>,
    existing: List<Shortcut>,
    onAdd: (Shortcut) -> Unit,
) {
    val words = LocalHubStrings.current
    val context = LocalContext.current
    val installed = remember { PinnableApps.filter { (_, pkg) -> context.packageManager.getLaunchIntentForPackage(pkg) != null } }
    val pinned = existing.mapTo(HashSet()) { it.kind to it.target }
    fun pick(kind: ShortcutKind, target: String, label: String) = onAdd(Shortcut(UUID.randomUUID().toString(), kind, target, label))
    ShellSheetBody("HermesShortcutSheet") {
        ShellSheetHeader(words.shortcutsAdd)
        ShellSectionLabel(words.shortcutsPages)
        ShellGroupCard {
            DockItem.entries.filter { it != DockItem.Shortcuts && it.isAvailable(templates) }.forEachIndexed { index, item ->
                PickRow(item.title(words), "HermesShortcutPick-${item.key}", index == 0, ShortcutKind.Page to item.key in pinned, { ShellRowIcon(item.iconRes) }) {
                    pick(ShortcutKind.Page, item.key, "")
                }
            }
        }
        ShellSectionLabel(words.shortcutsAgents)
        ShellGroupCard {
            agents.forEachIndexed { index, agent ->
                PickRow(agent.name, "HermesShortcutPickAgent-${agent.id}", index == 0, ShortcutKind.Agent to agent.id in pinned, { AgentAvatar(agent = agent, size = 28.dp) }) {
                    pick(ShortcutKind.Agent, agent.id, agent.name)
                }
            }
        }
        val chats = conversations.filterNot { it.isGroup }.take(8)
        if (chats.isNotEmpty()) {
            ShellSectionLabel(words.shortcutsChats)
            ShellGroupCard {
                chats.forEachIndexed { index, chat ->
                    val title = chat.title.ifBlank { chat.preview }.ifBlank { words.dockChat }
                    PickRow(title, "HermesShortcutPickChat-${chat.id}", index == 0, ShortcutKind.Chat to chat.id in pinned, { ShellRowIcon(R.drawable.ic_tab_chat) }) {
                        pick(ShortcutKind.Chat, chat.id, title)
                    }
                }
            }
        }
        ShellSectionLabel(words.shortcutsApps)
        ShellGroupCard {
            if (installed.isEmpty()) ShellListRow(title = words.shortcutsNoApps, leading = { ShellRowIcon(R.drawable.ic_tab_apps) })
            installed.forEachIndexed { index, (name, pkg) ->
                PickRow(name, "HermesShortcutPickApp-$pkg", index == 0, ShortcutKind.App to pkg in pinned, { AppIcon(context, pkg, 28.dp) }) {
                    pick(ShortcutKind.App, pkg, name)
                }
            }
        }
    }
}

@Composable
private fun PickRow(title: String, tag: String, first: Boolean, done: Boolean, leading: @Composable () -> Unit, onClick: () -> Unit) {
    val words = LocalHubStrings.current
    if (!first) ShellRowDivider(startInset = ShellRowDividerInset)
    ShellListRow(
        title = title,
        subtitle = if (done) words.shortcutsAlready else "",
        modifier = Modifier.testTag(tag),
        onClick = if (done) null else onClick,
        leading = leading,
        trailing = { ShellAddMark(done) },
    )
}
