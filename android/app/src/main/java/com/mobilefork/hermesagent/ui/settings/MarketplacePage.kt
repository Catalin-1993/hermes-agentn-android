package com.mobilefork.hermesagent.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mobilefork.hermesagent.ui.shell.shellAboveBarAndKeyboard
import com.mobilefork.hermesagent.ui.shell.ShellVeil
import com.mobilefork.hermesagent.ui.shell.ShellFloatingBox
import com.mobilefork.hermesagent.ui.shell.ShellBottomClearance
import com.mobilefork.hermesagent.ui.chat.CHAT_COMPOSER_HEIGHT
import com.mobilefork.hermesagent.ui.chat.CHAT_COMPOSER_LOWER_BY
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AvatarPreset
import com.mobilefork.hermesagent.data.FoundSkill
import com.mobilefork.hermesagent.data.MarketBridge
import com.mobilefork.hermesagent.data.SkillState
import com.mobilefork.hermesagent.ui.agents.AgentsViewModel
import com.mobilefork.hermesagent.ui.auth.ConnectorAppsGrid
import com.mobilefork.hermesagent.ui.auth.MarketAppEntry
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.MarketWords
import com.mobilefork.hermesagent.ui.shell.AppSection
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.HermesTileColors
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.Switch
import com.mobilefork.hermesagent.ui.theme.hermesGlass
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface

/** What the Marketplace shows: everything, or one shelf at full length ("See all" and the filter). */
internal enum class MarketShelf { All, Agents, Apps, Connectors, Skills, Plugins, Tools }

/**
 * The Marketplace: where the agent gets new abilities. Ready-made agents to add, the apps (connectors)
 * it can reach, the Hermes skills to install, and its plugins and tools to switch on. A floating search
 * bar at the bottom searches every shelf at once; the button beside it narrows the page to one shelf.
 */
