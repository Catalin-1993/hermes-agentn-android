package com.mobilefork.hermesagent.ui.shell

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.hub.DockEntry
import com.mobilefork.hermesagent.ui.hub.DockItem
import com.mobilefork.hermesagent.ui.i18n.LocalHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.ShellStrings
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.Switch
import com.mobilefork.hermesagent.ui.theme.chosenInk
import com.mobilefork.hermesagent.ui.theme.hermesFadingSides
import com.mobilefork.hermesagent.ui.theme.hermesGlassRow
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import com.mobilefork.hermesagent.ui.theme.hermesPressScale
import com.mobilefork.hermesagent.ui.theme.rememberHermesWash
import kotlinx.coroutines.flow.first

internal val ShellPageMargin = 16.dp
/** How far rows run past that margin on both sides: their own padding then puts what they hold in line with the titles. */
internal val ShellRowBleed = 12.dp
internal val ShellRowRadius = 14.dp
internal val ShellCardRadius = 22.dp
internal val ShellRowIconSize = 24.dp
/** Where a divider starts under a row that leads with an icon: under the row's title. */
internal val ShellRowDividerInset = 16.dp + ShellRowIconSize + 16.dp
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
            .clickable(interactionSource = interaction, indication = rememberHermesWash(), role = Role.Button, onClick = onClick)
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

/**
 * Rows that belong together. They stand straight on the page, the sheet or the menu that holds them and have
 * no frame of their own: one frame never lies in another. The space around the group and its label set it apart.
 */
@Composable
internal fun ShellGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.bleed(ShellRowBleed).fillMaxWidth(), content = content)

/** Lets something as wide as the page's own margins run [margin] past them on both sides. */
internal fun Modifier.bleed(margin: Dp): Modifier = layout { measurable, constraints ->
    val past = margin.roundToPx()
    val wide = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * past else constraints.maxWidth
    val placed = measurable.measure(constraints.copy(minWidth = (constraints.minWidth + 2 * past).coerceAtMost(wide), maxWidth = wide))
    layout((placed.width - 2 * past).coerceIn(constraints.minWidth, constraints.maxWidth), placed.height) { placed.place(-past, 0) }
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

/** One row of a list too long for one card at once: the rows of it draw the card between them. */
@Composable
internal fun ShellCardRow(index: Int, count: Int, modifier: Modifier = Modifier, dividerInset: Dp = ShellRowDividerInset, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().hermesGlassRow(first = index == 0, last = index == count - 1, radius = ShellCardRadius)) {
        if (index > 0) ShellRowDivider(dividerInset)
        content()
    }
}

@Composable
internal fun ShellRowDivider(startInset: Dp = 0.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset),
        thickness = 0.6.dp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f),
    )
}

/** One row of a group or a list: leading piece, title, grey description, trailing piece. */
@Composable
internal fun ShellListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    titleStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    titleColor: Color? = null,
    titleLines: Int = 2,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodySmall,
    subtitleLines: Int = 2,
    onClick: (() -> Unit)? = null,
    /** What the row's own menu opens with, besides its three dots. */
    onLongClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(
                when {
                    onClick == null -> Modifier
                    onLongClick == null -> Modifier.clip(RoundedCornerShape(ShellRowRadius)).clickable(onClick = onClick)
                    else -> Modifier.clip(RoundedCornerShape(ShellRowRadius)).combinedClickable(onLongClickLabel = LocalShellStrings.current.more, onLongClick = onLongClick, onClick = onClick)
                },
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = titleStyle,
                fontWeight = if (titleStyle.fontWeight == null) FontWeight.Medium else titleStyle.fontWeight,
                color = titleColor ?: MaterialTheme.colorScheme.onSurface,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = subtitleStyle,
                    color = LocalHermesGlassTokens.current.mutedText,
                    maxLines = subtitleLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

/** A row's icon: the line drawing alone, in the colour of the text, or in the error colour for something that takes away. */
@Composable
internal fun ShellRowIcon(@DrawableRes iconRes: Int, destructive: Boolean = false) = ShellRowIcon(painterResource(iconRes), destructive)

@Composable
internal fun ShellRowIcon(icon: Painter, destructive: Boolean = false) =
    Icon(icon, contentDescription = null, tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(ShellRowIconSize))

/**
 * An icon that stands for a page or a thing where a picture would be, beside apps and faces: the line drawing
 * on a quiet ground. [raised] makes the ground glass, as a launcher's icon is.
 */
@Composable
internal fun ShellTile(@DrawableRes iconRes: Int, size: Dp, modifier: Modifier = Modifier, raised: Boolean = false) = ShellTile(painterResource(iconRes), size, modifier, raised)

@Composable
internal fun ShellTile(icon: Painter, size: Dp, modifier: Modifier = Modifier, raised: Boolean = false) {
    val shape = RoundedCornerShape(size * 0.3f)
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        modifier = modifier.size(size).then(if (raised) Modifier.hermesGlassSurface(shape, shadowRadius = 10.dp) else Modifier.background(ink.copy(alpha = 0.06f), shape)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(size * if (raised) 0.44f else 0.56f))
    }
}

