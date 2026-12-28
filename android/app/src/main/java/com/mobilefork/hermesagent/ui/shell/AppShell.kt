package com.mobilefork.hermesagent.ui.shell

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.browser.AgentBrowser
import com.mobilefork.hermesagent.browser.BrowserControl
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AppSettings
import com.mobilefork.hermesagent.data.AppSettingsPersistenceException
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.data.OnboardingStore
import com.mobilefork.hermesagent.data.ProviderPresets
import com.mobilefork.hermesagent.data.SkillsBridge
import com.mobilefork.hermesagent.teach.TaughtTask
import com.mobilefork.hermesagent.teach.TaughtTasks
import com.mobilefork.hermesagent.island.Island
import com.mobilefork.hermesagent.island.IslandTarget
import com.mobilefork.hermesagent.ui.agents.AgentBrowserControlPage
import com.mobilefork.hermesagent.ui.agents.AgentEditorSheet
import com.mobilefork.hermesagent.ui.agents.AgentPage
import com.mobilefork.hermesagent.ui.agents.AgentPageTab
import com.mobilefork.hermesagent.ui.agents.AgentsViewModel
import com.mobilefork.hermesagent.ui.agents.GroupEditorSheet
import com.mobilefork.hermesagent.ui.auth.AuthScreen
import com.mobilefork.hermesagent.ui.auth.AuthViewModel
import com.mobilefork.hermesagent.ui.automations.AssistHost
import com.mobilefork.hermesagent.ui.automations.AutomationTarget
import com.mobilefork.hermesagent.ui.automations.AutomationsPage
import com.mobilefork.hermesagent.ui.boot.BootUiState
import com.mobilefork.hermesagent.ui.brain.BrainDrawer
import com.mobilefork.hermesagent.calendar.EventReminders
import com.mobilefork.hermesagent.ui.brain.AgentDoor
import com.mobilefork.hermesagent.ui.brain.BrainPage
import com.mobilefork.hermesagent.ui.brain.BrainPageHost
import com.mobilefork.hermesagent.ui.chat.LibraryPick
import com.mobilefork.hermesagent.ui.chat.LibraryPickKind
import com.mobilefork.hermesagent.ui.chat.attachLibraryPick
import com.mobilefork.hermesagent.ui.brain.BrainViewModel
import com.mobilefork.hermesagent.ui.calls.AgentCallHost
import com.mobilefork.hermesagent.ui.calls.CallKind
import com.mobilefork.hermesagent.ui.calls.CallLogStore
import com.mobilefork.hermesagent.ui.calls.CallRecord
import com.mobilefork.hermesagent.ui.calls.CallsUi
import com.mobilefork.hermesagent.ui.chat.ChatScreen
import com.mobilefork.hermesagent.ui.chat.ChatViewModel
import com.mobilefork.hermesagent.ui.chat.ConversationActions
import com.mobilefork.hermesagent.ui.chat.ConversationHistoryList
import com.mobilefork.hermesagent.ui.chat.shareText
import com.mobilefork.hermesagent.ui.goals.GoalsScreen
import com.mobilefork.hermesagent.ui.hub.DockEditorSheet
import com.mobilefork.hermesagent.ui.hub.DockEntry
import com.mobilefork.hermesagent.ui.hub.DockItem
import com.mobilefork.hermesagent.ui.hub.DockStore
import com.mobilefork.hermesagent.ui.hub.LibraryTemplate
import com.mobilefork.hermesagent.ui.hub.LibraryTemplateStore
import com.mobilefork.hermesagent.ui.hub.Shortcut
import com.mobilefork.hermesagent.ui.hub.ShortcutKind
import com.mobilefork.hermesagent.ui.hub.ShortcutStore
import com.mobilefork.hermesagent.ui.hub.ShortcutsScreen
import com.mobilefork.hermesagent.ui.hub.TemplateState
import com.mobilefork.hermesagent.ui.hub.launchApp
import com.mobilefork.hermesagent.ui.hub.openStorePage
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.i18n.AppLanguage
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalCallStrings
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalConversationStrings
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.i18n.LocalHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.agentHubStringsFor
import com.mobilefork.hermesagent.ui.i18n.callStringsFor
import com.mobilefork.hermesagent.ui.i18n.chatStringsFor
import com.mobilefork.hermesagent.ui.i18n.conversationStringsFor
import com.mobilefork.hermesagent.ui.i18n.hermesStringsFor
import com.mobilefork.hermesagent.ui.i18n.hubStringsFor
import com.mobilefork.hermesagent.ui.i18n.normalizeUiLanguageTag
import com.mobilefork.hermesagent.ui.i18n.shellStringsFor
import com.mobilefork.hermesagent.ui.ideas.IdeasScreen
import com.mobilefork.hermesagent.ui.onboarding.OnboardingScreen
import com.mobilefork.hermesagent.ui.portal.NousPortalScreen
import com.mobilefork.hermesagent.ui.portal.NousPortalViewModel
import com.mobilefork.hermesagent.ui.settings.SettingsScreen
import com.mobilefork.hermesagent.ui.settings.SettingsViewModel
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.HermesBackdrop
import com.mobilefork.hermesagent.ui.theme.HermesTheme
import com.mobilefork.hermesagent.ui.theme.HermesThemeConfig
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.normalizeThemeCardShape
import com.mobilefork.hermesagent.ui.theme.normalizeThemeHex
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ShellSettingsState(
    val languageTag: String = AppLanguage.ENGLISH.tag,
    val keywordHighlightingEnabled: Boolean = true,
    val themePrimaryHex: String = AppSettings.DEFAULT_THEME_PRIMARY_HEX,
    val themeSecondaryHex: String = AppSettings.DEFAULT_THEME_SECONDARY_HEX,
    val themeBackgroundHex: String = AppSettings.DEFAULT_THEME_BACKGROUND_HEX,
    val themeSurfaceHex: String = AppSettings.DEFAULT_THEME_SURFACE_HEX,
    val themeSurfaceVariantHex: String = AppSettings.DEFAULT_THEME_SURFACE_VARIANT_HEX,
    val themeCardShape: String = "rounded",
    val uiFontScale: Float = 1.0f,
)

