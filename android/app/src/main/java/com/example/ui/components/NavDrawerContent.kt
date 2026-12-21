package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Workspaces
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ChatSession
import com.example.data.model.UserSettings
import com.example.data.model.WorkspaceProfile
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceDrawer
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.LocalHermesTheme
import com.example.ui.theme.hermesSettingsBackground
import com.example.utils.LocalAppStrings
import com.mobilefork.hermesagent.ui.brain.WithAppLook
import com.mobilefork.hermesagent.ui.chat.ConversationActions
import com.mobilefork.hermesagent.ui.chat.ConversationMenu
import com.mobilefork.hermesagent.ui.chat.ConversationTopic
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalConversationStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import java.util.Locale

/** Same 30dp tinted tile used by Settings rows, so the drawer speaks the app's icon language. */
@Composable
private fun DrawerTile(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TextPrimary,
            modifier = Modifier.size(19.dp)
        )
    }
}

/** What a conversation's row shows beside its title. */
data class DrawerConversation(
    val time: String,
    val topic: ConversationTopic,
    val pinned: Boolean = false,
    val isGroup: Boolean = false,
)

enum class TaskSortOrder {
    RECENT,
    ALPHABETICAL
}

@Composable
fun NavDrawerContent(
    sessions: List<ChatSession>,
    currentSessionId: String?,
    settings: UserSettings,
    selectedFolder: String,
    workspaces: List<WorkspaceProfile> = emptyList(),
    activeWorkspaceId: String = "ws_main",
    onSelectWorkspace: (String) -> Unit = {},
    onManageWorkspaces: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenCalendar: () -> Unit = {},
    onOpenAutomations: () -> Unit = {},
    onOpenWorkspaceOverview: ((String) -> Unit)? = null,
    /** By conversation id. */
    conversationDetails: Map<String, DrawerConversation> = emptyMap(),
    onSelectFolder: (String) -> Unit,
    onSelectSession: (String) -> Unit,
    onNewChat: () -> Unit,
    conversationActions: ConversationActions,
    onOpenSettings: () -> Unit,
    onClose: (() -> Unit)? = null,
    /** The picture in the profile row, drawn by the app so it is the avatar the person already has. */
    profileAvatar: @Composable () -> Unit,
) {
    val strings = LocalAppStrings.current
    var isSearchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isChatListExpanded by remember { mutableStateOf(false) }
    var isLibraryExpanded by remember { mutableStateOf(false) }

    var taskSortOrder by remember { mutableStateOf(TaskSortOrder.RECENT) }
    var isSortMenuExpanded by remember { mutableStateOf(false) }

    // Only show sessions where an actual conversation took place
    val conversationSessions = remember(sessions) {
        sessions.filter { it.title.isNotBlank() }
    }

    val filteredSessions = remember(conversationSessions, searchQuery, taskSortOrder, conversationDetails) {
        val list = if (searchQuery.isBlank()) {
            conversationSessions
        } else {
            conversationSessions.filter { it.title.contains(searchQuery, ignoreCase = true) }
        }
        when (taskSortOrder) {
            TaskSortOrder.RECENT -> list.sortedByDescending { it.updatedAt }
            TaskSortOrder.ALPHABETICAL -> list.sortedBy { it.title.lowercase(Locale.ROOT) }
        }.sortedByDescending { conversationDetails[it.id]?.pinned == true }
    }

    Surface(
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxSize()
            .hermesSettingsBackground()
            .testTag("nav_drawer")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Header: Top title "Hermes" (Spacious & Prominent) + Search button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.appName,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 26.sp,
                        letterSpacing = (-0.4).sp
                    ),
                    color = TextPrimary
                )

                IconButton(
                    onClick = { isSearchOpen = !isSearchOpen },
                    modifier = Modifier.size(48.dp).testTag("drawer_search_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = strings.navSearchPlaceholder,
                        tint = TextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isSearchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.navSearchConversations, color = TextMuted, fontSize = 16.5.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = EmeraldAccent,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = SurfaceCard,
                        unfocusedContainerColor = SurfaceCard
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .testTag("drawer_search_input")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Scrollable Content Area for Drawer items (No green background highlights)
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // Section 1: Space (opens Workspace Hub / Agents page directly)
                item {
                    val isSpaceActive = selectedFolder == "Spațiu"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Transparent)
                            .clickable {
                                onSelectFolder("Spațiu")
                                onManageWorkspaces()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("nav_item_workspaces"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        DrawerTile(Icons.Outlined.Workspaces)
                        Text(
                            text = strings.navSpace,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.5.sp,
                                fontWeight = if (isSpaceActive) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = TextPrimary
                        )
                    }
                }

                // Section 2: Calendar (between Projects and Library)
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    val isCalendarActive = selectedFolder == "Calendar"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Transparent)
                            .clickable {
                                onSelectFolder("Calendar")
                                onOpenCalendar()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("nav_item_calendar"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        DrawerTile(Icons.Outlined.CalendarMonth)
                        Text(
                            text = strings.calendar,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.5.sp,
                                fontWeight = if (isCalendarActive) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = TextPrimary
                        )
                    }
                }

                // Automations: the routines and workflows of every agent
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenAutomations() }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("nav_item_automations"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        DrawerTile(Icons.Outlined.Bolt)
                        Text(
                            text = LocalAgentHubStrings.current.tabAutomations,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.5.sp, fontWeight = FontWeight.Normal),
                            color = TextPrimary
                        )
                    }
                }

                // Section 4: Library (Bibliotecă, closed by default)
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    val isLibraryActive = selectedFolder == "Bibliotecă"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Transparent)
                            .testTag("nav_item_biblioteca"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left area (Icon + "Library" title): opens Library screen directly
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSelectFolder("Bibliotecă")
                                    onOpenLibrary()
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            DrawerTile(Icons.Outlined.Description)
                            Text(
                                text = strings.navLibrary,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 16.5.sp,
                                    fontWeight = if (isLibraryActive) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = TextPrimary
                            )
                        }

                        // Right area: Arrow button with generous touch target to toggle expand/collapse
                        Box(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    isLibraryExpanded = !isLibraryExpanded
                                }
                                .testTag("toggle_expand_library"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isLibraryExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isLibraryExpanded) strings.navCollapseLibrary else strings.navExpandLibrary,
                                tint = TextMuted,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                }

                // Expanded Library items (No green background)
                if (isLibraryExpanded) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 44.dp, end = 4.dp, top = 2.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Transparent)
                                    .clickable { onOpenLibrary() }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(19.5.dp)
                                )
                                Text(
                                    text = strings.navAllDocuments,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Normal
                                    ),
                                    color = TextSecondary
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Transparent)
                                    .clickable { onOpenLibrary() }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(19.5.dp)
                                )
                                Text(
                                    text = strings.navNotesMarkdown,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Normal
                                    ),
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }

                // Section 5: Task / Task-uri (moved to the bottom as requested)
                item {
                    Spacer(modifier = Modifier.height(14.dp))
                    val isTaskActive = selectedFolder == "Task" || selectedFolder == "Task-uri" || selectedFolder == "Chat"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Transparent)
                            .clickable {
                                onSelectFolder("Task")
                                isChatListExpanded = !isChatListExpanded
                            }
                            .padding(start = 14.dp, end = 0.dp, top = 4.dp, bottom = 4.dp)
                            .testTag("nav_item_chat"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = strings.navTask,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (isTaskActive) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = TextSecondary
                            )
                            Icon(
                                imageVector = if (isChatListExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = strings.navExpandChat,
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { isSortMenuExpanded = !isSortMenuExpanded },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FilterList,
                                    contentDescription = "Criterii sortare",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = isSortMenuExpanded,
                                onDismissRequest = { isSortMenuExpanded = false },
                                modifier = Modifier.background(SurfaceCard)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Recente", color = TextPrimary) },
                                    onClick = {
                                        taskSortOrder = TaskSortOrder.RECENT
                                        isSortMenuExpanded = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Alfabetic (A-Z)", color = TextPrimary) },
                                    onClick = {
                                        taskSortOrder = TaskSortOrder.ALPHABETICAL
                                        isSortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Each conversation with the icon of what it is about
                if (isChatListExpanded) {
                    if (filteredSessions.isEmpty()) {
                        item {
                            Text(
                                text = "Niciun task anterior",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, top = 6.dp, bottom = 6.dp)
                            )
                        }
                    } else {
                        itemsIndexed(filteredSessions, key = { index, session -> "${session.id}_$index" }) { index, session ->
                            val isSelected = session.id == currentSessionId
                            val details = conversationDetails[session.id]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 1.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    // A soft tint of the text colour: dark on a light theme, light on a dark one.
                                    .background(if (isSelected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f) else Color.Transparent)
                                    .clickable { onSelectSession(session.id) }
                                    .padding(start = 14.dp, top = 7.dp, bottom = 7.dp)
                                    .testTag("drawer_conversation_${session.id}"),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DrawerTile((details?.topic ?: ConversationTopic.Other).icon)
                                var menuOpen by remember { mutableStateOf(false) }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 15.5.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = TextPrimary
                                    )
                                    if (details != null && details.time.isNotBlank()) {
                                        Text(
                                            text = if (details.pinned) "${LocalConversationStrings.current.pinned} · ${details.time}" else details.time,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextMuted
                                        )
                                    }
                                }

                                Box {
                                    IconButton(
                                        onClick = { menuOpen = true },
                                        modifier = Modifier.size(44.dp).testTag("drawer_conversation_menu_${session.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MoreHoriz,
                                            contentDescription = LocalShellStrings.current.more,
                                            tint = TextMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    WithAppLook {
                                        ConversationMenu(
                                            id = session.id,
                                            title = session.title,
                                            pinned = details?.pinned == true,
                                            isGroup = details?.isGroup == true,
                                            expanded = menuOpen,
                                            onDismiss = { menuOpen = false },
                                            actions = conversationActions,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Floating + Chat pill button on the right (above user profile)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onNewChat,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = Color.White
                    ),
                    // Compact: a short pill that hugs its words rather than a wide slab.
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 16.dp, top = 0.dp, bottom = 0.dp),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("drawer_new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = strings.navNewChat,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    )
                }
            }

            // User Profile Row: 15% larger avatar, name and settings icon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenSettings() }
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .testTag("drawer_profile_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    profileAvatar()

                    Column {
                        Text(
                            text = settings.userName,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp
                            ),
                            color = TextPrimary
                        )
                        if (settings.userRole.isNotBlank()) {
                            Text(
                                text = settings.userRole,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Normal
                                ),
                                color = TextSecondary
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(46.dp).testTag("drawer_settings_icon")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = strings.navSettings,
                        tint = TextSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

