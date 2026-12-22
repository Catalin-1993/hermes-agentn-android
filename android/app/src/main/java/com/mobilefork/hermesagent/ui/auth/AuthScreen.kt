@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mobilefork.hermesagent.ui.auth

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.settings.DetailTitle
import com.mobilefork.hermesagent.ui.settings.SettingsDisclosure
import com.mobilefork.hermesagent.ui.shell.ShellActionItem
import com.mobilefork.hermesagent.ui.shell.ShellActionRow
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellEmptyState
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellNotice
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellQuietButton
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowDividerInset
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSearchField
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellStatusDot
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.HermesEasing
import com.mobilefork.hermesagent.ui.theme.HermesTileColors
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import com.mobilefork.hermesagent.ui.theme.TonalButton

@Composable
fun AuthScreen(
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = viewModel(),
    extraBottomSpacing: Dp = 0.dp,
    onOpenSettings: () -> Unit = {},
    onContextActionsChanged: (List<ShellActionItem>) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    val strings = LocalHermesStrings.current
    val scrollState = rememberScrollState()

    LaunchedEffect(strings.language) {
        viewModel.refresh()
    }

    SideEffect {
        val actions = buildList {
            add(
                ShellActionItem(
                    label = strings.refresh.ifBlank { "Refresh" },
                    description = strings.authRefreshDescription(),
                    iconRes = R.drawable.ic_action_refresh,
                    onClick = viewModel::refresh,
                )
            )
            if (uiState.hasPendingRequest) {
                add(
                    ShellActionItem(
                        label = strings.cancelPendingSignIn(),
                        description = strings.authCancelPendingDescription(),
                        iconRes = R.drawable.ic_nav_settings,
                        onClick = viewModel::cancelPendingRequest,
                    )
                )
            }
        }
        onContextActionsChanged(actions)
    }

    val shell = LocalShellStrings.current
    var query by rememberSaveable { mutableStateOf("") }
    var openOptionId by rememberSaveable { mutableStateOf<String?>(null) }
    val needle = query.trim()
    val matching = uiState.options.filter {
        needle.isEmpty() || it.label.contains(needle, ignoreCase = true) || it.description.contains(needle, ignoreCase = true)
    }
    val (connected, available) = matching.partition { it.signedIn }
    // The two lines that only say how sign-in works in general are no news about an account.
    val news = uiState.globalStatus.takeUnless { it == strings.authGlobalStatusDefault() || it == strings.authConfigureCorr3xtFirst() }.orEmpty()
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 920.dp)
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = ShellPageMargin)
                .padding(top = 8.dp, bottom = extraBottomSpacing),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShellSearchField(query, { query = it }, shell.accountsSearch, "AuthSearchInput")
            AccountNotices(uiState = uiState, news = news, viewModel = viewModel, onOpenSettings = onOpenSettings)
            if (connected.isNotEmpty() || needle.isEmpty()) {
                ShellSectionLabel(shell.accountsConnected)
                if (connected.isEmpty()) {
                    ShellGroupCard { ShellListRow(title = shell.accountsNoneConnected, leading = { ShellRowIcon(R.drawable.ic_set_plug) }) }
                } else {
                    AccountRows(connected, "AuthConnected") { openOptionId = it }
                }
            }
            if (available.isNotEmpty()) {
                ShellSectionLabel(shell.accountsAvailable)
                AccountRows(available, "AuthOption") { openOptionId = it }
            }
            if (matching.isEmpty()) {
                ShellEmptyState(R.drawable.ic_ui_search, shell.accountsNoResults)
            }
            if (needle.isEmpty()) {
                SettingsDisclosure("AuthAdvancedToggle", shell.accountsAdvanced, strings.authIntro) {
                    OutlinedTextField(
                        value = uiState.corr3xtBaseUrl,
                        onValueChange = viewModel::updateCorr3xtBaseUrl,
                        label = { Text(strings.corr3xtAuthBaseUrl.ifBlank { "Corr3xt auth base URL" }) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = viewModel::saveCorr3xtBaseUrl) { Text(strings.saveAuthUrl.ifBlank { "Save auth URL" }) }
                        TonalButton(onClick = viewModel::refresh) { Text(strings.refresh.ifBlank { "Refresh" }) }
                    }
                }
            }
        }
    }
    AccountSheetFor(openOptionId, uiState, viewModel, onOpenSettings) { openOptionId = null }
}