/** The page on screen: one of the app's sections, or a page of the side menu over it. */
private data class ShellDestination(
    val section: AppSection,
    val brainPage: BrainPage? = null,
    val projectId: String? = null,
    /** Ideas or Goals opened from the library, as a page of it. */
    val libraryChild: Boolean = false,
) {
    val key: String get() = brainPage?.let { "brain-${it.name}-${projectId.orEmpty()}" } ?: section.name

    /** The bar button that stands for this page: a project or a library page that is in the bar has its own. */
    fun dockKey(bar: List<DockEntry>): String? {
        fun own(prefix: String) = projectId?.let { prefix + it }?.takeIf { key -> bar.any { it.key == key } }
        return when (brainPage) {
            BrainPage.Projects -> own(DockEntry.PROJECT_PREFIX) ?: DockItem.Projects.key
            BrainPage.Calendar -> DockItem.Calendar.key
            BrainPage.Library -> own(DockEntry.PAGE_PREFIX) ?: DockItem.Library.key
            null -> if (libraryChild) DockItem.Library.key else DockItem.entries.firstOrNull { it.section == section && it.page == null }?.key
        }
    }

    /** Where the page lies from left to right: as its button does in the bar, and past it for what is opened from there. */
    fun place(bar: List<DockEntry>): Int {
        if (libraryChild) return 200
        val index = bar.indexOfFirst { it.key == dockKey(bar) }
        return if (index >= 0) index else 100 + section.ordinal
    }
}

private fun loadShellSettingsState(settingsStore: AppSettingsStore): ShellSettingsState {
    val stored = settingsStore.load()
    return ShellSettingsState(
        languageTag = normalizeUiLanguageTag(stored.languageTag),
        keywordHighlightingEnabled = stored.keywordHighlightingEnabled,
        themePrimaryHex = normalizeThemeHex(stored.themePrimaryHex, AppSettings.DEFAULT_THEME_PRIMARY_HEX),
        themeSecondaryHex = normalizeThemeHex(stored.themeSecondaryHex, AppSettings.DEFAULT_THEME_SECONDARY_HEX),
        themeBackgroundHex = normalizeThemeHex(stored.themeBackgroundHex, AppSettings.DEFAULT_THEME_BACKGROUND_HEX),
        themeSurfaceHex = normalizeThemeHex(stored.themeSurfaceHex, AppSettings.DEFAULT_THEME_SURFACE_HEX),
        themeSurfaceVariantHex = normalizeThemeHex(stored.themeSurfaceVariantHex, AppSettings.DEFAULT_THEME_SURFACE_VARIANT_HEX),
        themeCardShape = normalizeShellThemeCardShape(stored.themeCardShape),
        uiFontScale = com.mobilefork.hermesagent.data.AppSettings.normalizeUiFontScale(stored.uiFontScale),
    )
}