/** What a row is set to, or how it stands, at the end of the row; [tone] puts a small dot of that colour first. */
@Composable
internal fun ShellRowValue(text: String, tone: Color? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (tone != null) Box(Modifier.size(7.dp).background(tone, CircleShape))
        Text(
            text = text,
            modifier = Modifier.widthIn(max = 150.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalHermesGlassTokens.current.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A setting that is on or off: the whole row turns it, and the switch says which it is. */
@Composable
internal fun ShellSwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    enabled: Boolean = true,
    switchTag: String = "",
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    leading: (@Composable () -> Unit)? = null,
) {
    ShellListRow(
        title = title,
        subtitle = subtitle,
        subtitleLines = 4,
        modifier = modifier,
        contentPadding = contentPadding,
        onClick = if (enabled) ({ onChange(!checked) }) else null,
        leading = leading,
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                enabled = enabled,
                modifier = Modifier.semantics { contentDescription = title }.then(if (switchTag.isNotBlank()) Modifier.testTag(switchTag) else Modifier),
            )
        },
    )
}

/** One choice of a card that holds several: the whole row picks it, and a tick stands by the chosen one. */
@Composable
internal fun ShellChoiceRow(
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    selectedTag: String = "",
    leading: (@Composable () -> Unit)? = null,
) {
    ShellListRow(
        title = title,
        subtitle = subtitle,
        subtitleLines = 4,
        modifier = modifier.semantics { this.selected = selected; role = Role.RadioButton },
        onClick = onSelect,
        leading = leading,
        trailing = {
            // The tick keeps its place while it is away, so the text beside it never moves.
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = selected,
                    enter = androidx.compose.animation.scaleIn(spring(0.6f, 520f), initialScale = 0.4f) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)),
                    exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90)),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_ui_check), contentDescription = null, tint = chosenInk(),
                        modifier = Modifier.size(22.dp).then(if (selectedTag.isNotBlank()) Modifier.testTag(selectedTag) else Modifier),
                    )
                }
            }
        },
    )
}

/** A short label above a group, in the muted colour and sentence case, in line with what the group holds. */
@Composable
internal fun ShellSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp).semantics { heading() },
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

/** [ShellBottomClearance], and the live bar's place too while that stands above the tab bar. */
@Composable
internal fun shellBottomClearance(): Dp = ShellBottomClearance + if (LocalLiveDock.current.standing) LiveDockRoom else 0.dp

/** The tab bar as an inset: it rises with the live bar, followed while laying out, without recomposing the page. */
private class BarInsets(private val dock: LiveDockState, private val lowerBy: Dp) : WindowInsets {
    override fun getBottom(density: Density): Int = with(density) { (ShellBottomClearance - lowerBy + dock.room).roundToPx() }
    override fun getTop(density: Density) = 0
    override fun getLeft(density: Density, layoutDirection: LayoutDirection) = 0
    override fun getRight(density: Density, layoutDirection: LayoutDirection) = 0
}

