package com.mobilefork.hermesagent.ui.brain

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.library.edited
import com.mobilefork.hermesagent.library.isNote
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.OnboardingStore
import com.mobilefork.hermesagent.ui.agents.AgentAvatar
import com.mobilefork.hermesagent.ui.chat.ChatConversationSummary
import com.mobilefork.hermesagent.ui.chat.ChatViewModel
import com.mobilefork.hermesagent.ui.chat.ConversationActions
import com.mobilefork.hermesagent.ui.chat.ConversationMenu
import com.mobilefork.hermesagent.ui.chat.ConversationTopic
import com.mobilefork.hermesagent.ui.chat.MenuRow
import com.mobilefork.hermesagent.ui.chat.conversationTopic
import com.mobilefork.hermesagent.ui.chat.plainWords
import com.mobilefork.hermesagent.ui.hub.DockItem
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalConversationStrings
import com.mobilefork.hermesagent.ui.i18n.LocalHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRowBleed
import com.mobilefork.hermesagent.ui.shell.ShellRowDividerInset
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellRowIconSize
import com.mobilefork.hermesagent.ui.shell.ShellRowRadius
import com.mobilefork.hermesagent.ui.shell.bleed
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.HermesEasing
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.chosenInk
import com.mobilefork.hermesagent.ui.theme.hermesFadingEdge
import com.mobilefork.hermesagent.ui.theme.sheetCanvas

private val DrawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)

/** How many of the library's newest pages its row unfolds to. */
private const val LATEST_PAGES = 4

/** The side menu: the app's pages, the conversations under them, and at its foot a new chat and the settings. */
@Composable
internal fun BrainDrawer(
    /** Whether it is on screen, or on its way there: what the person changed elsewhere is read again then. */
    open: Boolean,
    chatViewModel: ChatViewModel,
    conversationActions: ConversationActions,
    brainViewModel: BrainViewModel,
    onOpenPage: (BrainPage, itemId: String?) -> Unit,
    onOpenAutomations: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    val shell = LocalShellStrings.current
    val hub = LocalHubStrings.current
    val words = LocalConversationStrings.current
    val chat by chatViewModel.uiState.collectAsState()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var chatsOpen by rememberSaveable { mutableStateOf(true) }
    var byName by rememberSaveable { mutableStateOf(false) }
    val shown = remember(chat.conversationSummaries, query, byName) { drawerConversations(chat.conversationSummaries, query, byName) }
    val search = { on: Boolean ->
        searching = on
        query = ""
    }
    // It opens on its pages every time, and back leaves the search before it leaves the menu.
    LaunchedEffect(open) { if (!open) search(false) }
    if (open) BackHandler { if (searching) search(false) else onClose() }

    Column(
        Modifier
            .widthIn(max = 400.dp)
            .fillMaxWidth(0.88f)
            .fillMaxHeight()
            .clip(DrawerShape)
            .background(sheetCanvas())
            // On a dark theme the menu and the page behind it are nearly one black: the edge between them is drawn.
            .border(0.8.dp, Brush.horizontalGradient(0.8f to Color.Transparent, 1f to MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)), DrawerShape)
            .testTag("nav_drawer")
            .statusBarsPadding()
            .imePadding(),
    ) {
        DrawerTitle(shell.agentName, searching, query, { query = it }, onSearch = { search(!searching) })
        LazyColumn(
            modifier = Modifier.weight(1f).hermesFadingEdge(),
            contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, top = 12.dp, bottom = 28.dp),
        ) {
            if (!searching) {
                item(key = "pages") { Box(Modifier.animateItem()) { DrawerPages(brainViewModel, onOpenPage, onOpenAutomations) } }
                item(key = "chats") {
                    Box(Modifier.animateItem()) { ConversationsHeader(hub.dockConversations, chatsOpen, { chatsOpen = !chatsOpen }, byName, { byName = it }) }
                }
            }
            if (chatsOpen || searching) {
                if (shown.isEmpty()) {
                    item(key = "none") {
                        Text(
                            if (query.isBlank()) shell.historyEmpty else words.searchNothing,
                            Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalHermesGlassTokens.current.mutedText,
                        )
                    }
                }
                items(shown, key = { it.id }) { summary ->
                    ConversationRow(
                        summary = summary,
                        current = summary.id == chat.activeConversationId,
                        onOpen = { onOpenConversation(summary.id) },
                        actions = conversationActions,
                    )
                }
            }
        }
        DrawerFoot(open, onOpenSettings, onNewChat)
    }
}