internal fun normalizeShellThemeCardShape(value: String): String = normalizeThemeCardShape(value)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AppShellScreen(
    bootUiState: BootUiState,
    onRetryHermes: () -> Unit,
    /** Null decides from the install: only a fresh one opens the setup guide by itself. */
    openOnboarding: Boolean? = null,
) {
    var currentSection by rememberSaveable { mutableStateOf(AppSection.Hermes) }
    var currentActions by remember { mutableStateOf<List<ShellActionItem>>(emptyList()) }
    var showActionSheet by rememberSaveable { mutableStateOf(false) }
    // Settings shows its inner page's name in the shell header while one is open.
    var settingsPageTitle by remember { mutableStateOf<String?>(null) }
    var subpageParent by remember { mutableStateOf(AppSection.Hermes) }
    // Set when a page elsewhere (the chat's "+" sheet) opens one Settings page directly.
    var settingsInitialPage by remember { mutableStateOf<com.mobilefork.hermesagent.ui.settings.SettingsPage?>(null) }
    // The agent being edited: blank creates a new one, null means the editor is closed.
    var agentEditorId by rememberSaveable { mutableStateOf<String?>(null) }
    // The agent whose own page (approvals, browser, automations, set up) is open, and the part of it that shows.
    var agentPageId by rememberSaveable { mutableStateOf<String?>(null) }
    var agentPageTab by rememberSaveable { mutableStateOf(AgentPageTab.Approvals) }
    // The group being edited: blank creates a new one, null means the editor is closed.
    var groupEditorId by rememberSaveable { mutableStateOf<String?>(null) }
    // The side menu, and the page it opened (projects, calendar or library) over the app's own pages.
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val menuScope = rememberCoroutineScope()
    var brainPageName by rememberSaveable { mutableStateOf<String?>(null) }
    var brainProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    // The calendar or library page this one was opened from, as "Calendar 2026-03-01"; closing goes back to it.
    var brainReturn by rememberSaveable { mutableStateOf<String?>(null) }
    val brainChat: ChatViewModel = viewModel()
    val brainData: BrainViewModel = viewModel()
    // The agent being called, or null. Not saved: turning the phone ends a call, it never redials.
    var callingAgentId by remember { mutableStateOf<String?>(null) }
    // "Teach me" > show me in the browser: a browser that records a task for the agent to learn.
    var teachBrowserOpen by rememberSaveable { mutableStateOf(false) }
    var taughtRoutine by remember { mutableStateOf<com.mobilefork.hermesagent.automations.Routine?>(null) }
    // The Automations page over the app: its list, one routine or one workflow; null while it is closed.
    var automationTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var callsRevision by remember { mutableIntStateOf(0) }

    val context = LocalContext.current.applicationContext
    // The bottom bar, the library's templates and the shortcuts are the person's own, kept on the phone.
    val dockStore = remember(context) { DockStore(context) }
    var dockItems by remember { mutableStateOf(dockStore.load()) }
    val templateStore = remember(context) { LibraryTemplateStore(context) }
    var templates by remember { mutableStateOf(templateStore.load()) }
    val shortcutStore = remember(context) { ShortcutStore(context) }
    var shortcuts by remember { mutableStateOf(shortcutStore.load()) }
    var dockEditorOpen by rememberSaveable { mutableStateOf(false) }
    // Ideas or Goals opened from the library return to it, instead of standing alone.
    var libraryChild by remember { mutableStateOf(false) }
    val appSettingsStore = remember(context) { AppSettingsStore(context) }
    var shellSettings by remember { mutableStateOf(loadShellSettingsState(appSettingsStore)) }
    var onboardingOpen by rememberSaveable {
        mutableStateOf(openOnboarding ?: OnboardingStore(context).shouldOpenOnFirstLaunch())
    }
    // Keyed by languageTag so CompositionLocal always refreshes when language changes.
    val strings = remember(shellSettings.languageTag) {
        hermesStringsFor(AppLanguage.fromTag(shellSettings.languageTag))
    }
    val shell = remember(shellSettings.languageTag) { shellStringsFor(shellSettings.languageTag) }
    val callWords = remember(shellSettings.languageTag) { callStringsFor(shellSettings.languageTag) }
    val hubWords = remember(shellSettings.languageTag) { hubStringsFor(shellSettings.languageTag) }
    val chatWords = remember(shellSettings.languageTag) { chatStringsFor(shellSettings.languageTag) }
    val workStageWords = remember(shellSettings.languageTag) {
        com.mobilefork.hermesagent.ui.i18n.workStageStringsFor(shellSettings.languageTag)
    }

    val conversationWords = remember(shellSettings.languageTag) { conversationStringsFor(shellSettings.languageTag) }
    val agentHubWords = remember(shellSettings.languageTag) { agentHubStringsFor(shellSettings.languageTag) }

    fun refreshShellSettings() {
        shellSettings = loadShellSettingsState(appSettingsStore)
    }

    fun persistShellSettings(transform: (AppSettings) -> AppSettings): Boolean {
        return try {
            appSettingsStore.update(transform)
            true
        } catch (error: AppSettingsPersistenceException) {
            Toast.makeText(
                context,
                "Unable to save Agent settings: ${error.message ?: error::class.java.simpleName}",
                Toast.LENGTH_LONG,
            ).show()
            false
        }
    }

    // Re-sync shell language/theme when returning to Settings or after external saves.
    LaunchedEffect(currentSection) {
        if (currentSection == AppSection.Settings) {
            refreshShellSettings()
        }
    }

    fun applyProvider(providerId: String): Boolean {
        val preset = ProviderPresets.find(providerId) ?: return false
        if (!persistShellSettings { current ->
            current.copy(
                provider = preset.id,
                baseUrl = preset.baseUrl,
                model = preset.modelHint,
                // Choosing a cloud provider leaves any on-device model behind; otherwise chat keeps
                // answering from the small local model and the cloud model is never asked.
                onDeviceBackend = com.mobilefork.hermesagent.backend.BackendKind.NONE.persistedValue,
            )
        }) return false
        refreshShellSettings()
        return true
    }

    fun applyModel(modelName: String): Boolean {
        val normalized = modelName.trim()
        if (normalized.isBlank()) return false
        if (!persistShellSettings { current -> current.copy(model = normalized) }) return false
        refreshShellSettings()
        return true
    }

    fun setActions(actions: List<ShellActionItem>) {
        currentActions = actions
        if (actions.isEmpty()) {
            showActionSheet = false
        }
    }

    fun openBrainPage(page: BrainPage?, id: String? = null, returnTo: String? = null) {
        brainPageName = page?.name
        brainProjectId = id
        brainReturn = returnTo
    }

    fun closeBrainPage() {
        val back = brainReturn
        openBrainPage(back?.let { BrainPage.valueOf(it.substringBefore(' ')) }, back?.substringAfter(' ', "")?.ifBlank { null })
    }

    fun navigateToSection(section: AppSection) {
        openBrainPage(null)
        libraryChild = false
        refreshShellSettings()
        settingsPageTitle = null
        val appsPages = shellAppsDestinations()
        subpageParent = if (currentSection in appsPages && section in appsPages) currentSection else AppSection.Hermes
        if (section != currentSection) {
            showActionSheet = false
        }
        currentSection = section
    }

    val isSubpage = currentSection in shellAppsDestinations() || (libraryChild && currentSection in shellTemplateSections())

    fun openDockItem(item: DockItem) {
        val page = item.page
        if (page != null) {
            val section = currentSection
            libraryChild = false
            openBrainPage(page)
            if (section != currentSection) showActionSheet = false
        } else {
            item.section?.let(::navigateToSection)
        }
    }

    fun openDockEntry(entry: DockEntry) {
        libraryChild = false
        val project = entry.projectId
        val page = entry.pageId
        when {
            project != null -> openBrainPage(BrainPage.Projects, project)
            page != null -> openBrainPage(BrainPage.Library, page)
            entry.item != null -> openDockItem(entry.item!!)
        }
    }

    fun openTemplate(template: LibraryTemplate) {
        when (template) {
            LibraryTemplate.Notes -> openBrainPage(BrainPage.Library)
            LibraryTemplate.Ideas -> {
                navigateToSection(AppSection.Ideas)
                libraryChild = true
            }
            LibraryTemplate.Goals -> {
                navigateToSection(AppSection.Kanban)
                libraryChild = true
            }
        }
    }

    fun openShortcut(shortcut: Shortcut) {
        when (shortcut.kind) {
            ShortcutKind.Page -> DockItem.fromKey(shortcut.target)?.let(::openDockItem)
            ShortcutKind.Agent -> {
                brainChat.openAgentChat(shortcut.target)
                navigateToSection(AppSection.Hermes)
            }
            ShortcutKind.Chat -> {
                brainChat.openConversation(shortcut.target)
                navigateToSection(AppSection.Hermes)
            }
            ShortcutKind.App -> if (!launchApp(context, shortcut.target)) {
                Toast.makeText(context, hubWords.shortcutsNotInstalled, Toast.LENGTH_SHORT).show()
                openStorePage(context, shortcut.target)
            }
        }
    }

    fun setTemplate(template: LibraryTemplate, change: (TemplateState) -> TemplateState) {
        templateStore.save(template, change(templates[template] ?: TemplateState()))
        templates = templateStore.load()
    }

    fun openSettingsPage(page: com.mobilefork.hermesagent.ui.settings.SettingsPage) {
        settingsInitialPage = page
        navigateToSection(AppSection.Settings)
        // Back from that page returns to the chat it was opened from.
        subpageParent = AppSection.Hermes
    }

    fun attachFromLibrary(id: String) {
        attachLibraryPick(context, LibraryPick(id, "", LibraryPickKind.Document))?.let(brainChat::attachFile)
    }

    /** Sends a request written by a page of the app to the agent, with an item of the library if it is about one, and opens the chat on it. */
    fun askAgent(prompt: String, libraryItem: String? = null) {
        val now = brainChat.uiState.value
        // A page asks one agent, not a whole group.
        if (!now.isSending && brainChat.participantsFor(now.activeConversationId).isGroup) brainChat.startNewConversation(AgentProfile.MAIN_ID)
        navigateToSection(AppSection.Hermes)
        val chatNow = brainChat.uiState.value
        // A busy agent or a draft in the box would refuse a quick prompt without a word, and the request
        // would be lost; then it waits in the box, ready to send.
        val waits = chatNow.isSending || chatNow.input.isNotBlank() || chatNow.attachments.isNotEmpty()
        libraryItem?.let(::attachFromLibrary)
        when {
            waits -> brainChat.updateInput(listOf(chatNow.input.trim(), prompt).filter { it.isNotBlank() }.joinToString("\n\n"))
            libraryItem == null -> brainChat.sendQuickPrompt(prompt)
            else -> brainChat.sendSpoken(prompt)
        }
    }

    /** Keeps what was shown in the browser as a skill, and leaves the words that ask for it ready in a new chat. */
    fun learnShownTask(task: TaughtTask, note: String) {
        val words = AutomationWords(shellSettings.languageTag)
        val kept = TaughtTasks.save(context, task.copy(name = task.name.ifBlank { words.untitled }, learned = true))
        menuScope.launch {
            val learned = withContext(Dispatchers.IO) { SkillsBridge.learnShownTask(context, kept.name, kept.goal.ifBlank { kept.name }, kept.guide(note)) }
            if (!learned) return@launch askAgent(words.keepShown(kept.name) + "\n\n" + kept.guide(note))
            Toast.makeText(context, words.learned(kept.name), Toast.LENGTH_LONG).show()
            navigateToSection(AppSection.Hermes)
            if (!brainChat.uiState.value.isSending) brainChat.startNewConversation(AgentProfile.MAIN_ID)
            brainChat.updateInput(words.askForShown(kept.name))
        }
    }

    LaunchedEffect(currentSection) {
        if (currentSection != AppSection.Settings) settingsInitialPage = null
    }

    fun goBack() {
        if (libraryChild) {
            // Ideas and Goals come back to the library list they were opened from.
            navigateToSection(AppSection.Hermes)
            openBrainPage(BrainPage.Library)
            return
        }
        // One page opened from another (Settings > Connectors) returns to the page it came from.
        val target = if (isSubpage) subpageParent else AppSection.Hermes
        navigateToSection(target)
        subpageParent = AppSection.Hermes
    }

    BackHandler(enabled = currentSection != AppSection.Hermes) { goBack() }
    BackHandler(enabled = brainPageName != null) { closeBrainPage() }
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val activityContext = LocalContext.current
    fun openIslandTarget(target: IslandTarget) {
        when (target) {
            is IslandTarget.Chat -> {
                automationTarget = null
                agentPageId = null
                if (brainChat.uiState.value.activeConversationId != target.conversationId) brainChat.openConversation(target.conversationId)
                navigateToSection(AppSection.Hermes)
            }
            is IslandTarget.Automation -> automationTarget =
                if (target.routine) AutomationTarget.routine(target.ownerId) else AutomationTarget.workflow(target.ownerId)
            // It is asked in the conversation on screen, whichever that is.
            IslandTarget.Approval -> {
                automationTarget = null
                agentPageId = null
                navigateToSection(AppSection.Hermes)
            }
        }
    }
    LaunchedEffect(Unit) { com.mobilefork.hermesagent.island.IslandNotice.start(context) }
    val askedChat by Island.openRequests.collectAsState()
    LaunchedEffect(askedChat) {
        val id = askedChat ?: return@LaunchedEffect
        Island.openRequests.value = null
        Island.dismiss("chat-$id")
        openIslandTarget(IslandTarget.Chat(id))
    }
    // A calendar reminder that was tapped, or an event named on a page of the library: the calendar opens on it.
    val askedEvent by EventReminders.openRequests.collectAsState()
    LaunchedEffect(askedEvent) {
        if (askedEvent == null) return@LaunchedEffect
        automationTarget = null
        agentPageId = null
        // Opened from a page of the library, the calendar is already there and knows the way back.
        if (brainPageName != BrainPage.Calendar.name) openDockItem(DockItem.Calendar)
    }
    val conversationActions = ConversationActions(
        onRename = brainChat::renameConversation,
        onRegenerateTitle = brainChat::regenerateConversationTitle,
        onDelete = brainChat::deleteConversation,
        onPin = brainChat::setPinned,
        onDuplicate = { id, title ->
            if (brainChat.branchConversation(id, lastMessageId = null, title = title)) navigateToSection(AppSection.Hermes)
            menuScope.launch { drawerState.close() }
        },
        onShare = { id -> shareText(activityContext, brainChat.conversationText(id, conversationWords.you)) },
    )

    LaunchedEffect(currentSection) {
        setActions(emptyList())
    }

    HermesTheme(
        config = HermesThemeConfig(
            primaryHex = shellSettings.themePrimaryHex,
            secondaryHex = shellSettings.themeSecondaryHex,
            backgroundHex = shellSettings.themeBackgroundHex,
            surfaceHex = shellSettings.themeSurfaceHex,
            surfaceVariantHex = shellSettings.themeSurfaceVariantHex,
            cardShape = shellSettings.themeCardShape,
            fontScale = shellSettings.uiFontScale,
        ),
    ) {
        CompositionLocalProvider(LocalHermesStrings provides strings, LocalShellStrings provides shell, LocalCallStrings provides callWords, LocalHubStrings provides hubWords, LocalChatStrings provides chatWords, com.mobilefork.hermesagent.ui.i18n.LocalWorkStageStrings provides workStageWords, LocalAgentHubStrings provides agentHubWords, LocalConversationStrings provides conversationWords) {
            val island = remember { TopIslandState() }
            val liveStage = remember { com.mobilefork.hermesagent.ui.chat.LiveStageState() }
            // The pages opened over the app's own have their own floating boxes, so also their own edge.
            val overlayEdge = remember { ShellBottomEdge() }
            ModalNavigationDrawer(
                drawerState = drawerState,
                // A swipe from left to right anywhere opens it, and swiping back closes it. Controls that
                // scroll sideways (a slider, a row of chips) take the drag first, so they keep working.
                gesturesEnabled = true,
                drawerContent = {
                    BrainDrawer(
                        open = drawerState.targetValue == DrawerValue.Open,
                        chatViewModel = brainChat,
                        conversationActions = conversationActions,
                        brainViewModel = brainData,
                        onOpenPage = { page, projectId ->
                            openBrainPage(page, projectId)
                            menuScope.launch { drawerState.close() }
                        },
                        onOpenConversation = { id ->
                            brainChat.openConversation(id)
                            navigateToSection(AppSection.Hermes)
                            menuScope.launch { drawerState.close() }
                        },
                        onNewChat = {
                            brainChat.startNewConversation(AgentProfile.MAIN_ID)
                            navigateToSection(AppSection.Hermes)
                            menuScope.launch { drawerState.close() }
                        },
                        onClose = { menuScope.launch { drawerState.close() } },
                        onOpenSettings = {
                            navigateToSection(AppSection.Settings)
                            // Back from settings returns to the chat the menu was opened from.
                            subpageParent = AppSection.Hermes
                            menuScope.launch { drawerState.close() }
                        },
                        onOpenAutomations = {
                            automationTarget = AutomationTarget.HOME
                            menuScope.launch { drawerState.close() }
                        },
                    )
                },
            ) {
            HermesBackdrop(modifier = Modifier.fillMaxSize()) {
                val overlayOpen = automationTarget != null || agentPageId != null
                val browserControl by remember { AgentBrowser.state.map { it.control }.distinctUntilChanged() }
                    .collectAsState(AgentBrowser.state.value.control)
                CompositionLocalProvider(LocalTopIsland provides island, com.mobilefork.hermesagent.ui.chat.LocalLiveStage provides liveStage) {
                Box(Modifier.fillMaxSize().underTopIsland(island)) {
                val pageStates = rememberSaveableStateHolder()
                val barItems = remember(dockItems, templates) {
                    dockItems.filter { it.isAvailable(templates) }.ifEmpty { DockEntry.Default }
                }
                val destination = ShellDestination(
                    section = currentSection,
                    brainPage = brainPageName?.let { name -> BrainPage.entries.firstOrNull { it.name == name } },
                    projectId = brainProjectId,
                    libraryChild = libraryChild,
                )
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { testTagsAsResourceId = true },
                    containerColor = Color.Transparent,
                ) { innerPadding ->
                    // Pages move as one strip, in the order of the bar's buttons, over a canvas and under a
                    // bar that both stay still.
                    AnimatedContent(
                        targetState = destination,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = { shellPageSlide(forward = targetState.place(barItems) >= initialState.place(barItems)) },
                        contentKey = { it.key },
                        label = "shellPage",
                    ) { shown ->
                        if (shown.brainPage != null) {
                            ShellDeferredPage(immediate = false, modifier = Modifier.fillMaxSize()) {
                                BrainPageHost(
                                    page = shown.brainPage,
                                    projectId = shown.projectId,
                                    languageTag = shellSettings.languageTag,
                                    chatViewModel = brainChat,
                                    brainViewModel = brainData,
                                    onOpenDrawer = { menuScope.launch { drawerState.open() } },
                                    onClose = ::closeBrainPage,
                                    onOpenChat = { navigateToSection(AppSection.Hermes) },
                                    onOpenPage = { page, id, from -> openBrainPage(page, id, returnTo = "${shown.brainPage.name} ${from.orEmpty()}") },
                                    returns = brainReturn != null,
                                    door = AgentDoor(
                                        onAsk = ::askAgent,
                                        onWrite = { words, item ->
                                            navigateToSection(AppSection.Hermes)
                                            brainChat.updateInput(words)
                                            item?.let(::attachFromLibrary)
                                        },
                                    ),
                                    onOpenSettingsTools = { openSettingsPage(com.mobilefork.hermesagent.ui.settings.SettingsPage.Tools) },
                                    templates = templates,
                                    onOpenTemplate = ::openTemplate,
                                    onSetTemplateActive = { template, on -> setTemplate(template) { it.copy(active = on) } },
                                    onSetTemplateAdded = { template, added -> setTemplate(template) { it.copy(added = added, active = if (added) true else it.active) } },
                                    bottomClearance = ShellBottomClearance,
                                )
                            }
                            return@AnimatedContent
                        }
                        val section = shown.section
                        val setPageActions: (List<ShellActionItem>) -> Unit = { actions ->
                            // The page fading out must not overwrite the incoming page's actions.
                            if (section == currentSection) setActions(actions)
                        }
                        pageStates.SaveableStateProvider(section.name) {
                            Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                                if (section in shellAppsDestinations() || (shown.libraryChild && section in shellTemplateSections())) {
                                    ShellSubpageHeader(
                                        title = settingsPageTitle?.takeIf { section == AppSection.Settings }
                                            ?: DockItem.entries.firstOrNull { it.section == section }?.title(hubWords)
                                            ?: section.shellTitle(shell),
                                        onBack = { backDispatcher?.onBackPressed() ?: goBack() },
                                        trailing = {
                                            if (currentActions.isNotEmpty() && section == currentSection) {
                                                ShellRoundButton(
                                                    iconRes = R.drawable.ic_ui_more_horiz,
                                                    contentDescription = shell.more,
                                                    onClick = { showActionSheet = true },
                                                    testTag = "HermesShellPageActions",
                                                )
                                            }
                                        },
                                    )
                                }
                                ShellDeferredPage(
                                    immediate = section == AppSection.Hermes,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                ) {
                                when (section) {
                            AppSection.Hermes -> {
                                val authViewModel: AuthViewModel = viewModel()
                                val chatViewModel: ChatViewModel = viewModel()
                                ChatScreen(
                                    modifier = Modifier.fillMaxSize(),
                                    viewModel = chatViewModel,
                                    keywordHighlightingEnabled = shellSettings.keywordHighlightingEnabled,
                                    aboveTabBar = true,
                                    authViewModel = authViewModel,
                                    onNavigateToSection = ::navigateToSection,
                                    onContextActionsChanged = setPageActions,
                                    onOpenContextActions = { showActionSheet = true },
                                    onOpenAgentProfile = { agent ->
                                        agentPageTab = AgentPageTab.Approvals
                                        agentPageId = agent.id
                                    },
                                    onOpenGroupDetails = { id -> groupEditorId = id },
                                    onApplyProvider = ::applyProvider,
                                    onApplyModel = ::applyModel,
                                    onOpenSettingsPage = ::openSettingsPage,
                                    onOpenMenu = { menuScope.launch { drawerState.open() } },
                                )
                            }

                            AppSection.History -> {
                                val chatViewModel: ChatViewModel = viewModel()
                                val agentsViewModel: AgentsViewModel = viewModel()
                                val agents by agentsViewModel.agents.collectAsState()
                                val chatState by chatViewModel.uiState.collectAsState()
                                DisposableEffect(chatViewModel) {
                                    chatViewModel.showHistory()
                                    onDispose { chatViewModel.hideHistory() }
                                }
                                ConversationHistoryList(
                                    summaries = chatState.conversationSummaries,
                                    onOpenConversation = { id ->
                                        chatViewModel.openConversation(id)
                                        navigateToSection(AppSection.Hermes)
                                    },
                                    onStartNew = {
                                        chatViewModel.startNewConversation(AgentProfile.MAIN_ID)
                                        navigateToSection(AppSection.Hermes)
                                    },
                                    agents = agents,
                                    onOpenAgent = { agent ->
                                        chatViewModel.openAgentChat(agent.id)
                                        navigateToSection(AppSection.Hermes)
                                    },
                                    onEditAgent = { agent -> agentEditorId = agent.id },
                                    onNewAgent = { agentEditorId = "" },
                                    onNewGroup = { groupEditorId = "" },
                                    onEditGroup = { group -> groupEditorId = group.id },
                                    actions = conversationActions,
                                    bottomClearance = ShellBottomClearance,
                                    modifier = Modifier.fillMaxSize(),
                                    calls = CallsUi(
                                        records = remember(callsRevision) { CallLogStore(context).list() },
                                        onCallAgent = { agent -> callingAgentId = agent.id },
                                        onPersonCalled = { name, number ->
                                            CallLogStore(context).add(
                                                CallRecord(
                                                    id = java.util.UUID.randomUUID().toString(),
                                                    kind = CallKind.Person,
                                                    target = number,
                                                    name = name,
                                                    startedAtEpochMs = System.currentTimeMillis(),
                                                ),
                                            )
                                            callsRevision++
                                        },
                                    ),
                                )
                            }

                            AppSection.Ideas -> {
                                val chatViewModel: ChatViewModel = viewModel()
                                IdeasScreen(
                                    modifier = Modifier.fillMaxSize(),
                                    bottomClearance = ShellBottomClearance,
                                    onSendPrompt = { prompt ->
                                        // An idea is a request to one agent, not to a whole group.
                                        if (chatViewModel.participantsFor(chatViewModel.uiState.value.activeConversationId).isGroup &&
                                            !chatViewModel.uiState.value.isSending
                                        ) {
                                            chatViewModel.startNewConversation(AgentProfile.MAIN_ID)
                                        }
                                        val chatNow = chatViewModel.uiState.value
                                        if (chatNow.isSending || chatNow.input.isNotBlank() || chatNow.attachments.isNotEmpty()) {
                                            chatViewModel.setStatus(shell.ideaBlocked)
                                        } else {
                                            chatViewModel.sendQuickPrompt(prompt)
                                        }
                                        navigateToSection(AppSection.Hermes)
                                    },
                                )
                            }

                            AppSection.Hub -> {
                                val agentsViewModel: AgentsViewModel = viewModel()
                                val agents by agentsViewModel.agents.collectAsState()
                                val chatState by brainChat.uiState.collectAsState()
                                val events by brainData.calendarEvents.collectAsState()
                                ShortcutsScreen(
                                    shortcuts = shortcuts,
                                    templates = templates,
                                    agents = agents,
                                    conversations = chatState.conversationSummaries,
                                    events = events,
                                    bottomClearance = ShellBottomClearance,
                                    onOpen = ::openShortcut,
                                    onChange = { updated ->
                                        shortcuts = updated
                                        shortcutStore.save(updated)
                                    },
                                    onOpenCalendar = { openDockItem(DockItem.Calendar) },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            AppSection.Accounts -> {
                                val authViewModel: AuthViewModel = viewModel()
                                AuthScreen(
                                    modifier = Modifier.fillMaxSize(),
                                    viewModel = authViewModel,
                                    extraBottomSpacing = ShellBottomClearance,
                                    onOpenSettings = { navigateToSection(AppSection.Settings) },
                                    onContextActionsChanged = setPageActions,
                                )
                            }

                            AppSection.NousPortal -> {
                                val portalViewModel: NousPortalViewModel = viewModel()
                                NousPortalScreen(
                                    modifier = Modifier.fillMaxSize(),
                                    viewModel = portalViewModel,
                                    extraBottomSpacing = ShellBottomClearance,
                                    onContextActionsChanged = setPageActions,
                                )
                            }

                            AppSection.Device, AppSection.Terminal -> {
                                com.mobilefork.hermesagent.ui.device.PhoneTerminalScreen(
                                    startOnTerminal = section == AppSection.Terminal,
                                    extraBottomSpacing = ShellBottomClearance,
                                    onContextActionsChanged = setPageActions,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            AppSection.Kanban -> {
                                val chatState by brainChat.uiState.collectAsState()
                                GoalsScreen(
                                    agentName = remember(chatState.activeConversationId) {
                                        brainChat.participantsFor(chatState.activeConversationId).agent.name
                                    },
                                    onAskAgent = { askAgent(it) },
                                    modifier = Modifier.fillMaxSize(),
                                    extraBottomSpacing = ShellBottomClearance,
                                    showTitle = !shown.libraryChild,
                                )
                            }

                            AppSection.Settings -> {
                                val settingsViewModel: SettingsViewModel = viewModel()
                                LaunchedEffect(settingsViewModel) {
                                    settingsViewModel.reload()
                                }
                                SettingsScreen(
                                    modifier = Modifier.fillMaxSize(),
                                    viewModel = settingsViewModel,
                                    extraBottomSpacing = ShellBottomClearance,
                                    onContextActionsChanged = setPageActions,
                                    onSettingsChanged = ::refreshShellSettings,
                                    onOpenOnboarding = { onboardingOpen = true },
                                    onOpenSection = ::navigateToSection,
                                    onPageTitleChanged = { title -> if (section == currentSection) settingsPageTitle = title },
                                    initialPage = settingsInitialPage,
                                )
                            }
                        }
                                }
                            }
                        }
                    }
                }
                // Automations and the agent's own page lie over the pages and under the bar, which stays at hand.
                CompositionLocalProvider(LocalShellBottomEdge provides overlayEdge) {
                    ShellOverlay(agentPageId) { id ->
                        val chatState by brainChat.uiState.collectAsState()
                        val agentsViewModel: AgentsViewModel = viewModel()
                        AgentPage(
                            agentId = id,
                            viewModel = agentsViewModel,
                            working = chatState.isSending && remember(chatState.activeConversationId) {
                                brainChat.participantsFor(chatState.activeConversationId).agent.id == id
                            },
                            tab = agentPageTab,
                            onTabChange = { agentPageTab = it },
                            onTakeBrowserControl = AgentBrowser::takeControl,
                            onOpenModels = {
                                agentPageId = null
                                openSettingsPage(com.mobilefork.hermesagent.ui.settings.SettingsPage.Models)
                            },
                            onOpenAutomation = { automationTarget = it },
                            onClose = { agentPageId = null },
                        )
                    }
                    val askedAutomation by Automations.openRequests.collectAsState()
                    LaunchedEffect(askedAutomation) {
                        val (id, routine) = askedAutomation ?: return@LaunchedEffect
                        automationTarget = if (routine) AutomationTarget.routine(id) else AutomationTarget.workflow(id)
                        Automations.openRequests.value = null
                    }
                    ShellOverlay(Unit.takeIf { automationTarget != null }) {
                        AutomationsPage(
                            target = automationTarget ?: AutomationTarget.HOME,
                            onTarget = { automationTarget = it },
                            onClose = { automationTarget = null },
                            onOpenConversation = { id ->
                                automationTarget = null
                                agentPageId = null
                                brainChat.openConversation(id)
                                navigateToSection(AppSection.Hermes)
                            },
                            onTeachInBrowser = { teachBrowserOpen = true },
                            taught = taughtRoutine,
                            host = AssistHost(
                                onPickModel = { provider, model -> if (applyProvider(provider)) applyModel(model) },
                                onOpenSettingsPage = { page -> automationTarget = null; openSettingsPage(page) },
                                onOpenAccounts = { automationTarget = null; navigateToSection(AppSection.Accounts) },
                            ),
                        )
                    }
                }
                // A page dissolves just above the bar's buttons, so nothing shows between or under them.
                ShellBarVeil(Modifier.align(Alignment.BottomCenter), edge = if (overlayOpen) overlayEdge else LocalShellBottomEdge.current)
                val selectedDock = if (overlayOpen) null else destination.dockKey(barItems)?.let { DockEntry(it) }
                ShellTabBar(
                    items = barItems,
                    selected = selectedDock,
                    onSelect = { entry ->
                        automationTarget = null
                        agentPageId = null
                        openDockEntry(entry)
                    },
                    onEdit = { dockEditorOpen = true },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = ShellPageMargin)
                        .padding(bottom = ShellTabBarBottomGap),
                )
                // Over the chat and up to the window's edge, but never over the message box or the bar.
                com.mobilefork.hermesagent.ui.chat.LiveStage(
                    stage = liveStage,
                    visible = currentSection == AppSection.Hermes && brainPageName == null && !overlayOpen,
                )
                ShellOverlay(callingAgentId) { id ->
                    val callee = remember(id) { AgentStore(context).list().firstOrNull { it.id == id } }
                    if (callee == null) {
                        callingAgentId = null
                    } else {
                        AgentCallHost(
                            agent = callee,
                            chat = brainChat,
                            languageTag = shellSettings.languageTag,
                            onClose = { callingAgentId = null },
                            onCallLogged = { callsRevision++ },
                        )
                    }
                }
                val browserAgent = remember(agentPageId, browserControl) {
                    AgentStore(context).list().firstOrNull { it.id == agentPageId }
                        ?: brainChat.participantsFor(brainChat.uiState.value.activeConversationId).agent
                }
                ShellOverlay(Unit.takeIf { browserControl == BrowserControl.Person }) {
                    AgentBrowserControlPage(
                        agent = browserAgent,
                        onHandBack = AgentBrowser::handBack,
                        onClose = {
                            agentPageId = null
                            AgentBrowser.handBack()
                        },
                    )
                }
                ShellOverlay(Unit.takeIf { teachBrowserOpen }) {
                    com.mobilefork.hermesagent.ui.teach.TeachBrowserHost(
                        onClose = { teachBrowserOpen = false },
                        onSchedule = { task, note ->
                            taughtRoutine = TaughtTasks.save(context, task).asRoutine(note)
                            teachBrowserOpen = false
                            automationTarget = AutomationTarget.TAUGHT
                        },
                        onLearn = { task, note ->
                            teachBrowserOpen = false
                            automationTarget = null
                            learnShownTask(task, note)
                        },
                    )
                }
                }
                }
                // Over every page, under the phone's own line of signal and battery, and never on the first-run guide.
                if (!onboardingOpen) {
                    TopIslandHost(
                        state = island,
                        chat = brainChat,
                        languageTag = shellSettings.languageTag,
                        chatOnScreen = currentSection == AppSection.Hermes && brainPageName == null && !overlayOpen && !teachBrowserOpen,
                        automationOnScreen = automationTarget,
                        quiet = callingAgentId != null || agentPageId != null || teachBrowserOpen || browserControl == BrowserControl.Person,
                        mayAsk = !(agentPageId != null && agentPageTab == AgentPageTab.Approvals && automationTarget == null),
                        covered = drawerState.targetValue == DrawerValue.Open,
                        onOpen = ::openIslandTarget,
                    )
                }
                ShellOverlay(Unit.takeIf { onboardingOpen }) {
                    OnboardingScreen(
                        settingsViewModel = viewModel(),
                        onLanguageChanged = ::refreshShellSettings,
                        onFinished = {
                            onboardingOpen = false
                            refreshShellSettings()
                        },
                    )
                }
            }
            }

            if (dockEditorOpen) {
                val dockProjects by brainData.workspaces.collectAsState()
                val dockPages by brainData.libraryItems.collectAsState()
                DockEditorSheet(
                    items = dockItems,
                    templates = templates,
                    projects = dockProjects.map { DockEntry.project(it.id, it.name) },
                    pages = dockPages.filter { it.title.isNotBlank() }.map { DockEntry.page(it.id, it.title) },
                    onChange = { updated ->
                        dockItems = updated
                        dockStore.save(updated)
                    },
                    onReset = {
                        dockItems = DockEntry.Default
                        dockStore.save(DockEntry.Default)
                    },
                    onDismiss = { dockEditorOpen = false },
                )
            }

            agentEditorId?.let { editingId ->
                val agentsViewModel: AgentsViewModel = viewModel()
                val chatViewModel: ChatViewModel = viewModel()
                AgentEditorSheet(
                    agentId = editingId,
                    viewModel = agentsViewModel,
                    onDismiss = { agentEditorId = null },
                    onOpenModels = { openSettingsPage(com.mobilefork.hermesagent.ui.settings.SettingsPage.Models) },
                    onSaved = { agent, isNew ->
                        agentEditorId = null
                        if (isNew && !chatViewModel.uiState.value.isSending) {
                            chatViewModel.openAgentChat(agent.id)
                            navigateToSection(AppSection.Hermes)
                        }
                    },
                )
            }

            groupEditorId?.let { editingId ->
                val agentsViewModel: AgentsViewModel = viewModel()
                val chatViewModel: ChatViewModel = viewModel()
                val isNew = editingId.isBlank()
                val existing = remember(editingId) { chatViewModel.participantsFor(editingId) }
                val storedIds = remember(editingId) {
                    chatViewModel.uiState.value.conversationSummaries.firstOrNull { it.id == editingId }?.memberIds.orEmpty()
                }
                key(editingId) {
                    GroupEditorSheet(
                        isNew = isNew,
                        initialName = if (isNew) "" else existing.groupName,
                        initialMemberIds = existing.members.map { it.id }.ifEmpty { storedIds },
                        initialAvatarPath = if (isNew) "" else existing.groupAvatarPath,
                        viewModel = agentsViewModel,
                        onDismiss = { groupEditorId = null },
                        onSave = { name, memberIds, avatarPath ->
                            groupEditorId = null
                            if (isNew) {
                                chatViewModel.createGroup(name, memberIds, avatarPath)
                                navigateToSection(AppSection.Hermes)
                            } else {
                                chatViewModel.updateGroup(editingId, name, memberIds, avatarPath)
                            }
                        },
                        onDelete = {
                            groupEditorId = null
                            chatViewModel.deleteConversation(editingId)
                        },
                    )
                }
            }

            if (showActionSheet && currentActions.isNotEmpty()) {
                ContextActionSheet(
                    section = currentSection,
                    actions = currentActions,
                    onDismiss = { showActionSheet = false },
                )
            }
        }
    }
}

/**
 * Gives the tap and the cross-fade their first frame before a heavy page composes, so a tab
 * switch answers at once. The frame is empty: no placeholder text flashes by.
 */
@Composable
private fun ShellDeferredPage(
    immediate: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var ready by remember { mutableStateOf(immediate) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        ready = true
    }
    Box(modifier = modifier) {
        if (ready) content()
    }
}

@Composable
private fun HermesSetupScreen(
    uiState: BootUiState,
    onRetry: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenPortal: () -> Unit,
    onOpenDevice: () -> Unit,
    onOpenSettings: () -> Unit,
    onContextActionsChanged: (List<ShellActionItem>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalHermesStrings.current
    LaunchedEffect(uiState.ready, uiState.error, uiState.status) {
        onContextActionsChanged(
            listOf(
                ShellActionItem(
                    label = strings.accounts.ifBlank { "Accounts" },
                    description = strings.accountsActionDescription(),
                    iconRes = R.drawable.ic_nav_accounts,
                    onClick = onOpenAccounts,
                ),
                ShellActionItem(
                    label = strings.settings.ifBlank { "Settings" },
                    description = strings.settingsActionDescription(),
                    iconRes = R.drawable.ic_nav_settings,
                    onClick = onOpenSettings,
                ),
                // label = "Provider Portal"
                ShellActionItem(
                    label = strings.portalTitle.ifBlank { "Provider Portal" },
                    description = strings.portalActionDescription(),
                    iconRes = R.drawable.ic_nav_portal,
                    onClick = onOpenPortal,
                ),
                // label = "Device"
                ShellActionItem(
                    label = strings.sectionDevice.ifBlank { "Device" },
                    description = strings.deviceActionDescription(),
                    iconRes = R.drawable.ic_nav_device,
                    onClick = onOpenDevice,
                ),
            )
        )
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(id = R.drawable.agent_logo),
            contentDescription = strings.hermesLogoDescription,
            modifier = Modifier.size(72.dp),
        )
        Text(strings.bootStatusText(uiState.status), style = MaterialTheme.typography.headlineSmall)
        if (uiState.baseUrl.isNotBlank()) {
            Text(uiState.baseUrl, style = MaterialTheme.typography.bodySmall)
        }
        if (uiState.probeResult.isNotBlank()) {
            Text(uiState.probeResult, style = MaterialTheme.typography.bodySmall)
        }
        if (uiState.error.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                shape = MaterialTheme.shapes.large,
            ) {
                Text(
                    text = uiState.error,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
        Button(onClick = onRetry) {
            Text(strings.retryHermes())
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.large,
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(strings.gettingStartedTitle(), style = MaterialTheme.typography.titleMedium)
                Text(strings.gettingStartedStep(1))
                Text(strings.gettingStartedStep(2))
                Text(strings.gettingStartedStep(3))
                Text(strings.gettingStartedStep(4))
            }
        }
    }
}
