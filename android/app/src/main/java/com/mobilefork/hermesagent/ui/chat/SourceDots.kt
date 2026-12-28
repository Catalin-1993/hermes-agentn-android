package com.mobilefork.hermesagent.ui.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.ui.i18n.LocalConversationStrings
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

private val DOT = 20.dp
private val DOT_GAP = 5.dp
private const val MOST_DOTS = 4
private val LIGHT_GROUND = Color(0xFFECECEE)

/**
 * Where a reply comes from, after its buttons: a small round icon for each of the main websites, and how many
 * more there are. A press opens the whole list.
 */
@Composable
internal fun SourceDots(sources: List<ReplySource>, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val main = remember(sources) { mainSources(sources) }
    if (main.isEmpty()) return
    val name = LocalConversationStrings.current.sources
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        // On a narrow phone fewer fit; the number says the rest.
        val fitting = ((maxWidth - 36.dp) / (DOT + DOT_GAP)).toInt().coerceIn(1, MOST_DOTS)
        val shown = main.take(fitting)
        Row(
            modifier = Modifier
                .height(42.dp)
                .clip(CircleShape)
                .clickable(onClick = onOpen)
                .padding(horizontal = 8.dp)
                .testTag("HermesReplySourceDots")
                .clearAndSetSemantics {
                    contentDescription = "$name: " + shown.joinToString { it.site.ifBlank { it.detail.ifBlank { it.title } } }
                    role = Role.Button
                    onClick { onOpen(); true }
                },
            horizontalArrangement = Arrangement.spacedBy(DOT_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            shown.forEach { SourceIcon(it, DOT) }
            if (main.size > shown.size) {
                Text("+${main.size - shown.size}", style = MaterialTheme.typography.labelMedium, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1)
            }
        }
    }
}

/** One source as a round icon: the website's own, its first letter until that is here, or what it is in the app. */
@Composable
internal fun SourceIcon(source: ReplySource, size: Dp, modifier: Modifier = Modifier) {
    val site = source.site
    val ink = MaterialTheme.colorScheme.onSurface
    val dark = ink.luminance() > 0.5f
    val context = LocalContext.current
    var icon by remember(site) { mutableStateOf(SiteIcons.ready(site)) }
    LaunchedEffect(site) { if (icon == null && site.isNotEmpty()) icon = SiteIcons.of(context, site) }
    val arrived by animateFloatAsState(if (icon != null) 1f else 0f, tween(220), label = "siteIcon")
    Box(modifier.size(size).clip(CircleShape).background(ink.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
        val here = icon
        when {
            // Icons are drawn for a light page, so on a dark one they bring their own white with them.
            here != null -> Box(Modifier.fillMaxSize().graphicsLayer { alpha = arrived }.background(if (dark) Color.White else Color.Transparent), contentAlignment = Alignment.Center) {
                Image(
                    here.picture,
                    contentDescription = null,
                    contentScale = if (here.seeThrough) ContentScale.Fit else ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    // One drawn on white would lose its round edge on a light page.
                    colorFilter = if (dark || here.seeThrough) null else ColorFilter.tint(LIGHT_GROUND, BlendMode.Multiply),
                    modifier = if (here.seeThrough) Modifier.size(size * 0.66f) else Modifier.fillMaxSize(),
                )
            }
            site.isNotEmpty() -> Text(
                site.first().uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = with(LocalDensity.current) { (size * 0.5f).toSp() }, lineHeight = with(LocalDensity.current) { (size * 0.6f).toSp() }),
                fontWeight = FontWeight.SemiBold,
                color = LocalHermesGlassTokens.current.mutedText,
                maxLines = 1,
            )
            else -> Icon(painterResource(source.icon), contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.62f))
        }
    }
}