/** The menu's name, or in its place the words the conversations are searched by: nothing under it moves for a field. */
@Composable
private fun DrawerTitle(title: String, searching: Boolean, query: String, onQuery: (String) -> Unit, onSearch: () -> Unit) {
    val words = LocalConversationStrings.current
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().padding(start = ShellPageMargin + 4.dp, end = ShellPageMargin - 8.dp, top = 10.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            searching,
            Modifier.weight(1f),
            transitionSpec = {
                val side = if (targetState) 1 else -1
                (fadeIn(tween(200, delayMillis = 60)) + slideInHorizontally(tween(260, easing = HermesEasing)) { side * it / 10 }) togetherWith fadeOut(tween(110)) using SizeTransform(clip = false)
            },
            contentAlignment = Alignment.CenterStart,
            label = "drawerTitle",
        ) { asked ->
            if (!asked) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                val style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("drawer_search_input"),
                    singleLine = true,
                    textStyle = style.copy(color = ink),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text(words.search, style = style, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            field()
                        }
                    },
                )
            }
        }
        IconButton(onClick = onSearch, modifier = Modifier.testTag("drawer_search_btn")) {
            AnimatedContent(searching, transitionSpec = { (fadeIn(tween(160)) + scaleIn(tween(220, easing = HermesEasing), initialScale = 0.7f)) togetherWith fadeOut(tween(90)) }, label = "drawerSearch") { on ->
                Icon(
                    painterResource(if (on) R.drawable.ic_action_close else R.drawable.ic_ui_search),
                    contentDescription = if (on) LocalAgentHubStrings.current.close else words.search, tint = ink, modifier = Modifier.size(ShellRowIconSize),
                )
            }
        }
    }
}

/** Pinned first, then newest first or by name; with a [query], only those that say it in their title or last lines. */
internal fun drawerConversations(all: List<ChatConversationSummary>, query: String, byName: Boolean): List<ChatConversationSummary> {
    val wanted = plainWords(query.trim())
    return all
        .filter { it.title.isNotBlank() || it.preview.isNotBlank() }
        .filter { wanted.isEmpty() || wanted in plainWords(it.title) || wanted in plainWords(it.preview) }
        // The app keeps the list newest first, and a sort leaves equals where they are.
        .let { list -> if (byName) list.sortedBy { plainWords(it.title.ifBlank { it.preview }) } else list }
        .sortedByDescending { it.pinned }
}

