package com.mobilefork.hermesagent.ui.shell

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ripple
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import com.mobilefork.hermesagent.ui.theme.hermesPressScale
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import com.mobilefork.hermesagent.ui.hub.DockEntry
import com.mobilefork.hermesagent.ui.hub.DockItem
import com.mobilefork.hermesagent.ui.i18n.LocalHubStrings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.ShellStrings
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

internal val ShellPageMargin = 16.dp
internal val ShellCardRadius = 22.dp
internal val ShellIconTileSize = 30.dp
/** Where a divider starts inside a card whose rows lead with an icon tile: under the row's title. */
internal val ShellRowDividerInset = 16.dp + ShellIconTileSize + 14.dp
internal val ShellTabBarHeight = 64.dp
internal val ShellTabBarGap = 12.dp
/** The glass circle under the open page's button. */
internal val ShellTabButtonSize = 46.dp

/** The bar sits a little lower than its clearance assumes, about 5% of its height, to give pages more room. */
internal val ShellTabBarBottomGap = 9.dp
/** Room a page leaves at its bottom so the floating tab bar never covers its content. */
internal val ShellTabBarClearance = ShellTabBarHeight + ShellTabBarGap * 2

/** The names pages always had: HermesNavHistory, HermesNavIdeas, and so on; a project or a library page gets its id. */
internal fun dockTag(entry: DockEntry): String {
    entry.item?.let { return "HermesNav${it.section?.name ?: it.name}" }
    entry.projectId?.let { return "HermesNavProject-$it" }
    return "HermesNavPage-${entry.pageId}"
}

/** The pages the bar shows until the person edits it. */
internal fun shellTabs(): List<AppSection> = DockItem.Default.mapNotNull { it.section }

/** Pages opened from Settings, with a back button to the page they came from. */
internal fun shellAppsDestinations(): List<AppSection> = listOf(
    AppSection.Accounts,
    AppSection.Device,
    AppSection.Terminal,
    AppSection.NousPortal,
    AppSection.Settings,
)

/** The pages a library template adds: they are opened from the library, or from the bar once put there. */
internal fun shellTemplateSections(): List<AppSection> = listOf(AppSection.Ideas, AppSection.Kanban)

internal fun AppSection.shellTitle(shell: ShellStrings): String = when (this) {
    AppSection.Hermes -> shell.tabChat
    AppSection.History -> shell.tabHistory
    AppSection.Ideas -> shell.tabIdeas
    AppSection.Kanban -> shell.tabGoals
    AppSection.Hub -> shell.tabApps
    AppSection.Accounts -> shell.connectedAccountsTitle
    AppSection.Device -> shell.deviceTitle
    AppSection.Terminal -> shell.terminalTitle
    AppSection.NousPortal -> shell.portalTitle
    AppSection.Settings -> shell.settingsTitle
}

/**
 * The floating bar. Each button is one page the person chose; holding any button opens the editor.
 * [selected] is null while a page that is not in the bar is open.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShellTabBar(
    items: List<DockEntry>,
    selected: DockEntry?,
    onSelect: (DockEntry) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalHermesGlassTokens.current
    val words = LocalHubStrings.current
    Box(
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .height(ShellTabBarHeight)
            .testTag("HermesShellTabBar"),
    ) {
        // No backing bar: only the buttons float over the page; the open one sits on a small glass circle.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 5.dp),
        ) {
            val tabWidth = maxWidth / items.size.coerceAtLeast(1)
            val circle = ShellTabButtonSize
            // The circle travels between buttons, so a switch reads as one motion.
            val pillOffset by animateDpAsState(
                targetValue = tabWidth * items.indexOfFirst { it.key == selected?.key }.coerceAtLeast(0) + (tabWidth - circle) / 2,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                label = "tabPill",
            )
            if (selected != null && items.any { it.key == selected.key }) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(pillOffset.roundToPx(), 0) }
                        .size(circle)
                        .hermesGlassSurface(CircleShape, shadowRadius = 12.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    val isSelected = item.key == selected?.key
                    val label = item.title(words)
                    // The open page's icon is at full strength; the rest step back, so the bar reads at a glance.
                    val tint by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.onSurface else glass.mutedText,
                        label = "tabTint",
                    )
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .combinedClickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab,
                                onClickLabel = label,
                                onLongClickLabel = words.dockEditTitle,
                                onClick = { onSelect(item) },
                                onLongClick = onEdit,
                            )
                            .semantics {
                                this.selected = isSelected
                                contentDescription = label
                            }
                            // Keeps the names the pages always had: HermesNavHistory, HermesNavIdeas, and so on.
                            .testTag(dockTag(item)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(item.iconRes()),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier
                                .hermesPressScale(interaction, pressedScale = 0.86f)
                                .size(24.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShellRoundButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    testTag: String = "",
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .hermesPressScale(interaction, pressedScale = 0.92f)
            .hermesGlassSurface(CircleShape, shadowRadius = 14.dp)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onClick = onClick)
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(21.dp),
        )
    }
}

/** Header of a page opened from Apps: a round back button, then the page's title. */
@Composable
internal fun ShellSubpageHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ShellPageMargin, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShellRoundButton(
            iconRes = R.drawable.ic_ui_back,
            contentDescription = LocalShellStrings.current.back,
            onClick = onBack,
            testTag = "HermesShellBack",
        )
        Text(
            text = title,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing()
    }
}

