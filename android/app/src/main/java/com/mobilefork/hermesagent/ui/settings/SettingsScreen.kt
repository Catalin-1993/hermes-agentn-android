@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mobilefork.hermesagent.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AppSettings
import com.mobilefork.hermesagent.data.ProviderPresets
import com.mobilefork.hermesagent.island.Island
import com.mobilefork.hermesagent.ui.i18n.AppLanguage
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.ShellStrings
import com.mobilefork.hermesagent.ui.i18n.UiLanguage
import com.mobilefork.hermesagent.ui.i18n.hermesStringsFor
import com.mobilefork.hermesagent.ui.i18n.normalizeUiLanguageTag
import com.mobilefork.hermesagent.ui.i18n.playEditionSummary
import com.mobilefork.hermesagent.ui.i18n.shellStringsFor
import com.mobilefork.hermesagent.ui.shell.AppSection
import com.mobilefork.hermesagent.ui.shell.ShellActionItem
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowDividerInset
import com.mobilefork.hermesagent.ui.shell.ShellRowValue
import com.mobilefork.hermesagent.ui.shell.ShellSubpageHeader
import com.mobilefork.hermesagent.ui.shell.ShellTextTabs
import com.mobilefork.hermesagent.ui.shell.shellPageSlide
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import com.mobilefork.hermesagent.ui.theme.Switch
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.canvasShader
import com.mobilefork.hermesagent.ui.theme.hermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.readableOn

/** Lets another screen open a given tab of the Models page. */
object SettingsNavigation {
    const val MODELS_TAB_VOICE = 2

    /** Read once by the Settings screen, then cleared. */
    var requestedModelsTab: Int? by androidx.compose.runtime.mutableStateOf(null)

    fun showVoiceModels() {
        requestedModelsTab = MODELS_TAB_VOICE
    }
}

enum class SettingsPage(val route: String, val label: String) {
    Overview("/settings", "General"),
    Models("/settings/models", "Models"),
    Theme("/settings/theme", "Theme"),
    Tools("/settings/tools", "Tools"),
    Memory("/settings/memory", "Memory"),
    Privacy("/settings/privacy", "Privacy and safety"),
}