@Composable
private fun AccountRows(options: List<AuthOptionUiState>, tagPrefix: String, onOpen: (String) -> Unit) {
    ShellGroupCard {
        options.forEachIndexed { index, option ->
            if (index > 0) ShellRowDivider(startInset = 70.dp)
            ShellListRow(
                title = option.label,
                subtitle = option.description,
                modifier = Modifier.testTag("$tagPrefix-${option.id}"),
                onClick = { onOpen(option.id) },
                leading = { MarketAppIcon(option.id, option.label, connected = option.signedIn, size = 40.dp) },
                trailing = { ShellChevron() },
            )
        }
    }
}

/** What is going on with a sign-in: the last thing that happened, one still waited for, or the way round one that failed. */
@Composable
private fun AccountNotices(
    uiState: AuthUiState,
    news: String,
    viewModel: AuthViewModel,
    onOpenSettings: () -> Unit,
) {
    val strings = LocalHermesStrings.current
    if (news.isNotBlank()) {
        // A sign-in code is read or copied from here.
        SelectionContainer { ShellNotice(news, Modifier.testTag("AuthGlobalStatus"), tone = MaterialTheme.colorScheme.primary) }
    }
    if (uiState.hasPendingRequest) {
        ShellNotice(
            strings.pendingCorr3xtSignIn.ifBlank { "Pending Corr3xt sign-in" },
            note = strings.authWaitingCallbackFor(uiState.pendingMethodLabel),
        ) {
            TonalButton(onClick = viewModel::copyPendingSignInUrl, modifier = Modifier.weight(1f)) { Text(strings.copyAuthSignInUrl(), textAlign = TextAlign.Center) }
            TonalButton(onClick = viewModel::cancelPendingRequest, modifier = Modifier.weight(1f), destructive = true) { Text(strings.cancelPendingSignIn(), textAlign = TextAlign.Center) }
        }
    }
    if (uiState.apiKeyFallbackMethodId.isNotBlank()) {
        ShellNotice(
            strings.authApiKeyFallbackTitle(),
            note = strings.authApiKeyFallbackDescription(uiState.apiKeyFallbackLabel),
            tone = HermesTileColors.orange,
        ) {
            Button(
                onClick = {
                    viewModel.prepareApiKeySetup(uiState.apiKeyFallbackMethodId)
                    onOpenSettings()
                },
                modifier = Modifier.weight(1f),
            ) { Text(strings.setUpApiKeyFor(uiState.apiKeyFallbackLabel), textAlign = TextAlign.Center) }
        }
    }
}

/** Drawable and whether it is a one-colour mark that takes the theme's text colour. */
internal fun connectorLogoFor(id: String): Pair<Int, Boolean>? = when {
    id == "email" -> R.drawable.ic_brand_email to true
    id == "phone" -> R.drawable.ic_app_phone to true
    id == "google" -> R.drawable.ic_brand_google to false
    id == "openrouter" -> R.drawable.ic_brand_openrouter to false
    id == "openai" || id == "codex" || id == "chatgpt" -> R.drawable.ic_brand_openai to true
    id.startsWith("xai") -> R.drawable.ic_brand_xai to true
    id == "nous" -> R.drawable.ic_brand_nous to true
    id == "claude" -> R.drawable.ic_brand_claude to false
    id == "gemini" -> R.drawable.ic_brand_gemini to false
    id == "deepseek" -> R.drawable.ic_brand_deepseek to false
    id == "moonshot" -> R.drawable.ic_brand_kimi to false
    id.startsWith("qwen") -> R.drawable.ic_brand_qwen to false
    id.startsWith("zai") || id == "bigmodel" -> R.drawable.ic_brand_zai to true
    else -> null
}