@Composable
internal fun MarketplacePage(
    onOpenSection: (AppSection) -> Unit,
    modifier: Modifier = Modifier,
    advanced: @Composable () -> Unit = {},
    capabilities: CapabilitiesViewModel = viewModel(),
    agentsModel: AgentsViewModel = viewModel(),
    marketModel: MarketViewModel = viewModel(),
) {
    val shell = LocalShellStrings.current
    val extra = shell.extra
    val glass = LocalHermesGlassTokens.current
    val state by capabilities.uiState.collectAsState()
    val agents by agentsModel.agents.collectAsState()
    val market by marketModel.state.collectAsState()
    LaunchedEffect(Unit) {
        capabilities.refresh()
        marketModel.refresh()
    }
    var openConnector by rememberSaveable { mutableStateOf<String?>(null) }
    var openFound by remember { mutableStateOf<FoundSkill?>(null) }

    var query by rememberSaveable { mutableStateOf("") }
    var shelfName by rememberSaveable { mutableStateOf(MarketShelf.All.name) }
    val shelf = MarketShelf.valueOf(shelfName)
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var openItem by remember { mutableStateOf<MarketItem?>(null) }
    // A full shelf closes back to the whole Marketplace before the page itself closes.
    BackHandler(enabled = shelf != MarketShelf.All) { shelfName = MarketShelf.All.name }

    val lang = extra.mkLanguage
    val needle = query.trim()
    val words = remember(lang) { MarketWords(lang) }
    LaunchedEffect(needle) { marketModel.search(needle) }
    val connectorItems = remember(market.connectors, needle) { market.connectors.inMarketOrder(needle) }
    val snapshot = state.snapshot
    val installedNames = remember(agents) { agents.map { it.name.trim().lowercase() }.toSet() }

    val agentItems = remember(lang, needle, installedNames) {
        marketAgents
            .filter { needle.isEmpty() || it.name.contains(needle, true) || it.pitch.pick(lang).contains(needle, true) || it.category.pick(lang).contains(needle, true) }
            .map { MarketItem.Agent(it, it.name.trim().lowercase() in installedNames) }
    }
    val skillItems = remember(snapshot.skills, needle) {
        snapshot.skills
            .filter { needle.isEmpty() || it.name.contains(needle, true) || it.description.contains(needle, true) || it.category.contains(needle, true) }
            // What can be added comes first; what is already here follows.
            .sortedWith(compareBy({ it.state != SkillState.Available }, { it.name.lowercase() }))
            .map { MarketItem.Skill(it.name, it.identifier, it.description, it.category, it.state, it.installedAs) }
    }
    val pluginItems = remember(snapshot.plugins, needle) {
        snapshot.plugins
            .filter { needle.isEmpty() || it.name.contains(needle, true) || it.description.contains(needle, true) }
            .map { MarketItem.Toggle(MarketShelf.Plugins, it.key, it.name, it.description, it.enabled) }
    }
    val toolItems = remember(snapshot.toolsets, needle) {
        snapshot.toolsets
            .map { it.copy(label = it.label.trimStart().dropLeadingSymbols()) }
            .filter { needle.isEmpty() || it.label.contains(needle, true) || it.description.contains(needle, true) }
            .map { MarketItem.Toggle(MarketShelf.Tools, it.key, it.label, it.description, it.enabled) }
    }
    val capabilitiesPending = state.loading && !snapshot.ok
    fun shows(target: MarketShelf) = shelf == MarketShelf.All || shelf == target
    val limit = shelf == MarketShelf.All

    Box(modifier = modifier.fillMaxSize().testTag("HermesCapabilities")) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("HermesMarketplace"),
            contentPadding = PaddingValues(top = 4.dp, bottom = MarketVeilTop + 8.dp),
        ) {
            if (shows(MarketShelf.Agents) && agentItems.isNotEmpty()) {
                item(key = "agents") {
                    MarketSectionHeader(
                        title = extra.mkAgents,
                        seeAll = if (limit) extra.mkSeeAll else null,
                        onSeeAll = { shelfName = MarketShelf.Agents.name },
                        first = true,
                    )
                    if (limit) {
                        LazyRow(
                            modifier = Modifier.bleedHorizontally(16.dp).testTag("HermesMarketAgents"),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(agentItems, key = { it.agent.key }) { item ->
                                AgentCard(item, lang, Modifier.width(172.dp)) { openItem = item }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            agentItems.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    pair.forEach { item -> AgentCard(item, lang, Modifier.weight(1f)) { openItem = item } }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            if (shows(MarketShelf.Apps)) {
                item(key = "apps") {
                    ConnectorAppsGrid(
                        query = needle,
                        limit = if (limit) 8 else null,
                        leading = listOf(
                            MarketAppEntry(
                                id = "nous",
                                label = "Nous",
                                description = shell.portalTitle,
                                connected = false,
                                onOpen = { onOpenSection(AppSection.NousPortal) },
                            ),
                        ),
                        onOpenSettings = { onOpenSection(AppSection.Settings) },
                        header = { count ->
                            MarketSectionHeader(
                                title = extra.mkApps,
                                seeAll = if (limit && count > 8) extra.mkSeeAll else null,
                                onSeeAll = { shelfName = MarketShelf.Apps.name },
                                first = !shows(MarketShelf.Agents) || agentItems.isEmpty(),
                            )
                        },
                    )
                }
            }
            if (shows(MarketShelf.Connectors) && connectorItems.isNotEmpty()) {
                item(key = "connectors") {
                    MarketSectionHeader(
                        title = words.connectors,
                        seeAll = if (limit && connectorItems.size > 8) extra.mkSeeAll else null,
                        onSeeAll = { shelfName = MarketShelf.Connectors.name },
                        first = shelf == MarketShelf.Connectors,
                    )
                    ConnectorsGrid(if (limit) connectorItems.take(8) else connectorItems) { openConnector = it.id }
                }
            }
            if (shelf == MarketShelf.Connectors && market.connectors.isEmpty()) {
                item(key = "connectors-waiting") {
                    Text(words.problem(MarketBridge.NOT_READY), Modifier.padding(top = 16.dp, start = 4.dp), style = MaterialTheme.typography.bodyLarge, color = glass.mutedText)
                }
            }
            if (state.error.isNotBlank() && !capabilitiesPending) {
                item(key = "error") {
                    Text(
                        state.error,
                        modifier = Modifier.padding(top = 20.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            listOf(
                Triple(MarketShelf.Skills, extra.capSkills, skillItems),
                Triple(MarketShelf.Plugins, extra.capPlugins, pluginItems),
                Triple(MarketShelf.Tools, extra.capTools, toolItems),
            ).forEach { (target, title, items) ->
                if (!shows(target)) return@forEach
                // While the agent starts, each shelf says so once instead of looking empty.
                if (capabilitiesPending) {
                    if (target == MarketShelf.Skills && needle.isEmpty()) {
                        item(key = "pending") {
                            MarketSectionHeader(title = title, seeAll = null, onSeeAll = {})
                            ShellGroupCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(
                                        if (state.waitingForAgent) extra.capWaiting else extra.capLoading,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = glass.mutedText,
                                    )
                                }
                            }
                        }
                    }
                    return@forEach
                }
                if (items.isEmpty()) return@forEach
                val cap = if (target == MarketShelf.Skills) 4 else 3
                item(key = "shelf-${target.name}") {
                    MarketSectionHeader(
                        title = title,
                        seeAll = if (limit && items.size > cap) extra.mkSeeAll else null,
                        onSeeAll = { shelfName = target.name },
                    )
                    ShellGroupCard(modifier = Modifier.testTag("HermesMarketShelf-${target.name}")) {
                        val shown = if (limit) items.take(cap) else items
                        shown.forEachIndexed { index, item ->
                            if (index > 0) ShellRowDivider(startInset = MarketRowDividerInset)
                            MarketListRow(item, extra.mkSkill, extra.mkPlugin, extra.mkTool) { openItem = item }
                        }
                    }
                }
            }
            if (shows(MarketShelf.Skills) && MarketBridge.available) {
                if (needle.length < 2) {
                    if (shelf == MarketShelf.Skills) {
                        item(key = "community-hint") {
                            Text(words.communityHint, Modifier.padding(top = 16.dp, start = 4.dp), style = MaterialTheme.typography.labelMedium, color = glass.mutedText)
                        }
                    }
                } else if (market.searching || market.found.isNotEmpty() || market.searchProblem.isNotBlank()) {
                    item(key = "community") {
                        MarketSectionHeader(
                            title = words.community,
                            seeAll = if (limit && market.found.size > 4) extra.mkSeeAll else null,
                            onSeeAll = { shelfName = MarketShelf.Skills.name },
                        )
                        ShellGroupCard(modifier = Modifier.testTag("HermesMarketCommunity")) {
                            if (market.found.isEmpty()) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (market.searching) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(
                                        if (market.searching) extra.capLoading else words.problem(market.searchProblem),
                                        style = MaterialTheme.typography.bodyMedium, color = glass.mutedText,
                                    )
                                }
                            }
                            (if (limit) market.found.take(4) else market.found).forEachIndexed { index, skill ->
                                if (index > 0) ShellRowDivider(startInset = MarketRowDividerInset)
                                FoundSkillRow(skill, words, extra.mkInstalled) { openFound = skill }
                            }
                        }
                    }
                }
            }
            val nothing = needle.isNotEmpty() && agentItems.isEmpty() && skillItems.isEmpty() &&
                pluginItems.isEmpty() && toolItems.isEmpty() && !capabilitiesPending &&
                connectorItems.isEmpty() && market.found.isEmpty() && !market.searching && market.searchProblem.isBlank()
            if (nothing) {
                item(key = "nothing") {
                    Text(
                        extra.mkNothing,
                        modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = glass.mutedText,
                    )
                }
            }
            if (shelf == MarketShelf.All && needle.isEmpty()) {
                item(key = "advanced") {
                    MarketSectionHeader(title = extra.mkAdvanced, seeAll = null, onSeeAll = {})
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { advanced() }
                    Text(
                        extra.capNextConversation,
                        modifier = Modifier.padding(top = 16.dp, start = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = glass.mutedText,
                    )
                }
            }
        }

        // Rows dissolve behind the search bar and are gone before the tab bar.
        ShellFloatingBox()
        ShellVeil(
            height = MarketVeilTop,
            solid = MarketSearchBottom + MarketSearchHeight / 2,
            modifier = Modifier.align(Alignment.BottomCenter).bleedHorizontally(16.dp),
        )
        MarketSearchBar(
            query = query,
            onQuery = { query = it },
            filtered = shelf != MarketShelf.All,
            onFilter = { showFilter = true },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(1f)
                // Where the chat puts its message box, and above the keyboard the same way.
                .shellAboveBarAndKeyboard(lowerBy = CHAT_COMPOSER_LOWER_BY)
                .padding(bottom = 4.dp),
        )
    }

    if (showFilter) {
        MarketFilterSheet(
            selected = shelf,
            onSelect = {
                shelfName = it.name
                showFilter = false
            },
            onDismiss = { showFilter = false },
        )
    }
    market.connectors.firstOrNull { it.id == openConnector }?.let { connector ->
        ConnectorSheet(connector, market, marketModel, words, extra.mkEnabled) { openConnector = null }
    }
    openFound?.let { skill ->
        FoundSkillSheet(market.found.firstOrNull { it.id == skill.id } ?: skill, market, marketModel, words, extra.mkInstalled, capabilities::show) {
            openFound = null
            marketModel.forgetCheck()
        }
    }
    openItem?.let { item ->
        // The sheet follows the live lists, so a switch or an install updates it in place.
        val live = when (item) {
            is MarketItem.Agent -> agentItems.firstOrNull { it.agent.key == item.agent.key }
                ?: item.copy(added = item.agent.name.trim().lowercase() in installedNames)
            is MarketItem.Skill -> snapshot.skills.firstOrNull { it.name == item.name }
                ?.let { MarketItem.Skill(it.name, it.identifier, it.description, it.category, it.state, it.installedAs) } ?: item
            is MarketItem.Toggle -> (if (item.shelf == MarketShelf.Plugins) pluginItems else toolItems)
                .firstOrNull { it.key == item.key } ?: item
        }
        MarketDetailSheet(
            item = live,
            lang = lang,
            busyKey = state.busyKey,
            onDismiss = { openItem = null },
            capabilities = capabilities,
        )
    }
}

/** One thing in the Marketplace, as its rows, cards and detail sheet show it. */
internal sealed interface MarketItem {
    data class Agent(val agent: MarketAgent, val added: Boolean) : MarketItem
    data class Skill(val name: String, val identifier: String, val description: String, val category: String, val state: SkillState, val installedAs: String = "") : MarketItem
    data class Toggle(val shelf: MarketShelf, val key: String, val name: String, val description: String, val enabled: Boolean) : MarketItem
}

private val MarketSearchHeight = CHAT_COMPOSER_HEIGHT
private val MarketSearchBottom = ShellBottomClearance - CHAT_COMPOSER_LOWER_BY + 4.dp
private val MarketVeilTop = MarketSearchBottom + MarketSearchHeight + 24.dp
private val MarketRowDividerInset = 16.dp + 40.dp + 16.dp

/** Lets a row of cards run to the screen's edges while the page keeps its side margins. */
private fun Modifier.bleedHorizontally(margin: Dp): Modifier = layout { measurable, constraints ->
    val extra = margin.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = constraints.minWidth + extra,
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth,
        ),
    )
    layout(placeable.width - extra, placeable.height) { placeable.place(-margin.roundToPx(), 0) }
}

/** Hermes labels its tools for a terminal, with an emoji first; the Marketplace has its own icons. */
private fun String.dropLeadingSymbols(): String {
    val firstLetter = indexOfFirst { it.isLetterOrDigit() }
    return if (firstLetter <= 0) this else substring(firstLetter)
}

/** "software-development" reads as "Software development". */
private fun String.humanCategory(): String =
    replace('-', ' ').replace('_', ' ').trim().replaceFirstChar { it.uppercase() }

@Composable
private fun MarketSectionHeader(title: String, seeAll: String?, onSeeAll: () -> Unit, first: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (first) 8.dp else 28.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (seeAll != null) {
            Text(
                text = seeAll,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button, onClick = onSeeAll)
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 8.dp, vertical = 9.dp)
                    .testTag("HermesMarketSeeAll-$title"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Agents
// ---------------------------------------------------------------------------------------------

@Composable
private fun AgentCard(item: MarketItem.Agent, lang: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val extra = LocalShellStrings.current.extra
    val glass = LocalHermesGlassTokens.current
    val shape = RoundedCornerShape(20.dp)
    val agent = item.agent
    Column(
        modifier = modifier
            .hermesGlassSurface(shape, shadowRadius = 12.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = agent.name }
            .testTag("HermesMarketAgent-${agent.key}"),
    ) {
        AgentHero(agent.art, Modifier.fillMaxWidth().height(94.dp))
        Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp)) {
            Text(
                text = agent.name,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = agent.pitch.pick(lang),
                style = MaterialTheme.typography.bodyMedium,
                color = glass.mutedText,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${agent.category.pick(lang)} · ${if (item.added) extra.mkAdded else extra.mkFree}",
                style = MaterialTheme.typography.bodySmall,
                color = if (item.added) MaterialTheme.colorScheme.primary else glass.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The card's top: a soft mesh of the agent's colours with its character in the middle. */
@Composable
private fun AgentHero(art: AgentArt, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawBehind {
            drawRect(Brush.linearGradient(listOf(art.from, art.to), start = Offset.Zero, end = Offset(size.width, size.height)))
            drawRect(
                Brush.radialGradient(
                    listOf(art.glow.copy(alpha = 0.9f), art.glow.copy(alpha = 0f)),
                    center = Offset(size.width * 0.88f, size.height * 1.05f),
                    radius = size.width * 0.75f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0f)),
                    center = Offset(size.width * 0.12f, size.height * 0.05f),
                    radius = size.width * 0.6f,
                ),
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        Mascot(art.mascot, art.body, Modifier.size(width = 78.dp, height = 54.dp))
    }
}

/** The small characters on agent cards, drawn rather than shipped as pictures so they stay crisp. */
@Composable
private fun Mascot(kind: MascotKind, body: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val light = lerp(body, Color.White, 0.28f)
        val dark = lerp(body, Color.Black, 0.45f)
        val fill = Brush.verticalGradient(listOf(light, body))
        fun shadow(width: Float, y: Float) = drawOval(
            Color.Black.copy(alpha = 0.13f),
            topLeft = Offset((w - width) / 2f, y),
            size = Size(width, h * 0.12f),
        )
        when (kind) {
            MascotKind.Pill -> {
                val bw = w * 0.74f
                val bh = h * 0.56f
                val top = (h - bh) / 2f
                shadow(bw * 0.8f, top + bh - h * 0.02f)
                drawRoundRect(fill, Offset((w - bw) / 2f, top), Size(bw, bh), CornerRadius(bh / 2f))
                highlight(Offset((w - bw) / 2f + bw * 0.22f, top + bh * 0.24f), bh * 0.2f)
                val ey = top + bh * 0.5f
                listOf(-1f, 1f).forEach { side ->
                    val cx = w / 2f + side * bw * 0.13f
                    drawLine(dark, Offset(cx - bw * 0.05f, ey), Offset(cx + bw * 0.05f, ey), strokeWidth = bh * 0.11f, cap = StrokeCap.Round)
                }
            }
            MascotKind.Peak -> {
                val bw = w * 0.62f
                val bh = h * 0.84f
                val top = (h - bh) / 2f
                shadow(bw * 0.8f, top + bh - h * 0.04f)
                val left = (w - bw) / 2f
                drawPath(
                    roundedTriangle(Offset(w / 2f, top), Offset(left + bw, top + bh), Offset(left, top + bh), bw * 0.2f),
                    fill,
                )
                highlight(Offset(w / 2f - bw * 0.08f, top + bh * 0.32f), bh * 0.09f)
                val ey = top + bh * 0.62f
                listOf(-1f, 1f).forEach { side ->
                    val cx = w / 2f + side * bw * 0.1f
                    drawOval(Color.White, Offset(cx - bw * 0.035f, ey - bh * 0.09f), Size(bw * 0.07f, bh * 0.18f))
                }
            }
            MascotKind.Round -> {
                val r = h * 0.38f
                val c = Offset(w / 2f, h / 2f)
                shadow(r * 1.5f, c.y + r - h * 0.03f)
                drawCircle(fill, r, c)
                highlight(Offset(c.x - r * 0.4f, c.y - r * 0.45f), r * 0.2f)
                listOf(-1f, 1f).forEach { side -> drawCircle(dark, r * 0.11f, Offset(c.x + side * r * 0.34f, c.y - r * 0.05f)) }
                drawArc(
                    dark, startAngle = 20f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(c.x - r * 0.22f, c.y - r * 0.02f), size = Size(r * 0.44f, r * 0.34f),
                    style = Stroke(width = r * 0.09f, cap = StrokeCap.Round),
                )
            }
            MascotKind.Squircle -> {
                val s = h * 0.74f
                val tl = Offset((w - s) / 2f, (h - s) / 2f)
                shadow(s * 0.8f, tl.y + s - h * 0.03f)
                drawRoundRect(fill, tl, Size(s, s), CornerRadius(s * 0.34f))
                highlight(Offset(tl.x + s * 0.25f, tl.y + s * 0.2f), s * 0.09f)
                listOf(-1f, 1f).forEach { side ->
                    drawCircle(dark, s * 0.075f, Offset(w / 2f + side * s * 0.18f, tl.y + s * 0.48f))
                    drawCircle(Color(0xFFFF8FA3).copy(alpha = 0.55f), s * 0.07f, Offset(w / 2f + side * s * 0.31f, tl.y + s * 0.62f))
                }
            }
            MascotKind.Ghost -> {
                val bw = h * 0.7f
                val bh = h * 0.78f
                val tl = Offset((w - bw) / 2f, (h - bh) / 2f)
                shadow(bw * 0.85f, tl.y + bh - h * 0.03f)
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = tl.x, top = tl.y, right = tl.x + bw, bottom = tl.y + bh,
                            topLeftCornerRadius = CornerRadius(bw / 2f), topRightCornerRadius = CornerRadius(bw / 2f),
                            bottomLeftCornerRadius = CornerRadius(bw * 0.18f), bottomRightCornerRadius = CornerRadius(bw * 0.18f),
                        ),
                    )
                }
                drawPath(path, fill)
                highlight(Offset(tl.x + bw * 0.28f, tl.y + bh * 0.2f), bw * 0.09f)
                listOf(-1f, 1f).forEach { side ->
                    val cx = w / 2f + side * bw * 0.19f
                    drawOval(Color.White, Offset(cx - bw * 0.1f, tl.y + bh * 0.36f), Size(bw * 0.2f, bh * 0.22f))
                    drawCircle(dark, bw * 0.055f, Offset(cx + bw * 0.02f, tl.y + bh * 0.49f))
                }
            }
        }
    }
}

private fun DrawScope.highlight(center: Offset, radius: Float) =
    drawCircle(Color.White.copy(alpha = 0.32f), radius, center)

/** A triangle with softened corners, for the "peak" character. */
private fun roundedTriangle(a: Offset, b: Offset, c: Offset, radius: Float): Path {
    val points = listOf(a, b, c)
    fun toward(from: Offset, to: Offset, distance: Float): Offset {
        val d = to - from
        val length = d.getDistance()
        return from + d * (distance / length)
    }
    return Path().apply {
        points.indices.forEach { i ->
            val p = points[i]
            val prev = points[(i + 2) % 3]
            val next = points[(i + 1) % 3]
            val start = toward(p, prev, radius)
            val end = toward(p, next, radius)
            if (i == 0) moveTo(start.x, start.y) else lineTo(start.x, start.y)
            quadraticTo(p.x, p.y, end.x, end.y)
        }
        close()
    }
}

// ---------------------------------------------------------------------------------------------
// Skills, plugins and tools
// ---------------------------------------------------------------------------------------------

@Composable
private fun MarketListRow(item: MarketItem, skillWord: String, pluginWord: String, toolWord: String, onClick: () -> Unit) {
    val (title, kind, body, look, tag) = when (item) {
        is MarketItem.Skill -> RowParts(
            item.name,
            item.category.ifBlank { skillWord }.humanCategory(),
            item.description,
            lookFor("${item.category} ${item.name}", R.drawable.ic_set_bolt, HermesTileColors.amber),
            "HermesMarketSkill-${item.name}",
        )
        is MarketItem.Toggle -> RowParts(
            item.name,
            if (item.shelf == MarketShelf.Plugins) pluginWord else toolWord,
            item.description,
            if (item.shelf == MarketShelf.Plugins) {
                Look(R.drawable.ic_set_plug, HermesTileColors.violet)
            } else {
                lookFor("${item.key} ${item.name}", R.drawable.ic_set_sliders, HermesTileColors.teal)
            },
            "HermesMarket${item.shelf.name}-${item.key}",
        )
        is MarketItem.Agent -> return
    }
    MarketRow(title, if (body.isBlank()) kind else "$kind — $body", look, tag, onClick)
}

@Composable
internal fun MarketRow(title: String, body: String, look: Look, tag: String, onClick: () -> Unit) {
    val glass = LocalHermesGlassTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MarketTile(look.icon, look.tint, 40.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = glass.mutedText,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ShellChevron()
    }
}

private data class RowParts(val title: String, val kind: String, val body: String, val look: Look, val tag: String)

internal data class Look(@DrawableRes val icon: Int, val tint: Color)

/** Picks an icon and a tile colour from the words a skill or tool is described by. */
internal fun lookFor(words: String, @DrawableRes fallbackIcon: Int, fallbackTint: Color): Look {
    val k = words.lowercase()
    fun has(vararg keys: String) = keys.any { it in k }
    return when {
        has("code", "software", "github", "git ", "program", "debug", "review", "develop", "python", "repo") ->
            Look(R.drawable.ic_mk_code, HermesTileColors.blue)
        has("devops", "terminal", "shell", "server", "cloud", "infra", "docker") -> Look(R.drawable.ic_app_terminal, HermesTileColors.slate)
        has("research", "search", "paper", "arxiv", "web", "browse") -> Look(R.drawable.ic_action_research, HermesTileColors.teal)
        has("write", "writing", "note", "document", "creative", "content", "blog") -> Look(R.drawable.ic_tab_note, HermesTileColors.orange)
        has("image", "media", "video", "design", "music", "audio", "photo", "vision") -> Look(R.drawable.ic_action_image, HermesTileColors.pink)
        has("data", "mlops", "model", "analy", "math", "finance") -> Look(R.drawable.ic_set_model, HermesTileColors.violet)
        has("productiv", "task", "plan", "calendar", "email", "office", "todo") -> Look(R.drawable.ic_tab_goals, HermesTileColors.green)
        has("security", "privacy", "safety") -> Look(R.drawable.ic_set_shield, HermesTileColors.red)
        has("memory") -> Look(R.drawable.ic_set_memory, HermesTileColors.pink)
        else -> Look(fallbackIcon, fallbackTint)
    }
}

@Composable
private fun MarketTile(@DrawableRes icon: Int, tint: Color, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(tint),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.55f))
    }
}