@Composable
private fun DrawerPages(brainViewModel: BrainViewModel, onOpenPage: (BrainPage, String?) -> Unit, onOpenAutomations: () -> Unit) {
    val hub = LocalHubStrings.current
    val words = LocalConversationStrings.current
    val items by brainViewModel.libraryItems.collectAsState()
    val latest = remember(items) { items.filter { it.isNote && it.title.isNotBlank() }.sortedByDescending { it.edited }.take(LATEST_PAGES) }
    var unfolded by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun page(title: String, iconRes: Int, tag: String, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) = ShellListRow(
        title = title,
        modifier = Modifier.testTag(tag),
        onClick = onClick,
        contentPadding = PaddingValues(start = 16.dp, end = 4.dp),
        leading = { ShellRowIcon(iconRes) },
        trailing = trailing,
    )
    ShellGroup {
        page(DockItem.Projects.title(hub), DockItem.Projects.iconRes, "nav_item_workspaces") { onOpenPage(BrainPage.Projects, null) }
        page(DockItem.Calendar.title(hub), DockItem.Calendar.iconRes, "nav_item_calendar") { onOpenPage(BrainPage.Calendar, null) }
        page(LocalAgentHubStrings.current.tabAutomations, R.drawable.ic_agent_automation, "nav_item_automations", onClick = onOpenAutomations)
        page(
            DockItem.Library.title(hub), DockItem.Library.iconRes, "nav_item_biblioteca",
            trailing = if (latest.isEmpty()) null else ({
                IconButton(onClick = { unfolded = !unfolded }, modifier = Modifier.testTag("toggle_expand_library")) {
                    UnfoldMark(unfolded, if (unfolded) words.libraryPagesHide else words.libraryPagesShow)
                }
            }),
        ) { onOpenPage(BrainPage.Library, null) }
        AnimatedVisibility(unfolded) {
            Column(Modifier.padding(bottom = 6.dp)) {
                latest.forEach { page ->
                    Text(
                        page.title,
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ShellRowRadius))
                            .clickable { onOpenPage(BrainPage.Library, page.id) }
                            .padding(start = ShellRowDividerInset, end = 16.dp, top = 10.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun UnfoldMark(open: Boolean, label: String?) {
    val turn by animateFloatAsState(if (open) 270f else 90f, label = "unfold")
    Icon(painterResource(R.drawable.ic_ui_chevron_right), contentDescription = label, tint = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.size(18.dp).rotate(turn))
}

/** The name of the list, which folds it, and the order it is in. */
@Composable
private fun ConversationsHeader(title: String, open: Boolean, onToggle: () -> Unit, byName: Boolean, onByName: (Boolean) -> Unit) {
    val words = LocalConversationStrings.current
    val muted = LocalHermesGlassTokens.current.mutedText
    var sorting by remember { mutableStateOf(false) }
    Row(Modifier.bleed(ShellRowBleed).fillMaxWidth().padding(top = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(RoundedCornerShape(ShellRowRadius)).clickable(onClick = onToggle).heightIn(min = 40.dp).padding(horizontal = 16.dp).testTag("nav_item_chat"),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = muted)
            UnfoldMark(open, label = null)
        }
        Spacer(Modifier.weight(1f))
        Box {
            IconButton(onClick = { sorting = true }, modifier = Modifier.testTag("drawer_sort")) {
                Icon(painterResource(R.drawable.ic_ui_sort), contentDescription = words.sort, tint = muted, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }) {
                MenuRow(LocalShellStrings.current.recentSection, R.drawable.ic_action_history, "drawer_sort_recent", chosen = !byName) { sorting = false; onByName(false) }
                MenuRow(words.sortByName, R.drawable.ic_ui_sort, "drawer_sort_name", chosen = byName) { sorting = false; onByName(true) }
            }
        }
    }
}

/** A conversation with the mark of what it is about; the one that is open is written in the accent. */
@Composable
private fun LazyItemScope.ConversationRow(
    summary: ChatConversationSummary,
    current: Boolean,
    onOpen: () -> Unit,
    actions: ConversationActions,
) {
    val shell = LocalShellStrings.current
    val words = LocalConversationStrings.current
    val muted = LocalHermesGlassTokens.current.mutedText
    val topic = remember(summary.title, summary.preview, summary.isGroup) {
        if (summary.isGroup) ConversationTopic.People else conversationTopic(summary.title, summary.preview)
    }
    val title = summary.title.ifBlank { summary.preview }
    var menuOpen by remember { mutableStateOf(false) }
    ShellListRow(
        title = title,
        modifier = Modifier.animateItem().bleed(ShellRowBleed).semantics { selected = current }.testTag("drawer_conversation_${summary.id}"),
        titleLines = 1,
        titleStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium),
        titleColor = if (current) chosenInk() else null,
        subtitle = if (summary.pinned) "${words.pinned} · ${summary.updatedLabel}" else summary.updatedLabel,
        onClick = onOpen,
        onLongClick = { menuOpen = true },
        contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        leading = { Icon(painterResource(topic.iconRes), contentDescription = null, tint = if (current) chosenInk() else muted, modifier = Modifier.size(ShellRowIconSize)) },
        trailing = {
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("drawer_conversation_menu_${summary.id}")) {
                    Icon(painterResource(R.drawable.ic_ui_more_horiz), contentDescription = shell.more, tint = muted, modifier = Modifier.size(20.dp))
                }
                ConversationMenu(summary.id, title, summary.pinned, summary.isGroup, menuOpen, { menuOpen = false }, actions)
            }
        },
    )
}

/** The foot of the menu, in one line: the person, who opens the settings, and a new chat. */
@Composable
private fun DrawerFoot(open: Boolean, onOpenSettings: () -> Unit, onNewChat: () -> Unit) {
    val context = LocalContext.current
    val shell = LocalShellStrings.current
    val answers = remember(open) { OnboardingStore(context).answers() }
    // The avatar the person already has: the one they chose for themselves, else the agent's.
    val shown = remember(answers) {
        if (answers.userAvatar.isBlank()) AgentStore(context).main()
        else AgentProfile(id = "you", name = answers.userName.ifBlank { "?" }, avatarPath = answers.userAvatar)
    }
    Row(
        Modifier.fillMaxWidth().padding(start = ShellPageMargin, end = ShellPageMargin, top = 8.dp, bottom = 12.dp).navigationBarsPadding().testTag("drawer_profile_row"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(50)).clickable(onClickLabel = shell.settingsTitle, role = Role.Button, onClick = onOpenSettings).padding(4.dp).testTag("drawer_settings_icon"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AgentAvatar(agent = shown, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    answers.userName.ifBlank { shell.settingsTitle },
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (answers.userName.isNotBlank()) Text(shell.settingsTitle, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1)
            }
        }
        Button(onClick = onNewChat, modifier = Modifier.height(48.dp).testTag("drawer_new_chat_button"), contentPadding = PaddingValues(start = 16.dp, end = 20.dp)) {
            Icon(painterResource(R.drawable.ic_ui_plus), contentDescription = null, modifier = Modifier.size(20.dp))
            Text(shell.newChat, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