internal val appearanceCardShapes = listOf("rounded", "soft", "square")

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(),
    extraBottomSpacing: Dp = 0.dp,
    onContextActionsChanged: (List<ShellActionItem>) -> Unit = {},
    onSettingsChanged: () -> Unit = {},
    onOpenSection: (AppSection) -> Unit = {},
    onPageTitleChanged: (String?) -> Unit = {},
    showPageHeader: Boolean = false,
    initialPage: SettingsPage? = null,
    onOpenOnboarding: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    // Settings content follows the selected language immediately (source of truth = uiState),
    // so the page retranslates even before shell CompositionLocal catches up.
    val strings = hermesStringsFor(AppLanguage.fromTag(uiState.languageTag))
    val shell = shellStringsFor(uiState.languageTag)
    val modelWords = remember(shell) { com.mobilefork.hermesagent.ui.i18n.ModelWords(shell.extra.mkLanguage) }
    val selectedPreset = ProviderPresets.find(uiState.provider)
    val selectedProviderLabel = strings.providerDisplayLabel(
        uiState.provider,
        selectedPreset?.label ?: uiState.provider,
    )
    // No page selected is the settings list; a selected page opens on top of it.
    var modelsTab by rememberSaveable { mutableIntStateOf(0) }
    // Another screen (the microphone's "download a speech model") can ask for a tab of the Models page.
    val requestedModelsTab = SettingsNavigation.requestedModelsTab
    LaunchedEffect(requestedModelsTab) {
        if (requestedModelsTab != null) {
            modelsTab = requestedModelsTab
            SettingsNavigation.requestedModelsTab = null
        }
    }
    var selectedPageName by rememberSaveable(initialPage) { mutableStateOf(initialPage?.name) }
    val selectedPage = SettingsPage.entries.firstOrNull { it.name == selectedPageName }
    // A page opened directly from elsewhere leaves through the shell, back to where it came from.
    BackHandler(enabled = selectedPage != null && initialPage == null) { selectedPageName = null }
    SideEffect { onPageTitleChanged(selectedPage?.let { settingsPageTitle(it, shell) }) }

    val listState = rememberLazyListState()
    val listScope = rememberCoroutineScope()
    // Selecting a settings destination always exposes its first action, not the old scroll offset.
    LaunchedEffect(selectedPage, modelsTab) {
        listState.scrollToItem(0)
    }

    SideEffect {
        onContextActionsChanged(emptyList())
    }

    // Snapshot existing runtime state once; do not cold-start on every recomposition.
    LaunchedEffect(Unit) {
        viewModel.refreshAgentEndpoint(forceStart = false)
    }

    CompositionLocalProvider(LocalHermesStrings provides strings, LocalShellStrings provides shell) {
    com.mobilefork.hermesagent.ui.theme.HermesTouch {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            androidx.compose.animation.AnimatedContent(
                targetState = selectedPage,
                transitionSpec = { shellPageSlide(forward = targetState != null) },
                label = "settingsPage",
            ) { selectedPage ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                if (selectedPage == null) {
                    SettingsHome(
                        providerLabel = selectedProviderLabel,
                        modelName = uiState.model,
                        extraBottomSpacing = extraBottomSpacing,
                        onOpenPage = { page -> selectedPageName = page.name },
                        onOpenMemory = { selectedPageName = SettingsPage.Memory.name },
                        onOpenSection = onOpenSection,
                        onOpenOnboarding = onOpenOnboarding,
                    )
                } else Column(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize()
                        .imePadding()
                        // No margin at the bottom: pages run on under the tab bar's veil and end in their own room.
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (showPageHeader && selectedPage != null) {
                        ShellSubpageHeader(
                            title = settingsPageTitle(selectedPage, shell),
                            onBack = { selectedPageName = null },
                        )
                    }
                    if (selectedPage == SettingsPage.Models) {
                        // Pinned above the list so switching tabs never needs a scroll back up.
                        ShellTextTabs(
                            options = listOf(shell.modelsTabCloud, shell.modelsTabLocal, shell.modelsTabVoice, shell.modelsTabAdvanced),
                            selectedIndex = modelsTab,
                            onSelect = { modelsTab = it },
                            testTagPrefix = "HermesModelsTab",
                        )
                    }
                    // The Marketplace scrolls on its own, under a search bar that floats over it.
                    if (selectedPage == SettingsPage.Tools && !com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) {
                        MarketplacePage(
                            onOpenSection = onOpenSection,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            advanced = {
                                SettingsDisclosure(
                                    sectionId = "ToolSettings-mcp",
                                    title = "MCP",
                                    summary = shell.toolsMcpSummary,
                                ) {
                                    McpSettingsSection(selectedProviderId = uiState.provider)
                                }
                                SettingsDisclosure(
                                    sectionId = "ToolSettings-routing",
                                    title = shell.toolsRoutingTitle,
                                    summary = shell.toolsRoutingSummary,
                                ) {
                                    ToolProfileCard()
                                }
                            },
                        )
                    } else LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("HermesSettingsContentList"),
                        contentPadding = PaddingValues(bottom = extraBottomSpacing + 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                    if (selectedPage == SettingsPage.Privacy) {
                    item {
                        com.mobilefork.hermesagent.ui.privacy.PrivacySafetyCard(strings)
                    }
                    item {
                        OfflineAirplaneCard(
                            enabled = uiState.offlineAirplaneMode,
                            onChange = viewModel::updateOfflineAirplaneMode,
                            strings = strings,
                        )
                    }
                    item(key = "diagnostic-export") {
                        com.mobilefork.hermesagent.ui.diagnostics.DiagnosticsExportCard()
                    }
                    }
                    if (selectedPage == SettingsPage.Overview) {
                    item {
                        AgentPersonaCard(
                            customSystemPrompt = uiState.customSystemPrompt,
                            onPromptChange = viewModel::updateCustomSystemPrompt,
                            onSave = viewModel::saveAgentPersona,
                            onClear = viewModel::clearAgentPersona,
                            strings = strings,
                        )
                    }
                    item {
                        SettingsHelpCard(providerLabel = selectedProviderLabel, strings = strings)
                    }
                    }
                    if (selectedPage == SettingsPage.Theme) {
                    item {
                        LanguagePickerCard(
                            currentLanguageTag = uiState.languageTag,
                            onSelectLanguage = { language ->
                                viewModel.selectUiLanguage(language)
                                onSettingsChanged()
                            },
                            strings = strings,
                        )
                    }
                    item {
                        AppearanceCard(
                            keywordHighlightingEnabled = uiState.keywordHighlightingEnabled,
                            themePrimaryHex = uiState.themePrimaryHex,
                            themeSecondaryHex = uiState.themeSecondaryHex,
                            themeBackgroundHex = uiState.themeBackgroundHex,
                            themeSurfaceHex = uiState.themeSurfaceHex,
                            themeSurfaceVariantHex = uiState.themeSurfaceVariantHex,
                            themeCardShape = uiState.themeCardShape,
                            uiFontScale = uiState.uiFontScale,
                            onKeywordHighlightingChange = viewModel::updateKeywordHighlighting,
                            onPrimaryHexChange = viewModel::updateThemePrimaryHex,
                            onSecondaryHexChange = viewModel::updateThemeSecondaryHex,
                            onBackgroundHexChange = viewModel::updateThemeBackgroundHex,
                            onSurfaceHexChange = viewModel::updateThemeSurfaceHex,
                            onSurfaceVariantHexChange = viewModel::updateThemeSurfaceVariantHex,
                            onCardShapeChange = viewModel::updateThemeCardShape,
                            onUiFontScaleChange = viewModel::updateUiFontScale,
                            onApplyPreset = viewModel::applyThemePreset,
                            onSaveAppearance = {
                                viewModel.saveAppearance()
                                onSettingsChanged()
                            },
                            strings = strings,
                        )
                    }
                    }
                    if (selectedPage == SettingsPage.Models) {
                    if (modelsTab == 0) {
                    if (com.mobilefork.hermesagent.freemodels.FreeModels.available) {
                        item(key = "model-free") {
                            FreeModelsCard(
                                active = uiState.provider == com.mobilefork.hermesagent.freemodels.FreeModels.PROVIDER &&
                                    uiState.onDeviceBackend == "none",
                                languageTag = shell.extra.mkLanguage,
                                model = androidx.lifecycle.viewmodel.compose.viewModel(),
                                auth = androidx.lifecycle.viewmodel.compose.viewModel(),
                                onUse = {
                                    viewModel.updateProvider(com.mobilefork.hermesagent.freemodels.FreeModels.PROVIDER)
                                    viewModel.save()
                                },
                            )
                        }
                    }
                    item(key = "model-provider") {
                        OwnKeyModels(
                            status = uiState.status,
                            words = modelWords,
                            strings = strings,
                            actions = remember(viewModel) {
                                ProviderActions(
                                    use = viewModel::useProvider,
                                    openKeyPage = viewModel::openProviderKeyPage,
                                    copyKeyPage = viewModel::copyProviderKeyPage,
                                    checkKeyPage = viewModel::checkProviderKeyPage,
                                    importCredential = viewModel::importSavedProviderCredential,
                                )
                            },
                        )
                    }
                    }
                    if (modelsTab == 1) {
                    item(key = "model-picker") {
                        LocalModelDownloadsSection(
                            dataSaverMode = uiState.dataSaverMode,
                            offlineAirplaneMode = uiState.offlineAirplaneMode,
                            onDataSaverModeChange = viewModel::updateDataSaverMode,
                            selectedBackend = uiState.onDeviceBackend,
                            onRuntimeFlavorSelected = viewModel::syncOnDeviceBackendWithRuntimeFlavor,
                            onRequiredLlamaCppRuntimeLane = viewModel::syncPersistedRequiredLlamaCppRuntimeLane,
                            onCompletedDownloadReady = viewModel::startAcceptedLocalRuntimeHandoff,
                            runtimeStatus = uiState.status,
                        )
                    }
                    }
                    if (modelsTab == SettingsNavigation.MODELS_TAB_VOICE) {
                    item(key = "model-voice") {
                        VoiceModels(modelWords, shell.extra.mkLanguage)
                    }
                    }
                    if (modelsTab == 3) {
                    item(key = "model-advanced") {
                        AdvancedModels(uiState, viewModel, modelWords, strings)
                    }
                    }
                    }
                    if (selectedPage == SettingsPage.Memory && !com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) {
                    item {
                        LocalMemorySection()
                    }
                    }
                    // The models on this phone and the voices say how they are doing in their own rows.
                    if (uiState.status.isNotBlank() && !(selectedPage == SettingsPage.Models && modelsTab in 1..2)) {
                        item {
                            SelectionContainer { Text(uiState.status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                        }
                    }
                    }
                }
            }
            }
        }
    }
    }
}