/** The open account's sheet, shared by the page and by the Marketplace's grid. */
@Composable
private fun AccountSheetFor(optionId: String?, uiState: AuthUiState, viewModel: AuthViewModel, onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    val option = uiState.options.firstOrNull { it.id == optionId } ?: return
    val strings = LocalHermesStrings.current
    // What the page already said stays there: here only what this sheet brought about.
    val before = rememberSaveable(option.id) { uiState.globalStatus }
    val openSettings = {
        onDismiss()
        onOpenSettings()
    }
    ShellSheet(onDismiss, "AuthAccountSheet", Modifier.animateContentSize(tween(280, easing = HermesEasing))) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            MarketAppIcon(option.id, option.label, connected = false, size = 60.dp)
            DetailTitle(option.label, option.description, Modifier.weight(1f))
        }
        // Sign-in codes and failures arrive here, so they must stay visible over the page.
        AccountNotices(uiState, uiState.globalStatus.takeIf { it != before }.orEmpty(), viewModel, openSettings)
        ShellGroupCard {
            ShellListRow(
                title = option.status,
                subtitle = option.accountHint,
                leading = { ShellStatusDot(if (option.signedIn) HermesTileColors.green else LocalHermesGlassTokens.current.mutedText.copy(alpha = 0.5f)) },
            )
        }
        if (option.supportsBrowserSignIn) {
            ShellMainButton(
                if (option.signedIn) strings.reconnect.ifBlank { "Reconnect" } else strings.signIn.ifBlank { "Sign in" },
                Modifier.testTag("AuthSignIn-${option.id}"),
                enabled = option.browserSignInEnabled,
            ) { viewModel.startAuth(option.id) }
        }
        if (option.supportsApiKeySetup) {
            OutlinedTextField(
                value = option.credentialInput,
                onValueChange = { viewModel.updateProviderCredentialInput(option.id, it) },
                label = { Text(strings.apiKeyLabel()) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                supportingText = {
                    if (option.credentialInputHelp.isNotBlank()) {
                        Text(option.credentialInputHelp)
                    }
                },
                singleLine = false,
                minLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("AuthProviderCredential-${option.id}"),
            )
            val save = Modifier.testTag("AuthProviderSaveCredential-${option.id}")
            if (option.supportsBrowserSignIn) ShellQuietButton(strings.saveLabel(), save) { viewModel.saveProviderCredential(option.id) }
            else ShellMainButton(strings.saveLabel(), save) { viewModel.saveProviderCredential(option.id) }
        }
        if (option.supportsApiKeySetup || option.providerSetupUrl.isNotBlank()) {
            ShellGroupCard {
                if (option.providerSetupUrl.isNotBlank()) {
                    ShellActionRow(strings.openProviderKeyPage(option.label), R.drawable.ic_action_external, Modifier.testTag("AuthProviderOpenSetup-${option.id}")) {
                        viewModel.openProviderSetupPage(option.id)
                    }
                    ShellRowDivider(startInset = ShellRowDividerInset)
                    ShellActionRow(strings.copyProviderSetupUrl(), R.drawable.ic_agent_copy, Modifier.testTag("AuthProviderCopySetup-${option.id}")) {
                        viewModel.copyProviderSetupUrl(option.id)
                    }
                    ShellRowDivider(startInset = ShellRowDividerInset)
                    ShellActionRow(strings.checkProviderSetupUrl(), R.drawable.ic_action_refresh, Modifier.testTag("AuthProviderCheckSetup-${option.id}")) {
                        viewModel.checkProviderSetupPages(option.id)
                    }
                }
                if (option.supportsApiKeySetup) {
                    if (option.providerSetupUrl.isNotBlank()) ShellRowDivider(startInset = ShellRowDividerInset)
                    ShellActionRow(
                        if (option.supportsBrowserSignIn) strings.useApiKeyInSettings() else strings.setUpApiKeyFor(option.label),
                        R.drawable.ic_set_sliders,
                    ) {
                        viewModel.prepareApiKeySetup(option.id)
                        openSettings()
                    }
                }
            }
        }
        if (option.signedIn) ShellQuietButton(strings.signOut.ifBlank { "Sign out" }, destructive = true) { viewModel.signOut(option.id) }
    }
}