/** Title of a page reached from the tab bar, with its one action at the end of the row. */
@Composable
internal fun ShellPageTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing()
    }
}

@Composable
internal fun ShellGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(ShellCardRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .hermesGlassSurface(shape)
            .clip(shape),
    ) { content() }
}

@Composable
internal fun ShellRowDivider(startInset: Dp = 0.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset),
        thickness = 0.6.dp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f),
    )
}

/** One row of a card or a list: leading piece, title, grey description, trailing piece. */
@Composable
internal fun ShellListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    titleStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodySmall,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = titleStyle,
                fontWeight = if (titleStyle.fontWeight == null) FontWeight.Medium else titleStyle.fontWeight,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = subtitleStyle,
                    color = LocalHermesGlassTokens.current.mutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

/**
 * A row's icon on a small rounded tile. With [tint] the tile takes that colour and the glyph is white,
 * as a category mark; without it the tile is a quiet wash of the text colour.
 */
@Composable
internal fun ShellRowIcon(@DrawableRes iconRes: Int, tint: Color? = null) {
    val tile = tint ?: MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    val glyph = if (tint != null) Color.White else MaterialTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .size(ShellIconTileSize)
            .clip(RoundedCornerShape(9.dp))
            .background(tile),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = glyph,
            modifier = Modifier.size(19.dp),
        )
    }
}

/** A short label above a group of cards, in the muted colour and sentence case. */
@Composable
internal fun ShellSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = LocalHermesGlassTokens.current.mutedText,
    )
}

@Composable
internal fun ShellChevron() {
    Icon(
        painter = painterResource(R.drawable.ic_ui_chevron_right),
        contentDescription = null,
        tint = LocalHermesGlassTokens.current.mutedText.copy(alpha = 0.7f),
        modifier = Modifier.size(18.dp),
    )
}

/** The app's A mark in a circle: the avatar of the chat and of the settings profile. */
@Composable
internal fun ShellAgentAvatar(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val glass = LocalHermesGlassTokens.current
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        border = BorderStroke(1.dp, glass.border),
    ) {
        Image(
            painter = painterResource(R.drawable.agent_logo),
            contentDescription = null,
            modifier = Modifier.size(size),
        )
    }
}

/** The bottom space a page leaves for the floating tab bar. */
internal val ShellBottomClearance = ShellTabBarClearance + 4.dp

/**
 * Bottom padding for content that must stay above the tab bar and, while typing, above the
 * keyboard: the larger of the two, followed frame by frame in layout with no recomposition.
 */
@Composable
internal fun Modifier.shellAboveBarAndKeyboard(lowerBy: Dp = 0.dp): Modifier = windowInsetsPadding(
    WindowInsets(bottom = ShellBottomClearance - lowerBy)
        .union(WindowInsets.ime.exclude(WindowInsets.navigationBars)),
)

/**
 * [shellAboveBarAndKeyboard] for a page whose parent already padded (and so consumed) the system
 * navigation bar. Window-inset padding subtracts what a parent consumed, so the plain version would sit
 * lower there by exactly the navigation bar's height; this one adds it back first, which puts the box in
 * the same place on screen as on the chat page, above the tab bar and above the keyboard.
 */
@Composable
internal fun Modifier.shellAboveBarAndKeyboardInsideSystemBars(lowerBy: Dp = 0.dp): Modifier = windowInsetsPadding(
    WindowInsets(bottom = ShellBottomClearance - lowerBy)
        .add(WindowInsets.navigationBars)
        .union(WindowInsets.ime),
)

/** A row of two to four options in one glass pill; the chosen one sits on a lighter pill. */
@Composable
internal fun ShellSegmentedTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "ShellTab",
) {
    val glass = LocalHermesGlassTokens.current
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hermesGlassSurface(shape, shadowRadius = 8.dp)
            .padding(4.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val fill by androidx.compose.animation.animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = if (glass.lightCanvas) 0.07f else 0.14f) else Color.Transparent,
                label = "segmentFill",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(shape)
                    .background(fill)
                    .clickable(onClick = { onSelect(index) })
                    .semantics { this.selected = selected }
                    .testTag("$testTagPrefix$index"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else glass.mutedText,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * The parts of a page as words alone, under its name: the open one in full colour, the others muted. They
 * start where the page's name starts, and scroll sideways when large text needs more room.
 */
@Composable
internal fun ShellTextTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "ShellTextTab",
) {
    val glass = LocalHermesGlassTokens.current
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val color by androidx.compose.animation.animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.onSurface else glass.mutedText.copy(alpha = 0.75f),
                animationSpec = androidx.compose.animation.core.tween(260),
                label = "textTab",
            )
            Box(
                modifier = Modifier
                    .height(44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = androidx.compose.ui.semantics.Role.Tab,
                        onClick = { onSelect(index) },
                    )
                    .semantics { this.selected = selected }
                    .testTag("$testTagPrefix$index"),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