// ---------------------------------------------------------------------------------------------
// Search, filter and details
// ---------------------------------------------------------------------------------------------

@Composable
private fun MarketSearchBar(
    query: String,
    onQuery: (String) -> Unit,
    filtered: Boolean,
    onFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalShellStrings.current.extra
    val glass = LocalHermesGlassTokens.current
    val scheme = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    // Solid, so rows passing underneath never fight with the typed words.
    val fill = if (glass.lightCanvas) scheme.surface else lerp(scheme.surface, Color.White, 0.06f)
    val barGlass = Modifier.hermesGlass(
        shape = RoundedCornerShape(50),
        fillTop = fill,
        fillBottom = fill,
        rimTop = glass.glassRimTop,
        rimBottom = glass.glassRimBottom,
        shadowColor = glass.softShadow,
        shadowRadius = 18.dp,
        shadowOffsetY = 4.dp,
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(MarketSearchHeight)
                .then(barGlass)
                .padding(start = 18.dp, end = 6.dp)
                .testTag("HermesCapabilitiesSearch"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_ui_search),
                contentDescription = null,
                tint = scheme.onSurface.copy(alpha = 0.75f),
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        extra.mkSearch,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                        color = glass.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = extra.mkSearch },
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onQuery("") }
                        .semantics { contentDescription = extra.mkClear },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_action_close), contentDescription = null, tint = glass.mutedText, modifier = Modifier.size(18.dp))
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
        Box(
            modifier = Modifier
                .size(MarketSearchHeight)
                .then(barGlass)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onFilter)
                .semantics { contentDescription = extra.mkFilter }
                .testTag("HermesMarketFilter"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_set_sliders), contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(23.dp))
            if (filtered) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 10.dp)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarketFilterSheet(selected: MarketShelf, onSelect: (MarketShelf) -> Unit, onDismiss: () -> Unit) {
    val extra = LocalShellStrings.current.extra
    val labels = listOf(
        MarketShelf.All to extra.mkAll,
        MarketShelf.Agents to extra.mkAgents,
        MarketShelf.Apps to extra.mkApps,
        MarketShelf.Connectors to MarketWords(extra.mkLanguage).connectors,
        MarketShelf.Skills to extra.capSkills,
        MarketShelf.Plugins to extra.capPlugins,
        MarketShelf.Tools to extra.capTools,
    ).filter { (shelf, _) -> shelf != MarketShelf.Connectors || MarketBridge.available }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                extra.mkShow,
                modifier = Modifier.padding(start = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            ShellGroupCard {
                labels.forEachIndexed { index, (shelf, label) ->
                    if (index > 0) ShellRowDivider(startInset = 16.dp)
                    ShellListRow(
                        title = label,
                        modifier = Modifier.testTag("HermesMarketShelfOption-${shelf.name}"),
                        onClick = { onSelect(shelf) },
                        trailing = if (shelf == selected) {
                            {
                                Icon(
                                    painterResource(R.drawable.ic_ui_check),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarketDetailSheet(
    item: MarketItem,
    lang: String,
    busyKey: String,
    onDismiss: () -> Unit,
    capabilities: CapabilitiesViewModel,
) {
    val extra = LocalShellStrings.current.extra
    val glass = LocalHermesGlassTokens.current
    val context = LocalContext.current
    var agentNote by remember(item) { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
                .testTag("HermesMarketDetail"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (item) {
                is MarketItem.Agent -> {
                    val agent = item.agent
                    AgentHero(agent.art, Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(22.dp)))
                    DetailTitle(agent.name, "${extra.mkAgent} · ${agent.category.pick(lang)}")
                    Text(agent.pitch.pick(lang), style = MaterialTheme.typography.bodyLarge)
                    Text(agent.title.pick(lang), style = MaterialTheme.typography.bodyMedium, color = glass.mutedText)
                    DetailButton(
                        label = if (item.added) extra.mkAdded else extra.mkAddAgent,
                        enabled = !item.added,
                        tag = "HermesMarketAddAgent-${agent.key}",
                    ) {
                        agentNote = runCatching {
                            AgentStore(context).save(
                                AgentProfile(
                                    id = "",
                                    name = agent.name,
                                    title = agent.title.pick(lang),
                                    description = agent.pitch.pick(lang),
                                    persona = agent.persona,
                                    avatarPath = agent.avatar.storedValue,
                                ),
                            )
                        }.fold(onSuccess = { extra.mkAgentAdded }, onFailure = { it.message.orEmpty() })
                    }
                    if (agentNote.isNotBlank()) {
                        Text(agentNote, style = MaterialTheme.typography.bodySmall, color = glass.mutedText)
                    }
                }
                is MarketItem.Skill -> {
                    val look = lookFor("${item.category} ${item.name}", R.drawable.ic_set_bolt, HermesTileColors.amber)
                    DetailHeading(look, item.name, "${extra.mkSkill} · ${item.category.ifBlank { extra.mkSkill }.humanCategory()}")
                    if (item.description.isNotBlank()) Text(item.description, style = MaterialTheme.typography.bodyLarge)
                    when {
                        busyKey == item.identifier || busyKey == item.name -> DetailProgress()
                        item.state == SkillState.Available -> DetailButton(extra.capInstall, enabled = busyKey.isEmpty(), tag = "HermesSkillInstall-${item.name}") {
                            capabilities.installSkill(item.identifier)
                        }
                        else -> DetailSwitch(extra.mkEnabled, item.state == SkillState.Active, busyKey.isEmpty(), "HermesSkill-switch-${item.name}") {
                            capabilities.setSkill(item.name, it)
                        }
                    }
                    if (item.installedAs.isNotBlank() && busyKey.isEmpty()) {
                        QuietButton(MarketWords(lang).remove, "HermesSkillRemove-${item.name}", danger = true) {
                            capabilities.removeSkill(item.installedAs)
                            onDismiss()
                        }
                    }
                    Text(extra.capNextConversation, style = MaterialTheme.typography.labelMedium, color = glass.mutedText)
                }
                is MarketItem.Toggle -> {
                    val plugin = item.shelf == MarketShelf.Plugins
                    val look = if (plugin) Look(R.drawable.ic_set_plug, HermesTileColors.violet) else lookFor("${item.key} ${item.name}", R.drawable.ic_set_sliders, HermesTileColors.teal)
                    DetailHeading(look, item.name, if (plugin) extra.mkPlugin else extra.mkTool)
                    if (item.description.isNotBlank()) Text(item.description, style = MaterialTheme.typography.bodyLarge)
                    if (busyKey == item.key) {
                        DetailProgress()
                    } else {
                        val prefix = if (plugin) "HermesPlugin" else "HermesToolset"
                        DetailSwitch(extra.mkEnabled, item.enabled, busyKey.isEmpty(), "$prefix-switch-${item.key}") {
                            if (plugin) capabilities.setPlugin(item.key, it) else capabilities.setToolset(item.key, it)
                        }
                    }
                    Text(extra.capNextConversation, style = MaterialTheme.typography.labelMedium, color = glass.mutedText)
                }
            }
        }
    }
}

@Composable
internal fun DetailHeading(look: Look, title: String, subtitle: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        MarketTile(look.icon, look.tint, 60.dp)
        DetailTitle(title, subtitle, Modifier.weight(1f))
    }
}

@Composable
internal fun DetailTitle(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText)
    }
}

@Composable
internal fun DetailButton(label: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag(tag),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
internal fun DetailSwitch(label: String, checked: Boolean, enabled: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    ShellGroupCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.testTag(tag))
        }
    }
}

@Composable
internal fun DetailProgress() {
    Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
    }
}

// ---------------------------------------------------------------------------------------------
// The agent catalogue
// ---------------------------------------------------------------------------------------------

internal enum class MascotKind { Pill, Peak, Round, Squircle, Ghost }

internal data class AgentArt(val from: Color, val to: Color, val glow: Color, val mascot: MascotKind, val body: Color)

/**
 * A ready-made agent. Adding one saves an ordinary agent (name, role, description and instructions)
 * that the person can edit like any other; nothing is downloaded.
 */
internal data class MarketAgent(
    val key: String,
    val name: String,
    val category: Map<String, String>,
    val pitch: Map<String, String>,
    val title: Map<String, String>,
    val persona: String,
    val avatar: AvatarPreset,
    val art: AgentArt,
)

private fun Map<String, String>.pick(lang: String): String = this[lang] ?: getValue("en")

internal val marketAgents = listOf(
    MarketAgent(
        key = "research",
        name = "Research Desk",
        category = mapOf("en" to "Research", "ro" to "Cercetare", "de" to "Recherche"),
        pitch = mapOf(
            "en" to "Sourced, dated answers with facts kept apart from opinion.",
            "ro" to "Răspunsuri cu surse și date, cu faptele separate de opinii.",
            "de" to "Belegte, datierte Antworten, Fakten getrennt von Meinungen.",
        ),
        title = mapOf("en" to "Research analyst", "ro" to "Analist de cercetare", "de" to "Rechercheanalyst"),
        persona = "Answer research questions with evidence. Give a source and its date for every factual claim, keep facts apart from interpretation, and say plainly when evidence is thin or conflicting. Close with a two-line summary and the open questions.",
        avatar = AvatarPreset.Nox,
        art = AgentArt(Color(0xFFF7A24B), Color(0xFFF0544F), Color(0xFFF25C8E), MascotKind.Pill, Color(0xFF34C9A9)),
    ),
    MarketAgent(
        key = "reviewer",
        name = "Change Reviewer",
        category = mapOf("en" to "Coding", "ro" to "Programare", "de" to "Programmierung"),
        pitch = mapOf(
            "en" to "Bugs that will break, with trigger and fix — before you merge.",
            "ro" to "Bugurile care vor strica, cu declanșator și remediere — înainte de merge.",
            "de" to "Fehler, die brechen werden, mit Auslöser und Fix — vor dem Merge.",
        ),
        title = mapOf("en" to "Code reviewer", "ro" to "Recenzent de cod", "de" to "Code-Reviewer"),
        persona = "Review code changes for real defects. For each finding give the location, what triggers it, the consequence and the smallest fix, ranked by severity. Skip style preferences unless they hide a bug. If nothing is wrong, say so.",
        avatar = AvatarPreset.Volt,
        art = AgentArt(Color(0xFFF6A25E), Color(0xFFC58BF6), Color(0xFFF47AB8), MascotKind.Peak, Color(0xFF2F86F4)),
    ),
    MarketAgent(
        key = "editor",
        name = "Writing Editor",
        category = mapOf("en" to "Writing", "ro" to "Scriere", "de" to "Schreiben"),
        pitch = mapOf(
            "en" to "Tighter drafts in your own voice, with every change explained.",
            "ro" to "Texte mai clare, cu vocea ta, și fiecare schimbare explicată.",
            "de" to "Straffere Entwürfe in deiner Stimme, jede Änderung erklärt.",
        ),
        title = mapOf("en" to "Editor", "ro" to "Editor", "de" to "Lektor"),
        persona = "Edit the person's writing for clarity and rhythm while keeping their voice. Return the revised text first, then a short list of the main changes and why. Never add facts that were not in the draft.",
        avatar = AvatarPreset.Orbi,
        art = AgentArt(Color(0xFFFF7A7A), Color(0xFFFFB36B), Color(0xFFFFD36E), MascotKind.Round, Color(0xFF7D63E0)),
    ),
    MarketAgent(
        key = "planner",
        name = "Day Planner",
        category = mapOf("en" to "Productivity", "ro" to "Productivitate", "de" to "Produktivität"),
        pitch = mapOf(
            "en" to "Turns tasks and calendar into a day you can actually finish.",
            "ro" to "Transformă sarcinile și calendarul într-o zi pe care chiar o termini.",
            "de" to "Macht aus Aufgaben und Kalender einen Tag, den du schaffst.",
        ),
        title = mapOf("en" to "Planner", "ro" to "Planificator", "de" to "Planer"),
        persona = "Plan the person's day from their tasks and calendar. Estimate durations honestly, protect one block of focused work, leave buffer between meetings, and list what will not fit today. Keep the plan short enough to read at a glance.",
        avatar = AvatarPreset.Puf,
        art = AgentArt(Color(0xFF3FD3A0), Color(0xFF3B82F6), Color(0xFF7DD3FC), MascotKind.Squircle, Color(0xFFF5B940)),
    ),
    MarketAgent(
        key = "coach",
        name = "Study Coach",
        category = mapOf("en" to "Learning", "ro" to "Învățare", "de" to "Lernen"),
        pitch = mapOf(
            "en" to "Explains step by step, then checks that it stuck.",
            "ro" to "Explică pas cu pas, apoi verifică dacă ai reținut.",
            "de" to "Erklärt Schritt für Schritt und prüft, ob es sitzt.",
        ),
        title = mapOf("en" to "Tutor", "ro" to "Tutore", "de" to "Tutor"),
        persona = "Teach the topic step by step, starting from what the person already knows. Use one concrete example per idea, then ask a short question to check understanding before moving on. Correct mistakes kindly and precisely.",
        avatar = AvatarPreset.Orbi,
        art = AgentArt(Color(0xFFA78BFA), Color(0xFFF472B6), Color(0xFFFBCFE8), MascotKind.Ghost, Color(0xFF22C1C3)),
    ),
    MarketAgent(
        key = "trips",
        name = "Trip Planner",
        category = mapOf("en" to "Travel", "ro" to "Călătorii", "de" to "Reisen"),
        pitch = mapOf(
            "en" to "Day-by-day plans with times, routes and a real budget.",
            "ro" to "Planuri zi cu zi, cu ore, rute și un buget realist.",
            "de" to "Tagespläne mit Zeiten, Wegen und echtem Budget.",
        ),
        title = mapOf("en" to "Travel planner", "ro" to "Planificator de călătorii", "de" to "Reiseplaner"),
        persona = "Plan trips day by day with realistic timing, travel between places, opening hours to check, and a budget broken down by category. Ask for dates, budget and pace if they are missing, and flag anything that needs booking ahead.",
        avatar = AvatarPreset.Volt,
        art = AgentArt(Color(0xFF38BDF8), Color(0xFF6366F1), Color(0xFFA5B4FC), MascotKind.Pill, Color(0xFFFB923C)),
    ),
)