/**
 * Bottom padding for content that must stay above the tab bar and, while typing, above the
 * keyboard: the larger of the two, followed frame by frame in layout with no recomposition.
 */
@Composable
internal fun Modifier.shellAboveBarAndKeyboard(lowerBy: Dp = 0.dp): Modifier {
    val dock = LocalLiveDock.current
    val bar = remember(dock, lowerBy) { BarInsets(dock, lowerBy) }
    return windowInsetsPadding(bar.union(WindowInsets.ime.exclude(WindowInsets.navigationBars)))
}

/**
 * [shellAboveBarAndKeyboard] for a page whose parent already padded (and so consumed) the system
 * navigation bar. Window-inset padding subtracts what a parent consumed, so the plain version would sit
 * lower there by exactly the navigation bar's height; this one adds it back first, which puts the box in
 * the same place on screen as on the chat page, above the tab bar and above the keyboard.
 */
@Composable
internal fun Modifier.shellAboveBarAndKeyboardInsideSystemBars(lowerBy: Dp = 0.dp): Modifier {
    val dock = LocalLiveDock.current
    val bar = remember(dock, lowerBy) { BarInsets(dock, lowerBy) }
    return windowInsetsPadding(bar.add(WindowInsets.navigationBars).union(WindowInsets.ime))
}

/**
 * A few choices as words in one row, in line with the text around them: the chosen one in full colour with a
 * short line under it, which slides to the next. Large text or many words scroll sideways.
 */
@Composable
internal fun ShellTextTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "ShellTab",
    style: TextStyle = MaterialTheme.typography.titleMedium,
) {
    val glass = LocalHermesGlassTokens.current
    val scroll = rememberScrollState()
    val reach = with(LocalDensity.current) { TabReach.toPx() }
    // Where each word starts and how wide it is, read only while drawing.
    val words = remember(options.size) { List(options.size) { mutableStateOf(Offset.Zero) } }
    val place = animateFloatAsState(selectedIndex.toFloat(), spring(dampingRatio = 0.82f, stiffness = 420f), label = "tabPlace")
    val line = chosenInk()
    LaunchedEffect(selectedIndex, words) {
        val word = snapshotFlow { words.getOrNull(selectedIndex)?.value }.first { it != Offset.Zero } ?: return@LaunchedEffect
        val margin = reach * 4
        val (start, end) = word.x - margin to word.x + word.y + margin
        if (start < scroll.value) scroll.animateScrollTo(start.toInt()) else if (end > scroll.value + scroll.viewportSize) scroll.animateScrollTo((end - scroll.viewportSize).toInt())
    }
    Row(
        modifier = modifier
            .bleed(ShellRowBleed)
            .fillMaxWidth()
            .hermesFadingSides(scroll)
            .horizontalScroll(scroll)
            .padding(horizontal = 16.dp - TabReach)
            .drawBehind {
                if (words.isEmpty()) return@drawBehind
                val at = place.value.coerceIn(0f, words.lastIndex.toFloat())
                val from = words[at.toInt()].value
                val to = words[(at.toInt() + 1).coerceAtMost(words.lastIndex)].value
                val part = at - at.toInt()
                val height = 2.5.dp.toPx()
                drawRoundRect(
                    color = line,
                    topLeft = Offset(from.x + (to.x - from.x) * part, size.height - height - 5.dp.toPx()),
                    size = Size(from.y + (to.y - from.y) * part, height),
                    cornerRadius = CornerRadius(height / 2),
                )
            },
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val color by androidx.compose.animation.animateColorAsState(if (selected) MaterialTheme.colorScheme.onSurface else glass.mutedText, androidx.compose.animation.core.tween(220), label = "tabInk")
            Box(
                modifier = Modifier
                    .onPlaced { words[index].value = Offset(it.positionInParent().x + reach, it.size.width - 2 * reach) }
                    .height(44.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab, onClick = { onSelect(index) })
                    .semantics { this.selected = selected }
                    .testTag("$testTagPrefix$index")
                    .padding(horizontal = TabReach),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = style, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = color, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** The room a word of [ShellTextTabs] has on each side for a finger. */
private val TabReach = 11.dp