internal fun settingsPageTitle(page: SettingsPage, shell: ShellStrings): String = when (page) {
    SettingsPage.Overview -> shell.settingsPersonalization
    SettingsPage.Models -> shell.settingsModels
    SettingsPage.Theme -> shell.settingsAppearance
    SettingsPage.Tools -> shell.extra.capTitle
    SettingsPage.Memory -> shell.settingsMemory
    SettingsPage.Privacy -> shell.settingsAccess
}

@Composable
private fun SettingsHome(
    providerLabel: String,
    modelName: String,
    extraBottomSpacing: Dp,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenMemory: () -> Unit,
    onOpenSection: (AppSection) -> Unit,
    onOpenOnboarding: () -> Unit = {},
) {
    val shell = LocalShellStrings.current
    val playEdition = com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION
    // Every row opens a page, so every row ends in the same chevron, after what the page is set to.
    @Composable
    fun SettingsRow(title: String, iconRes: Int, tag: String, value: String = "", onClick: () -> Unit) = ShellListRow(
        title = title,
        modifier = Modifier.heightIn(min = 60.dp).testTag(tag),
        titleStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
        onClick = onClick,
        leading = { Icon(painterResource(iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(27.dp)) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (value.isNotBlank()) ShellRowValue(value)
                ShellChevron()
            }
        },
    )
    BoxWithConstraints(Modifier.widthIn(max = 920.dp).fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            // On a tall screen the rows stand in the middle of the page; on a short one they scroll.
            .heightIn(min = maxHeight)
            .padding(horizontal = ShellPageMargin + 12.dp)
            .padding(bottom = extraBottomSpacing)
            .testTag("HermesSettingsHome"),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        // The app's name, then the person using it, with their own picture.
        ShellGroup {
            val context = androidx.compose.ui.platform.LocalContext.current
            val answers = remember { com.mobilefork.hermesagent.data.OnboardingStore(context).answers() }
            val revision by com.mobilefork.hermesagent.data.AgentStore.revision.collectAsState()
            ShellListRow(
                title = shell.agentName,
                subtitle = answers.userName.ifBlank {
                    listOf(providerLabel, modelName).filter { it.isNotBlank() }
                        .joinToString(" · ").ifBlank { shell.noModelSelected }
                },
                modifier = Modifier.testTag("HermesSettingsProfile"),
                titleStyle = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp),
                subtitleStyle = MaterialTheme.typography.bodyLarge,
                onClick = onOpenOnboarding,
                leading = {
                    val own = answers.userAvatar
                    val shown = remember(revision, own, answers.userName) {
                        if (own.isBlank()) com.mobilefork.hermesagent.data.AgentStore(context).main()
                        else com.mobilefork.hermesagent.data.AgentProfile(
                            id = "you", name = answers.userName.ifBlank { "?" }, avatarPath = own,
                        )
                    }
                    com.mobilefork.hermesagent.ui.agents.AgentAvatar(agent = shown, size = 72.dp)
                },
                trailing = { ShellChevron() },
            )
        }
        ShellGroup {
            SettingsRow(shell.settingsModels, R.drawable.ic_set_model, "HermesSettingsPage_Models", value = modelName.substringAfterLast('/')) { onOpenPage(SettingsPage.Models) }
            SettingsRow(shell.settingsPersonalization, R.drawable.ic_set_sliders, "HermesSettingsPage_Overview") { onOpenPage(SettingsPage.Overview) }
            // Play has no memory tools, capabilities, device or terminal page.
            if (!playEdition) SettingsRow(shell.settingsMemory, R.drawable.ic_set_memory, "HermesSettingsMemory", onClick = onOpenMemory)
        }
        if (!playEdition) {
            ShellGroup {
                SettingsRow(shell.extra.capTitle, R.drawable.ic_set_bolt, "HermesSettingsPage_Tools") { onOpenPage(SettingsPage.Tools) }
                SettingsRow(shell.extra.setPhoneTerminal, R.drawable.ic_app_phone, "HermesSettingsSystem") { onOpenSection(AppSection.Device) }
            }
        }
        ShellGroup {
            SettingsRow(shell.settingsAppearance, R.drawable.ic_set_palette, "HermesSettingsPage_Theme") { onOpenPage(SettingsPage.Theme) }
            SettingsRow(shell.settingsAccess, R.drawable.ic_set_shield, "HermesSettingsPage_Privacy") { onOpenPage(SettingsPage.Privacy) }
        }
        // The Play edition updates through Google Play, so it has no updater of its own.
        if (!playEdition) {
            // The updater's first line is the version, so the plain version text is not repeated.
            AppUpdateCard()
        } else {
            Text(
                text = shell.version(com.mobilefork.hermesagent.BuildConfig.VERSION_NAME),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = LocalHermesGlassTokens.current.mutedText,
                textAlign = TextAlign.Center,
            )
        }
    }
    }
}

