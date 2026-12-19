package com.mobilefork.hermesagent.ui.chat.rich

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Rocket
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.ui.chat.chatReplyAnnotated
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

private val TileShape = RoundedCornerShape(18.dp)
private val SmallShape = RoundedCornerShape(14.dp)
private val PillShape = RoundedCornerShape(50)
private val PictureShape = RoundedCornerShape(16.dp)

/** The quiet fill and edge every tile of a ```ui block shares, so all of them read as one set. */
private data class UiSurfaces(
    val well: Color,
    val wellBorder: Color,
    val line: Color,
    val muted: Color,
    val accent: Color,
    val accentSoft: Color,
    val onSurface: Color,
)

@Composable
private fun uiSurfaces(): UiSurfaces {
    val scheme = MaterialTheme.colorScheme
    val glass = LocalHermesGlassTokens.current
    return remember(scheme, glass) {
        UiSurfaces(
            well = scheme.onSurface.copy(alpha = 0.055f),
            wellBorder = scheme.onSurface.copy(alpha = 0.08f),
            line = scheme.onSurface.copy(alpha = 0.10f),
            muted = glass.mutedText,
            accent = scheme.primary,
            accentSoft = scheme.primary.copy(alpha = 0.14f),
            onSurface = scheme.onSurface,
        )
    }
}

/** A ```ui block drawn with the app's own components, top to bottom. */
@Composable
internal fun RichUi(document: UiDocument, onSendPrompt: (String) -> Unit, modifier: Modifier = Modifier) {
    val surfaces = uiSurfaces()
    Column(
        modifier = modifier.fillMaxWidth().testTag("HermesRichUi"),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (document.title.isNotBlank() || document.subtitle.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (document.title.isNotBlank()) {
                    Text(document.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                if (document.subtitle.isNotBlank()) {
                    Text(document.subtitle, style = MaterialTheme.typography.bodyMedium, color = surfaces.muted)
                }
            }
        }
        document.nodes.forEach { node -> UiNodeView(node, surfaces, onSendPrompt) }
    }
}

@Composable
private fun UiNodeView(node: UiNode, surfaces: UiSurfaces, onSendPrompt: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val ownHeading = node.kind == UiKind.Header || node.kind == UiKind.Section ||
            node.kind == UiKind.Callout || node.kind == UiKind.Chart
        if (!ownHeading && (node.title.isNotBlank() || node.subtitle.isNotBlank())) {
            NodeHeading(node.title, node.subtitle, surfaces)
        }
        when (node.kind) {
            UiKind.Header -> HeaderView(node, surfaces)
            UiKind.Cards -> CardsView(node, surfaces, onSendPrompt)
            UiKind.Facts -> FactsView(node, surfaces)
            UiKind.Steps -> StepsView(node, surfaces)
            UiKind.Flow -> FlowView(node, surfaces)
            UiKind.Levels -> LevelsView(node, surfaces)
            UiKind.Compare -> CompareView(node, surfaces)
            UiKind.Gallery -> GalleryView(node, surfaces)
            UiKind.List -> MediaListView(node, surfaces, onSendPrompt)
            UiKind.Timeline -> TimelineView(node, surfaces)
            UiKind.Callout -> CalloutView(node, surfaces)
            UiKind.Chips -> ChipRow(node.badges, surfaces)
            UiKind.Choices -> ChoicesView(node, surfaces, onSendPrompt)
            UiKind.Progress -> ProgressView(node, surfaces)
            UiKind.Text -> ProseText(node.text, surfaces)
            UiKind.Chart -> node.chart?.let { RichChart(it) }
            UiKind.Actions -> ActionsView(node, surfaces, onSendPrompt)
            UiKind.Divider -> HorizontalDivider(color = surfaces.line)
            UiKind.Section -> SectionView(node, surfaces)
        }
    }
}

@Composable
private fun NodeHeading(title: String, subtitle: String, surfaces: UiSurfaces) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (title.isNotBlank()) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        if (subtitle.isNotBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = surfaces.muted)
        }
    }
}

