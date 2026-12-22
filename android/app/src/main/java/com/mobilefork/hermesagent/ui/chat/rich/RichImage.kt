package com.mobilefork.hermesagent.ui.chat.rich

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.HermesNetworkPolicy
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import java.net.URI

private val PictureShape = RoundedCornerShape(20.dp)
private val TileShape = RoundedCornerShape(16.dp)

/**
 * The site a picture comes from, as a short name for its corner: `www.bbc.co.uk` reads "bbc",
 * `images.example.com` reads "example". Blank when the address cannot be read.
 */
internal fun imageSourceLabel(url: String): String {
    val host = runCatching { URI(url).host }.getOrNull()?.lowercase()?.removePrefix("www.") ?: return ""
    val labels = host.split('.').filter { it.isNotBlank() }
    if (labels.size < 2) return host
    val secondLevel = setOf("co", "com", "org", "net", "gov", "ac", "edu")
    return if (labels.size >= 3 && labels[labels.size - 2] in secondLevel) {
        labels[labels.size - 3]
    } else {
        labels[labels.size - 2]
    }
}

/**
 * Pictures from a reply: one fills the width with its source in the corner, more sit two to a row
 * with their captions under them, as a gallery. A tap opens a picture on its own, where it zooms.
 */
@Composable
internal fun RichImageGroup(images: List<RichImage>, modifier: Modifier = Modifier) {
    if (images.isEmpty()) return
    var open by rememberSaveable(images) { mutableStateOf(-1) }
    if (images.size == 1) {
        val image = images.single()
        Column(
            modifier = modifier.fillMaxWidth().testTag("HermesRichImages"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RichPicture(
                url = image.url,
                description = image.alt,
                aspectRatio = 16f / 10f,
                shape = PictureShape,
                onOpen = { open = 0 },
            )
            if (image.alt.isNotBlank()) {
                Text(
                    image.alt,
                    modifier = Modifier.padding(horizontal = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalHermesGlassTokens.current.mutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth().testTag("HermesRichImages"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            images.chunked(2).forEachIndexed { rowIndex, pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEachIndexed { column, image ->
                        val at = rowIndex * 2 + column
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            RichPicture(
                                url = image.url,
                                description = image.alt,
                                aspectRatio = 5f / 4f,
                                shape = TileShape,
                                onOpen = { open = at },
                            )
                            if (image.alt.isNotBlank()) {
                                Text(
                                    image.alt,
                                    modifier = Modifier.padding(horizontal = 2.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    images.getOrNull(open)?.let { image ->
        RichImageViewer(image = image, onDismiss = { open = -1 })
    }
}

/**
 * One picture in a rounded frame. It loads only over https and only while the phone may go online;
 * otherwise, or when the address leads nowhere, the frame says so calmly instead of breaking.
 */
@Composable
internal fun RichPicture(
    url: String,
    description: String,
    aspectRatio: Float,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    showSource: Boolean = true,
    onOpen: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val glass = LocalHermesGlassTokens.current
    val shell = LocalShellStrings.current
    val well = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val allowed = remember(url) {
        isDrawableImageUrl(url) && !HermesNetworkPolicy.isExternalNetworkBlocked(context, url)
    }
    var failed by remember(url) { mutableStateOf(!allowed) }
    val source = remember(url) { imageSourceLabel(url) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(shape)
            .background(well)
            .then(if (onOpen != null && !failed) Modifier.clickable(onClick = onOpen) else Modifier)
            .testTag("HermesRichPicture"),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(12.dp),
            ) {
                Icon(Icons.Outlined.Image, contentDescription = null, tint = glass.mutedText, modifier = Modifier.size(22.dp))
                Text(
                    shell.extra.richImageUnavailable,
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.mutedText,
                    maxLines = 1,
                )
            }
        } else {
            AsyncImage(
                model = ImageRequest.Builder(context).data(url).crossfade(220).build(),
                contentDescription = description.ifBlank { null },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onState = { state -> if (state is AsyncImagePainter.State.Error) failed = true },
            )
            if (showSource && source.isNotBlank()) {
                Text(
                    text = source,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A picture on its own over a dark backdrop: pinch to zoom, double tap to reset, its page a tap away. */
@Composable
internal fun RichImageViewer(image: RichImage, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val shell = LocalShellStrings.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("HermesRichImageViewer"),
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(image.url).crossfade(true).build(),
                contentDescription = image.alt.ifBlank { null },
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInputZoom(
                        onTransform = { pan, zoom ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                        },
                        onDoubleTap = {
                            scale = 1f
                            offset = Offset.Zero
                        },
                    )
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            ShellRoundButton(
                iconRes = R.drawable.ic_action_close,
                contentDescription = shell.extra.widgetClose,
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(8.dp),
                testTag = "HermesRichImageViewerClose",
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (image.alt.isNotBlank()) {
                    Text(image.alt, style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 3)
                }
                // A file of the person's own has no page to open.
                if (image.url.startsWith("http")) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        imageSourceLabel(image.url),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(image.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                            .testTag("HermesRichImageOpen"),
                    ) {
                        Text(
                            shell.extra.richOpenInBrowser,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}

private fun Modifier.pointerInputZoom(onTransform: (Offset, Float) -> Unit, onDoubleTap: () -> Unit): Modifier =
    this
        .then(
            Modifier.pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ -> onTransform(pan, zoom) }
            },
        )
        .then(
            Modifier.pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onDoubleTap() })
            },
        )

/** A Markdown table from the reply, straight on the page: its cells start where the words around it do. */
@Composable
internal fun RichTableCard(table: RichSegment.Table, modifier: Modifier = Modifier) {
    val spec = remember(table) { ChartSpec(kind = ChartKind.Table, columns = table.columns, rows = table.rows) }
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(modifier.fillMaxWidth().testTag("HermesRichTable")) { RichChart(spec) }
    }
}