@Composable
private fun AgentPersonaCard(
    customSystemPrompt: String,
    onPromptChange: (String) -> Unit,
    onSave: () -> Unit,
    onClear: () -> Unit,
    strings: com.mobilefork.hermesagent.ui.i18n.HermesStrings,
) {
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = shell.personaTitle,
            style = MaterialTheme.typography.labelMedium,
            color = glass.mutedText,
            modifier = Modifier.padding(start = 4.dp),
        )
        ShellGroupCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(shell.personaBody, style = MaterialTheme.typography.bodyMedium, color = glass.mutedText)
                OutlinedTextField(
                    value = customSystemPrompt,
                    onValueChange = onPromptChange,
                    label = { Text(strings.customSystemPromptLabel()) },
                    placeholder = { Text(strings.customSystemPromptPlaceholder()) },
                    modifier = Modifier.fillMaxWidth().testTag("AgentPersonaPrompt"),
                    minLines = 3,
                    maxLines = 8,
                )
                Text(
                    strings.characterCount(customSystemPrompt.length, AppSettings.MAX_CUSTOM_SYSTEM_PROMPT_CHARS),
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.mutedText,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(
                        modifier = Modifier.testTag("ClearAgentPersonaButton"),
                        onClick = onClear,
                        enabled = customSystemPrompt.isNotBlank(),
                    ) { Text(strings.clearLabel()) }
                    Button(modifier = Modifier.testTag("SaveAgentPersonaButton"), onClick = onSave) {
                        Text(strings.savePersonaLabel())
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceCard(
    keywordHighlightingEnabled: Boolean,
    themePrimaryHex: String,
    themeSecondaryHex: String,
    themeBackgroundHex: String,
    themeSurfaceHex: String,
    themeSurfaceVariantHex: String,
    themeCardShape: String,
    uiFontScale: Float,
    onKeywordHighlightingChange: (Boolean) -> Unit,
    onPrimaryHexChange: (String) -> Unit,
    onSecondaryHexChange: (String) -> Unit,
    onBackgroundHexChange: (String) -> Unit,
    onSurfaceHexChange: (String) -> Unit,
    onSurfaceVariantHexChange: (String) -> Unit,
    onCardShapeChange: (String) -> Unit,
    onUiFontScaleChange: (Float) -> Unit,
    onApplyPreset: (AppearanceThemePreset) -> Unit,
    onSaveAppearance: () -> Unit,
    strings: com.mobilefork.hermesagent.ui.i18n.HermesStrings,
) {
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    Column(
        modifier = Modifier.fillMaxWidth().testTag("HermesAppearanceCard"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = shell.appearanceThemeSection,
            modifier = Modifier.padding(start = 4.dp).testTag("HermesAppearanceCardTop"),
            style = MaterialTheme.typography.labelMedium,
            color = glass.mutedText,
        )
        ShellGroupCard {
            appearanceThemePresets.forEachIndexed { index, preset ->
                val active = preset.primaryHex.equals(themePrimaryHex, ignoreCase = true) &&
                    preset.backgroundHex.equals(themeBackgroundHex, ignoreCase = true)
                ShellListRow(
                    title = strings.appearancePresetLabel(preset.id, preset.label),
                    modifier = Modifier
                        .testTag("AppearancePreset-${preset.id}")
                        .semantics { selected = active },
                    onClick = {
                        onApplyPreset(preset)
                        onSaveAppearance()
                    },
                    leading = { ThemeSwatch(preset) },
                    trailing = if (active) ({ AppearanceCheck() }) else null,
                )
                if (index != appearanceThemePresets.lastIndex) ShellRowDivider(startInset = ShellRowDividerInset)
            }
        }

        Text(
            text = shell.appearanceAccentSection,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            style = MaterialTheme.typography.labelMedium,
            color = glass.mutedText,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            appearanceAccentChoices.forEach { hex ->
                val active = hex.equals(themePrimaryHex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(parseAppearanceColor(hex))
                        .then(
                            if (active) Modifier.border(3.dp, MaterialTheme.colorScheme.surface, CircleShape)
                                .border(5.dp, parseAppearanceColor(hex), CircleShape)
                            else Modifier,
                        )
                        .clickable {
                            onPrimaryHexChange(hex)
                            onSaveAppearance()
                        }
                        .semantics { selected = active }
                        .testTag("AppearanceAccent-$hex"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (active) AppearanceCheck(tint = Color.White)
                }
            }
        }

        Text(
            text = shell.appearanceTextSection,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp).testTag("UiFontScaleValueLabel"),
            style = MaterialTheme.typography.labelMedium,
            color = glass.mutedText,
        )
        ShellGroupCard {
            val sizes = listOf(
                0.85f to shell.sizeSmall,
                1.0f to shell.sizeNormal,
                1.15f to shell.sizeLarge,
                1.3f to shell.sizeExtraLarge,
            )
            sizes.forEachIndexed { index, (scale, label) ->
                val active = kotlin.math.abs(uiFontScale - scale) < 0.03f
                ShellListRow(
                    title = label,
                    subtitle = shell.sizePercent((scale * 100).toInt()),
                    modifier = Modifier.testTag("UiFontScale-${(scale * 100).toInt()}").semantics { selected = active },
                    onClick = {
                        onUiFontScaleChange(scale)
                        onSaveAppearance()
                    },
                    leading = { TextSizeSample(scale) },
                    trailing = if (active) ({ AppearanceCheck() }) else null,
                )
                if (index != sizes.lastIndex) ShellRowDivider(startInset = ShellRowDividerInset)
            }
        }

        ShellGroupCard(modifier = Modifier.padding(top = 8.dp)) {
            ShellListRow(
                title = strings.keywordHighlightingTitle(),
                subtitle = strings.keywordHighlightingDescription(),
                trailing = {
                    Switch(
                        checked = keywordHighlightingEnabled,
                        onCheckedChange = {
                            onKeywordHighlightingChange(it)
                            onSaveAppearance()
                        },
                        modifier = Modifier.semantics { contentDescription = strings.keywordHighlightingTitle() },
                    )
                },
            )
        }

        IslandSetting()

        SettingsDisclosure(
            sectionId = "Appearance-advanced",
            title = shell.appearanceAdvanced,
            summary = strings.appearanceDescription(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = themePrimaryHex,
                    onValueChange = onPrimaryHexChange,
                    label = { Text(strings.accentHexLabel()) },
                    modifier = Modifier.fillMaxWidth().testTag("AppearancePrimaryHexField"),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = themeSecondaryHex,
                    onValueChange = onSecondaryHexChange,
                    label = { Text(strings.secondaryAccentHexLabel()) },
                    modifier = Modifier.fillMaxWidth().testTag("AppearanceSecondaryHexField"),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = themeBackgroundHex,
                    onValueChange = onBackgroundHexChange,
                    label = { Text(strings.backgroundHexLabel()) },
                    modifier = Modifier.fillMaxWidth().testTag("AppearanceBackgroundHexField"),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = themeSurfaceHex,
                    onValueChange = onSurfaceHexChange,
                    label = { Text(strings.composerSurfaceHexLabel()) },
                    modifier = Modifier.fillMaxWidth().testTag("AppearanceSurfaceHexField"),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = themeSurfaceVariantHex,
                    onValueChange = onSurfaceVariantHexChange,
                    label = { Text(strings.assistantPanelHexLabel()) },
                    modifier = Modifier.fillMaxWidth().testTag("AppearanceSurfaceVariantHexField"),
                    singleLine = true,
                )
                Text(strings.cardsAndBoxesTitle(), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    appearanceCardShapes.forEach { shape ->
                        Button(
                            modifier = Modifier
                                .testTag("CardShape-$shape")
                                .semantics { selected = themeCardShape == shape },
                            onClick = { onCardShapeChange(shape) },
                            enabled = themeCardShape != shape,
                        ) {
                            Text(strings.cardShapeLabel(shape))
                        }
                    }
                }
                Button(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("SaveAppearanceButton"),
                    onClick = onSaveAppearance,
                ) {
                    Text(strings.saveAppearanceLabel())
                }
            }
        }
    }
}

private val appearanceAccentChoices = listOf("#1D64D8", "#12804A", "#B96A10", "#D13A52", "#7450DC")

private fun parseAppearanceColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Gray)