@Composable
private fun ProseText(text: String, surfaces: UiSurfaces, muted: Boolean = false) {
    if (text.isBlank()) return
    val annotated = remember(text) { chatReplyAnnotated(text) }
    Text(
        annotated,
        style = MaterialTheme.typography.bodyMedium,
        color = if (muted) surfaces.muted else surfaces.onSurface,
    )
}

@Composable
private fun SectionView(node: UiNode, surfaces: UiSurfaces) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (node.title.isNotBlank()) {
            Text(node.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        ProseText(node.text.ifBlank { node.subtitle }, surfaces, muted = true)
    }
}

/** A cover: picture, title, small pills such as "Recipe · 4 servings · 2 hours", and a line under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeaderView(node: UiNode, surfaces: UiSurfaces) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (node.image.isNotBlank()) {
            RichPicture(url = node.image, description = node.title, aspectRatio = 16f / 9f, shape = PictureShape)
        }
        if (node.title.isNotBlank()) {
            Text(node.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
        if (node.badges.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                node.badges.forEachIndexed { index, badge ->
                    Pill(badge, surfaces, accent = index == 0)
                }
            }
        }
        val line = node.subtitle.ifBlank { node.text }
        if (line.isNotBlank()) ProseText(line, surfaces, muted = true)
    }
}

@Composable
private fun Pill(text: String, surfaces: UiSurfaces, accent: Boolean = false) {
    Text(
        text = text,
        modifier = Modifier
            .clip(PillShape)
            .background(if (accent) surfaces.accentSoft else surfaces.well)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = if (accent) surfaces.accent else surfaces.onSurface.copy(alpha = 0.86f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(chips: List<String>, surfaces: UiSurfaces) {
    if (chips.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chips.forEach { Pill(it, surfaces) }
    }
}

/** Equal tiles in rows: an icon, a title and a line or two, like a feature overview. */
@Composable
private fun CardsView(node: UiNode, surfaces: UiSurfaces, onSendPrompt: (String) -> Unit) {
    val columns = node.columns.coerceIn(1, 3).let { if (node.items.size == 1) 1 else it }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        node.items.chunked(columns).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { item ->
                    val send = item.send
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(TileShape)
                            .background(surfaces.well)
                            .border(1.dp, surfaces.wellBorder, TileShape)
                            .then(if (send.isNotBlank()) Modifier.clickable(role = Role.Button) { onSendPrompt(send) } else Modifier)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (item.image.isNotBlank()) {
                            RichPicture(
                                url = item.image,
                                description = item.title,
                                aspectRatio = 16f / 10f,
                                shape = SmallShape,
                                showSource = false,
                            )
                            Spacer(Modifier.height(2.dp))
                        } else {
                            uiIcon(item.icon)?.let { icon ->
                                Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp), tint = surfaces.onSurface)
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                        if (item.badge.isNotBlank()) Pill(item.badge, surfaces, accent = true)
                        if (item.title.isNotBlank()) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        if (item.value.isNotBlank()) {
                            Text(item.value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        }
                        if (item.text.isNotBlank()) {
                            Text(item.text, style = MaterialTheme.typography.bodySmall, color = surfaces.muted)
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Short key facts side by side: time, difficulty, servings. */
@Composable
private fun FactsView(node: UiNode, surfaces: UiSurfaces) {
    val perRow = if (node.items.size == 4) 2 else 3
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        node.items.chunked(perRow).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(SmallShape)
                            .background(surfaces.well)
                            .border(1.dp, surfaces.wellBorder, SmallShape)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        uiIcon(item.icon)?.let { icon ->
                            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = surfaces.muted)
                            Spacer(Modifier.height(2.dp))
                        }
                        if (item.title.isNotBlank()) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val detail = item.value.ifBlank { item.text }
                        if (detail.isNotBlank()) {
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = surfaces.muted, maxLines = 3)
                        }
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Numbered steps joined by a thin line, each with an optional picture of how it should look. */
@Composable
private fun StepsView(node: UiNode, surfaces: UiSurfaces) {
    Column {
        node.items.forEachIndexed { index, item ->
            val last = index == node.items.lastIndex
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(
                    modifier = Modifier.width(34.dp).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(surfaces.accentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            item.badge.ifBlank { "${index + 1}" },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = surfaces.accent,
                            maxLines = 1,
                        )
                    }
                    if (!last) {
                        Box(
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .width(1.5.dp)
                                .weight(1f)
                                .background(surfaces.line),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp, bottom = if (last) 0.dp else 18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (item.title.isNotBlank()) {
                        Text(
                            item.title,
                            modifier = Modifier.padding(top = 3.dp),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (item.text.isNotBlank()) ProseText(item.text, surfaces)
                    if (item.time.isNotBlank()) {
                        Text(item.time, style = MaterialTheme.typography.labelSmall, color = surfaces.muted)
                    }
                    if (item.image.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        RichPicture(url = item.image, description = item.title, aspectRatio = 16f / 10f, shape = PictureShape)
                    }
                }
            }
        }
    }
}

/** A process from top to bottom: framed stages with an arrow between each. */
@Composable
private fun FlowView(node: UiNode, surfaces: UiSurfaces) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        node.items.forEachIndexed { index, item ->
            val edge = index == 0 || index == node.items.lastIndex
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SmallShape)
                    .background(if (edge) surfaces.accentSoft.copy(alpha = 0.10f) else surfaces.well)
                    .border(1.dp, if (edge) surfaces.accent.copy(alpha = 0.35f) else surfaces.wellBorder, SmallShape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                uiIcon(item.icon)?.let { icon ->
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = surfaces.muted)
                }
                if (item.title.isNotBlank()) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
                if (item.text.isNotBlank()) {
                    Text(item.text, style = MaterialTheme.typography.bodySmall, color = surfaces.muted, textAlign = TextAlign.Center)
                }
            }
            if (index < node.items.lastIndex) {
                Icon(
                    Icons.Outlined.ArrowDownward,
                    contentDescription = null,
                    tint = surfaces.muted,
                    modifier = Modifier.padding(vertical = 4.dp).size(18.dp),
                )
            }
        }
    }
}

/** Layers of a stack: a level badge, a title, the tools as pills and a line on what it does. */
@Composable
private fun LevelsView(node: UiNode, surfaces: UiSurfaces) {
    Column {
        node.items.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = surfaces.line)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.badge.isNotBlank()) {
                    Row { Pill(item.badge, surfaces, accent = true) }
                }
                if (item.title.isNotBlank()) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                ChipRow(item.chips, surfaces)
                if (item.text.isNotBlank()) ProseText(item.text, surfaces, muted = true)
            }
        }
    }
}