/** One tile of the Marketplace's app grid: a connector, or the Nous Portal that opens its own page. */
internal data class MarketAppEntry(
    val id: String,
    val label: String,
    val description: String,
    val connected: Boolean,
    /** Opens a page of its own instead of the connector's sign-in sheet. */
    val onOpen: (() -> Unit)? = null,
)

/**
 * A connector's app icon as the Marketplace draws it: the brand's mark on a full rounded tile.
 * Colour marks sit on white, one-colour marks on ink, and a service with no mark gets its initial
 * on a category colour, so every tile reads as an app icon on light and dark canvases alike.
 */
@Composable
internal fun MarketAppIcon(
    id: String,
    label: String,
    connected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    val logo = connectorLogoFor(id)
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(size * 0.26f)
    val lightCanvas = LocalHermesGlassTokens.current.lightCanvas
    // On a dark canvas the ink tile goes to true black with a hairline, so it still reads as a tile.
    val ink = if (lightCanvas) androidx.compose.ui.graphics.Color(0xFF111418) else androidx.compose.ui.graphics.Color.Black
    val white = androidx.compose.ui.graphics.Color.White
    val letterTiles = com.mobilefork.hermesagent.ui.theme.HermesTileColors
    val letterColor = listOf(letterTiles.blue, letterTiles.violet, letterTiles.teal, letterTiles.orange, letterTiles.pink, letterTiles.green)
        .let { it[(id.hashCode() and Int.MAX_VALUE) % it.size] }
    val tile = when {
        logo == null -> letterColor
        logo.second -> ink
        else -> white
    }
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(tile)
                .then(
                    if (tile == white) {
                        Modifier.border(1.dp, androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.08f), shape)
                    } else if (tile == ink && !lightCanvas) {
                        Modifier.border(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.12f), shape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                logo == null -> Text(
                    text = label.trim().take(1).uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = white,
                )
                logo.second -> Icon(
                    painter = painterResource(logo.first),
                    contentDescription = null,
                    tint = white,
                    modifier = Modifier.size(size * 0.52f),
                )
                else -> androidx.compose.foundation.Image(
                    painter = painterResource(logo.first),
                    contentDescription = null,
                    modifier = Modifier.size(size * 0.52f),
                )
            }
        }
        if (connected) {
            MarketAppIconCheck(Modifier.align(Alignment.TopEnd))
        }
    }
}

/** Connected services carry a small check, like an installed app. */
@Composable
internal fun MarketAppIconCheck(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .offset(x = 5.dp, y = (-5).dp)
            .size(20.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(MaterialTheme.colorScheme.background)
            .padding(2.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_ui_check),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(11.dp),
        )
    }
}

/**
 * The Marketplace's grid of apps: every connector the agent can use, four to a row, each opening the
 * same sign-in sheet as the Connectors list. [header] is drawn only when at least one app matches.
 */
@Composable
internal fun ConnectorAppsGrid(
    query: String,
    limit: Int?,
    leading: List<MarketAppEntry>,
    onOpenSettings: () -> Unit,
    header: @Composable (count: Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.refresh() }
    var openOptionId by rememberSaveable { mutableStateOf<String?>(null) }
    val needle = query.trim()
    val entries = (leading + uiState.options.map { MarketAppEntry(it.id, it.label, it.description, it.signedIn) })
        .filter { needle.isEmpty() || it.label.contains(needle, ignoreCase = true) || it.description.contains(needle, ignoreCase = true) }
    if (entries.isEmpty()) return
    val shown = if (limit == null) entries else entries.take(limit)
    Column(modifier = modifier.fillMaxWidth().testTag("HermesMarketApps")) {
        header(entries.size)
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            shown.chunked(4).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    row.forEach { entry ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                                    val open = entry.onOpen
                                    if (open != null) open() else openOptionId = entry.id
                                }
                                .padding(vertical = 4.dp)
                                .testTag("HermesMarketApp-${entry.id}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MarketAppIcon(id = entry.id, label = entry.label, connected = entry.connected)
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 2.dp),
                            )
                        }
                    }
                    // Short last rows keep the four-column rhythm.
                    repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
    AccountSheetFor(openOptionId, uiState, viewModel, onOpenSettings) { openOptionId = null }
}