@Composable
private fun AppearanceCheck(tint: Color = LocalHermesGlassTokens.current.success) {
    Icon(
        painter = painterResource(R.drawable.ic_ui_check),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(22.dp),
    )
}

@Composable
private fun OfflineAirplaneCard(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    strings: com.mobilefork.hermesagent.ui.i18n.HermesStrings,
) {
    ShellGroupCard {
        ShellListRow(
            title = strings.offlineAirplaneModeTitle(),
            subtitle = strings.offlineAirplaneModeDescription(),
            modifier = Modifier.testTag("OfflineAirplaneRow"),
            onClick = { onChange(!enabled) },
            trailing = {
                Switch(
                    checked = enabled,
                    onCheckedChange = onChange,
                    modifier = Modifier.semantics { contentDescription = strings.offlineAirplaneModeTitle() },
                )
            },
        )
    }
}

@Composable
private fun SettingsHelpCard(
    providerLabel: String,
    strings: com.mobilefork.hermesagent.ui.i18n.HermesStrings,
) {
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    SettingsDisclosure(
        sectionId = "General-about",
        title = shell.aboutTitle,
        summary = shell.aboutSummary,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(strings.forkDisclosure(), style = MaterialTheme.typography.bodyMedium, color = glass.mutedText)
            Text(
                if (com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) strings.playEditionSummary() else strings.settingsHelpStart,
                style = MaterialTheme.typography.bodyMedium,
            )
            // Accounts keeps app sign-in separate from provider key setup.
            if (!com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) {
                Text(strings.settingsHelpAccounts, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun LanguagePickerCard(
    currentLanguageTag: String,
    onSelectLanguage: (UiLanguage) -> Unit,
    strings: com.mobilefork.hermesagent.ui.i18n.HermesStrings,
) {
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    val selected = UiLanguage.entries.firstOrNull { it.tag == normalizeUiLanguageTag(currentLanguageTag) }
    Column(
        modifier = Modifier.fillMaxWidth().testTag("SettingsLanguagePicker"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = shell.languageTitle,
            style = MaterialTheme.typography.labelMedium,
            color = glass.mutedText,
            modifier = Modifier.padding(start = 4.dp),
        )
        ShellGroupCard {
            UiLanguage.entries.forEachIndexed { index, language ->
                val active = language == selected
                ShellListRow(
                    title = language.nativeLabel,
                    modifier = Modifier
                        .testTag("SettingsLanguage-${language.tag}")
                        .semantics {
                            this.selected = active
                            contentDescription = if (active) strings.selectedLanguageDescription(language.nativeLabel)
                            else strings.switchLanguageDescription(language.nativeLabel)
                        },
                    onClick = { if (!active) onSelectLanguage(language) },
                    leading = { Text(language.flag, style = MaterialTheme.typography.headlineSmall) },
                    trailing = if (active) ({ AppearanceCheck() }) else null,
                )
                if (index != UiLanguage.entries.lastIndex) ShellRowDivider(startInset = 62.dp)
            }
        }
        if (selected != null) {
            // Kept for screen readers and tests: the language in use, as written in that language.
            Text(
                text = "${selected.flag} ${selected.nativeLabel}",
                modifier = Modifier.size(0.dp).testTag("SettingsLanguageCurrent"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}


/** A theme shown as a small page of its own: the canvas lit from the corner, a card and the accent on it. */
@Composable
private fun ThemeSwatch(preset: AppearanceThemePreset) {
    val tokens = remember(preset) {
        val background = parseAppearanceColor(preset.backgroundHex)
        hermesGlassTokens(
            primary = parseAppearanceColor(preset.primaryHex),
            secondary = parseAppearanceColor(preset.secondaryHex),
            background = background,
            surface = parseAppearanceColor(preset.surfaceHex),
            surfaceVariant = parseAppearanceColor(preset.surfaceVariantHex),
            onSurface = readableOn(parseAppearanceColor(preset.surfaceHex)),
            lightCanvas = background.luminance() >= 0.46f,
        )
    }
    val accent = parseAppearanceColor(preset.primaryHex)
    Canvas(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .border(0.8.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
    ) {
        drawRect(ShaderBrush(tokens.canvasShader(size)))
        val w = size.width
        drawRoundRect(parseAppearanceColor(preset.surfaceHex), Offset(w * 0.20f, w * 0.46f), Size(w * 0.60f, w * 0.36f), CornerRadius(w * 0.10f))
        drawRoundRect(parseAppearanceColor(preset.surfaceVariantHex), Offset(w * 0.20f, w * 0.46f), Size(w * 0.60f, w * 0.36f), CornerRadius(w * 0.10f), style = Stroke(w * 0.03f))
        drawCircle(accent, w * 0.115f, Offset(w * 0.64f, w * 0.64f))
    }
}

/** "Aa" drawn at the size it stands for. */
@Composable
private fun TextSizeSample(scale: Float) {
    Box(modifier = Modifier.size(30.dp), contentAlignment = Alignment.Center) {
        Text(
            text = "Aa",
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = (15f * scale).sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/** Turns the island around the camera on or off, and asks for what its sign in the status bar needs. */
@Composable
internal fun IslandSetting() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val on by Island.enabled.collectAsState()
    val language = LocalShellStrings.current
    val words = remember(language) { Island.words(context) }
    val ask = com.mobilefork.hermesagent.ui.automations.rememberNotificationAsk()
    ShellGroupCard(modifier = Modifier.padding(top = 8.dp)) {
        ShellListRow(
            title = words.settingsTitle,
            subtitle = words.settingsNote,
            trailing = {
                Switch(
                    checked = on,
                    onCheckedChange = {
                        Island.setEnabled(context, it)
                        if (it) ask()
                    },
                    modifier = Modifier.semantics { contentDescription = words.settingsTitle }.testTag("HermesIslandSwitch"),
                )
            },
        )
        if (on && !com.mobilefork.hermesagent.island.IslandNotice.allowed(context)) {
            ShellRowDivider(startInset = 16.dp)
            ShellListRow(title = words.allowNotifications, titleStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.primary), onClick = ask)
        }
    }
}