/** Two or three things side by side, then how they differ, line by line. */
@Composable
private fun CompareView(node: UiNode, surfaces: UiSurfaces) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (node.items.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                node.items.take(3).forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(TileShape)
                            .background(surfaces.well)
                            .border(1.dp, surfaces.wellBorder, TileShape)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (item.image.isNotBlank()) {
                            RichPicture(item.image, item.title, aspectRatio = 4f / 3f, shape = SmallShape, showSource = false)
                        } else {
                            uiIcon(item.icon)?.let { Icon(it, contentDescription = null, modifier = Modifier.size(24.dp)) }
                        }
                        if (item.title.isNotBlank()) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        if (item.text.isNotBlank()) {
                            Text(item.text, style = MaterialTheme.typography.bodySmall, color = surfaces.muted)
                        }
                    }
                }
            }
        }
        if (node.rows.isNotEmpty()) {
            val headers = node.headers
            Column {
                if (headers.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        Spacer(Modifier.weight(1.2f))
                        headers.take(3).forEach { name ->
                            Text(
                                name,
                                modifier = Modifier.weight(1f).padding(start = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = surfaces.muted,
                                maxLines = 2,
                            )
                        }
                    }
                }
                node.rows.forEach { row ->
                    HorizontalDivider(color = surfaces.line)
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                        Text(
                            row.title,
                            modifier = Modifier.weight(1.2f),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = surfaces.muted,
                        )
                        row.values.take(3).forEach { value ->
                            Text(value, modifier = Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.bodySmall)
                        }
                        repeat((headers.size.coerceAtMost(3) - row.values.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Pictures with a title and a line each: one wide, or two to a row. */
@Composable
private fun GalleryView(node: UiNode, surfaces: UiSurfaces) {
    if (node.items.size == 1) {
        val item = node.items.single()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RichPicture(item.image, item.title, aspectRatio = 16f / 10f, shape = PictureShape)
            CaptionBlock(item, surfaces)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        node.items.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { item ->
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RichPicture(item.image, item.title, aspectRatio = 5f / 4f, shape = PictureShape)
                        CaptionBlock(item, surfaces)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CaptionBlock(item: UiItem, surfaces: UiSurfaces) {
    if (item.title.isNotBlank()) {
        Text(
            item.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (item.text.isNotBlank()) {
        Text(item.text, style = MaterialTheme.typography.bodySmall, color = surfaces.muted, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** Rows with a thumbnail or icon on the left, a title and a line on the right. */
@Composable
private fun MediaListView(node: UiNode, surfaces: UiSurfaces, onSendPrompt: (String) -> Unit) {
    Column {
        node.items.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = surfaces.line)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (item.send.isNotBlank()) {
                            Modifier.clip(SmallShape).clickable(role = Role.Button) { onSendPrompt(item.send) }
                        } else {
                            Modifier
                        },
                    ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                when {
                    item.image.isNotBlank() -> Box(modifier = Modifier.width(112.dp)) {
                        RichPicture(item.image, item.title, aspectRatio = 4f / 3f, shape = SmallShape, showSource = false)
                    }
                    uiIcon(item.icon) != null -> Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(surfaces.well),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(uiIcon(item.icon)!!, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (item.title.isNotBlank()) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (item.text.isNotBlank()) {
                        Text(item.text, style = MaterialTheme.typography.bodySmall, color = surfaces.muted)
                    }
                }
                if (item.value.isNotBlank()) {
                    Text(item.value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Dates down a line: when, what, and a word on it. */
@Composable
private fun TimelineView(node: UiNode, surfaces: UiSurfaces) {
    Column {
        node.items.forEachIndexed { index, item ->
            val last = index == node.items.lastIndex
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(
                    modifier = Modifier.width(22.dp).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (index == 0) surfaces.accent else surfaces.muted.copy(alpha = 0.6f)),
                    )
                    if (!last) {
                        Box(
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .width(1.5.dp)
                                .weight(1f)
                                .background(surfaces.line),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).padding(start = 8.dp, bottom = if (last) 0.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (item.time.isNotBlank()) {
                        Text(item.time, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = surfaces.accent)
                    }
                    if (item.title.isNotBlank()) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (item.text.isNotBlank()) {
                        Text(item.text, style = MaterialTheme.typography.bodySmall, color = surfaces.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun CalloutView(node: UiNode, surfaces: UiSurfaces) {
    val glass = LocalHermesGlassTokens.current
    val (tint, icon) = when (node.tone) {
        UiTone.Info -> surfaces.accent to Icons.Outlined.Info
        UiTone.Tip -> Color(0xFFD4A017) to Icons.Outlined.Lightbulb
        UiTone.Warning -> Color(0xFFFF9F0A) to Icons.Outlined.Warning
        UiTone.Success -> glass.success to Icons.Outlined.CheckCircle
        UiTone.Danger -> MaterialTheme.colorScheme.error to Icons.Outlined.Warning
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SmallShape)
            .background(tint.copy(alpha = 0.10f))
            .border(1.dp, tint.copy(alpha = 0.28f), SmallShape)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (node.title.isNotBlank()) {
                Text(node.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            ProseText(node.text.ifBlank { node.subtitle }, surfaces)
        }
    }
}

@Composable
private fun ProgressView(node: UiNode, surfaces: UiSurfaces) {
    val palette = listOf(surfaces.accent, LocalHermesGlassTokens.current.success, Color(0xFFFF9F0A), Color(0xFFAF52DE))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        node.items.forEachIndexed { index, item ->
            val max = item.max ?: 100.0
            val fraction = ((item.number ?: 0.0) / max).toFloat().coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        item.text.ifBlank { item.value },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = palette[index % palette.size],
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(PillShape)
                        .background(surfaces.well),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(8.dp)
                            .clip(PillShape)
                            .background(palette[index % palette.size]),
                    )
                }
            }
        }
    }
}

/** Buttons that put a ready question to the agent, as if the person had typed it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionsView(node: UiNode, surfaces: UiSurfaces, onSendPrompt: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        node.items.forEach { item ->
            val prompt = item.send.ifBlank { item.title }
            Row(
                modifier = Modifier
                    .clip(PillShape)
                    .border(1.dp, surfaces.line, PillShape)
                    .clickable(role = Role.Button) { onSendPrompt(prompt) }
                    .padding(horizontal = 14.dp, vertical = 9.dp)
                    .testTag("HermesRichUiAction"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                uiIcon(item.icon)?.let { Icon(it, contentDescription = null, modifier = Modifier.size(16.dp), tint = surfaces.accent) }
                Text(item.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Questions with options, filled in by tapping, then sent to the agent as one message. Once sent the
 * answers stay as chosen and cannot be sent twice.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoicesView(node: UiNode, surfaces: UiSurfaces, onSendPrompt: (String) -> Unit) {
    val shell = LocalShellStrings.current
    val key = remember(node) { node.questions.hashCode() }
    val picked = remember(key) {
        mutableStateMapOf<Int, Set<Int>>().apply {
            node.questions.forEachIndexed { index, question ->
                if (question.selected.isNotEmpty()) put(index, question.selected.toSet())
            }
        }
    }
    var sent by rememberSaveable(key) { mutableStateOf(false) }
    val answer = choicesAnswerText(node.questions, picked.toMap())
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        node.questions.forEachIndexed { index, question ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (question.label.isNotBlank()) {
                    Text(
                        if (node.questions.size > 1) "${index + 1}. ${question.label}" else question.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                val chosen = picked[index].orEmpty()
                val short = question.options.all { it.length <= 8 }
                val onPick: (Int) -> Unit = { option ->
                    if (!sent) {
                        picked[index] = if (question.multiple) {
                            if (option in chosen) chosen - option else chosen + option
                        } else {
                            setOf(option)
                        }
                    }
                }
                if (short) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        question.options.forEachIndexed { option, label ->
                            ChoiceOption(label, option in chosen, question.multiple, surfaces, enabled = !sent) { onPick(option) }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        question.options.forEachIndexed { option, label ->
                            ChoiceOption(label, option in chosen, question.multiple, surfaces, enabled = !sent) { onPick(option) }
                        }
                    }
                }
            }
        }
        val ready = answer.isNotBlank() && !sent
        val fill by animateColorAsState(if (ready) surfaces.onSurface else surfaces.well, label = "choicesSubmit")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(PillShape)
                .background(fill)
                .then(
                    if (ready) {
                        Modifier.clickable(role = Role.Button) {
                            sent = true
                            onSendPrompt(answer)
                        }
                    } else {
                        Modifier
                    },
                )
                .testTag("HermesRichUiSubmit"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (sent) shell.extra.richSent else node.submit.ifBlank { shell.extra.richSend },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (ready) MaterialTheme.colorScheme.surface else surfaces.muted,
            )
        }
    }
}

@Composable
private fun ChoiceOption(
    label: String,
    selected: Boolean,
    multiple: Boolean,
    surfaces: UiSurfaces,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(SmallShape)
            .clickable(enabled = enabled, role = if (multiple) Role.Checkbox else Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val shape = if (multiple) RoundedCornerShape(6.dp) else CircleShape
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(shape)
                .background(if (selected) surfaces.onSurface else Color.Transparent)
                .border(1.5.dp, if (selected) surfaces.onSurface else surfaces.muted.copy(alpha = 0.6f), shape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                if (multiple) {
                    Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(16.dp))
                } else {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface))
                }
            }
        }
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** The icon a ```ui entry names, from a small fixed set, or null when the name is not one of them. */
internal fun uiIcon(name: String): ImageVector? {
    if (name.isBlank()) return null
    val key = name.trim().lowercase().replace(' ', '_').replace('-', '_')
    return UI_ICONS[key]
}

private val UI_ICONS: Map<String, ImageVector> = buildMap {
    fun alias(icon: ImageVector, vararg names: String) = names.forEach { name -> this[name] = icon }
    alias(Icons.Outlined.Dashboard, "cards", "layout", "grid", "dashboard", "layouts")
    alias(Icons.Outlined.BarChart, "chart", "charts", "bar_chart", "stats", "analytics", "statistics")
    alias(Icons.Outlined.PieChart, "pie", "pie_chart", "donut", "share")
    alias(Icons.AutoMirrored.Outlined.ShowChart, "line_chart", "show_chart", "trend")
    alias(Icons.Outlined.AccountTree, "diagram", "diagrams", "flow", "flowchart", "tree", "architecture")
    alias(Icons.Outlined.Image, "image", "images", "photo", "picture", "pictures", "gallery")
    alias(Icons.Outlined.Map, "map", "maps", "route")
    alias(Icons.Outlined.LocationOn, "location", "pin", "place", "address")
    alias(Icons.Outlined.Tune, "tools", "sliders", "tune", "calculator", "interactive", "controls", "filter")
    alias(Icons.Outlined.ViewInAr, "3d", "cube", "animation", "ar", "model")
    alias(Icons.AutoMirrored.Outlined.MenuBook, "book", "education", "lesson", "learn", "guide", "educational")
    alias(Icons.Outlined.School, "school", "study", "course")
    alias(Icons.Outlined.Schedule, "clock", "time", "duration", "hours")
    alias(Icons.Outlined.Timer, "timer", "stopwatch")
    alias(Icons.Outlined.CalendarMonth, "calendar", "date", "event", "day")
    alias(Icons.Outlined.Restaurant, "chef", "cooking", "food", "restaurant", "recipe", "dish", "kitchen", "meal")
    alias(Icons.Outlined.Groups, "people", "users", "team", "group", "servings", "portions", "family")
    alias(Icons.Outlined.Person, "person", "user", "profile", "account")
    alias(Icons.Outlined.Star, "star", "rating", "favorite", "featured")
    alias(Icons.Outlined.CheckCircle, "check", "done", "success", "ok", "complete")
    alias(Icons.Outlined.Warning, "warning", "alert", "risk", "danger")
    alias(Icons.Outlined.Info, "info", "about", "help")
    alias(Icons.Outlined.Bolt, "bolt", "energy", "fast", "power", "electric")
    alias(Icons.Outlined.Speed, "speed", "performance", "difficulty", "level")
    alias(Icons.Outlined.AttachMoney, "money", "price", "cost", "dollar", "euro", "budget", "revenue")
    alias(Icons.Outlined.AccountBalanceWallet, "wallet", "finance", "portfolio", "savings", "investment")
    alias(Icons.Outlined.FavoriteBorder, "heart", "health", "love", "cardio")
    alias(Icons.Outlined.Psychology, "brain", "ai", "psychology", "mind", "thinking")
    alias(Icons.Outlined.SmartToy, "robot", "agent", "bot", "assistant")
    alias(Icons.Outlined.Code, "code", "dev", "programming", "developer", "api")
    alias(Icons.Outlined.Terminal, "terminal", "command", "shell", "cli")
    alias(Icons.Outlined.Cloud, "cloud", "online", "server")
    alias(Icons.Outlined.Storage, "database", "storage", "ssd", "disk", "data")
    alias(Icons.Outlined.Memory, "cpu", "memory", "ram", "chip", "processor", "hardware")
    alias(Icons.Outlined.PhoneAndroid, "phone", "mobile", "android", "device")
    alias(Icons.Outlined.Public, "globe", "web", "world", "internet", "global")
    alias(Icons.Outlined.Lock, "lock", "security", "private", "privacy")
    alias(Icons.Outlined.Shield, "shield", "safety", "protection", "safe")
    alias(Icons.Outlined.Search, "search", "find", "lookup")
    alias(Icons.Outlined.TravelExplore, "research", "explore", "discover")
    alias(Icons.Outlined.DirectionsCar, "car", "drive", "vehicle")
    alias(Icons.Outlined.Flight, "plane", "flight", "travel", "trip")
    alias(Icons.Outlined.Home, "home", "house")
    alias(Icons.Outlined.Science, "science", "lab", "chemistry", "molecule", "experiment")
    alias(Icons.Outlined.MedicalServices, "medical", "doctor", "hospital", "medicine")
    alias(Icons.Outlined.FitnessCenter, "fitness", "gym", "workout", "exercise", "sport")
    alias(Icons.AutoMirrored.Outlined.TrendingUp, "trending_up", "growth", "up", "increase", "gain")
    alias(Icons.AutoMirrored.Outlined.TrendingDown, "trending_down", "down", "decline", "decrease", "loss")
    alias(Icons.Outlined.Insights, "insights", "insight", "analysis")
    alias(Icons.Outlined.Lightbulb, "idea", "lightbulb", "tip", "hint")
    alias(Icons.Outlined.Rocket, "rocket", "launch", "start", "startup")
    alias(Icons.Outlined.Settings, "settings", "gear", "config", "setup")
    alias(Icons.Outlined.Build, "build", "construction", "repair", "fix")
    alias(Icons.Outlined.Description, "document", "file", "doc", "article", "report", "notes")
    alias(Icons.Outlined.Folder, "folder", "files", "project")
    alias(Icons.Outlined.Movie, "video", "movie", "film", "youtube")
    alias(Icons.Outlined.MusicNote, "music", "audio", "sound", "song")
    alias(Icons.Outlined.WaterDrop, "water", "drop", "liquid", "rain")
    alias(Icons.Outlined.LocalFireDepartment, "fire", "heat", "hot", "calories", "burn")
    alias(Icons.Outlined.WbSunny, "sun", "weather", "summer", "solar")
    alias(Icons.Outlined.NightsStay, "moon", "night", "sleep")
    alias(Icons.Outlined.Eco, "leaf", "nature", "eco", "plant", "green", "environment")
    alias(Icons.Outlined.Flag, "flag", "goal", "target", "milestone", "finish")
    alias(Icons.Outlined.Extension, "puzzle", "plugin", "extension", "integration")
    alias(Icons.Outlined.Hub, "hub", "network", "connections", "graph")
    alias(Icons.Outlined.Layers, "layers", "stack", "levels")
    alias(Icons.Outlined.Link, "link", "url", "connection")
    alias(Icons.Outlined.MailOutline, "mail", "email", "inbox")
    alias(Icons.Outlined.ChatBubbleOutline, "chat", "message", "conversation", "comment")
    alias(Icons.Outlined.PlayArrow, "play", "run", "watch")
    alias(Icons.Outlined.ShoppingCart, "cart", "shop", "shopping", "buy", "store")
    alias(Icons.Outlined.Key, "key", "password", "access")
    alias(Icons.Outlined.EmojiEvents, "trophy", "award", "win", "winner", "prize")
    alias(Icons.Outlined.Visibility, "eye", "view", "vision", "visible")
    alias(Icons.Outlined.Palette, "palette", "design", "art", "color", "style")
    alias(Icons.Outlined.Translate, "translate", "language", "languages")
    alias(Icons.Outlined.Newspaper, "news", "newspaper", "press")
    alias(Icons.Outlined.WorkOutline, "work", "job", "business", "career", "office")
    alias(Icons.Outlined.Bookmark, "bookmark", "saved", "save")
    alias(Icons.Outlined.Refresh, "refresh", "cycle", "loop", "repeat", "update")
    alias(Icons.Outlined.BugReport, "bug", "debug", "issue")
    alias(Icons.Outlined.Gavel, "law", "legal", "gavel", "rules")
    alias(Icons.Outlined.SportsSoccer, "football", "soccer", "ball")
    alias(Icons.Outlined.SportsEsports, "game", "gaming", "games")
}
