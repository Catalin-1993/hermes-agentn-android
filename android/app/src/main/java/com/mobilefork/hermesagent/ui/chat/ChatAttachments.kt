package com.mobilefork.hermesagent.ui.chat

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.chat.rich.RichImage
import com.mobilefork.hermesagent.ui.chat.rich.RichImageViewer
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface

private val TrayHeight = 60.dp

/** What goes along with the next message, over the message box: pictures as they look, files by their name. */
@Composable
internal fun AttachmentTray(attachments: List<ChatAttachment>, onRemove: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("HermesChatAttachments"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attachments.forEach { attachment ->
            val picture = if (attachment.mimeType.startsWith("image/")) rememberAttachmentBitmap(attachment) else null
            val shape = RoundedCornerShape(18.dp)
            if (picture != null) {
                Box(Modifier.size(TrayHeight).hermesGlassSurface(shape, shadowRadius = 8.dp).clip(shape)) {
                    Image(picture, contentDescription = attachment.displayName, modifier = Modifier.size(TrayHeight), contentScale = ContentScale.Crop)
                    RemoveMark(Color.Black.copy(alpha = 0.55f), Color.White, Modifier.align(Alignment.TopEnd)) { onRemove(attachment.uri) }
                }
            } else {
                Row(
                    Modifier.height(TrayHeight).widthIn(max = 260.dp).hermesGlassSurface(shape, shadowRadius = 8.dp).clip(shape).padding(start = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShellRowIcon(R.drawable.ic_action_file)
                    Text(attachment.displayName, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val ink = MaterialTheme.colorScheme.onSurface
                    RemoveMark(ink.copy(alpha = 0.08f), ink) { onRemove(attachment.uri) }
                }
            }
        }
    }
}

/** A small cross in a circle, with a finger's room around it. */
@Composable
private fun RemoveMark(ground: Color, ink: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(22.dp).background(ground, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_action_close), contentDescription = LocalHermesStrings.current.removeAttachment(), tint = ink, modifier = Modifier.size(12.dp))
        }
    }
}

/** What came along with a message, over its words: each thing on its own, at the message's side of the page. */
@Composable
internal fun AttachmentPreviewColumn(attachments: List<ChatAttachment>, contentColor: Color, alignment: Alignment.Horizontal, onMenu: () -> Unit) {
    val strings = LocalHermesStrings.current
    var opened by remember { mutableStateOf<ChatAttachment?>(null) }
    if (attachments.isEmpty()) return
    Column(horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        attachments.forEach { AttachmentPreview(it, contentColor, onMenu) { opened = it } }
    }
    opened?.let { attachment ->
        if (rememberAttachmentBitmap(attachment) != null) {
            RichImageViewer(RichImage(url = attachment.uri, alt = attachment.displayName)) { opened = null }
        } else {
            ShellSheet(onDismiss = { opened = null }, testTag = "HermesChatAttachmentSheet") {
                ShellSheetHeader(attachment.displayName, note = strings.attachmentPreviewUnavailable())
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AttachmentPreview(attachment: ChatAttachment, contentColor: Color, onMenu: () -> Unit, onOpen: () -> Unit) {
    val image = rememberAttachmentBitmap(attachment)
    val strings = LocalHermesStrings.current
    val shape = RoundedCornerShape(20.dp)
    val touch = Modifier.combinedClickable(onLongClickLabel = LocalShellStrings.current.messageActions, onLongClick = onMenu, onClick = onOpen)
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = attachment.displayName,
            modifier = Modifier.widthIn(max = 260.dp).heightIn(min = 112.dp, max = 280.dp).clip(shape).then(touch).testTag("HermesChatImagePreview"),
            contentScale = ContentScale.Crop,
        )
    } else {
        Row(
            Modifier.widthIn(max = 300.dp).clip(shape).background(contentColor.copy(alpha = 0.05f)).then(touch).padding(horizontal = 16.dp, vertical = 12.dp).testTag("HermesChatImagePreview"),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShellRowIcon(if (attachment.mimeType.startsWith("image/")) R.drawable.ic_action_image else R.drawable.ic_action_file)
            Column(Modifier.weight(1f, fill = false)) {
                Text(attachment.displayName, style = MaterialTheme.typography.bodyMedium, color = contentColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
                QuietMetaText(text = attachment.mimeType.ifBlank { strings.genericAttachmentLabel() }, color = contentColor)
            }
        }
    }
}

@Composable
private fun rememberAttachmentBitmap(attachment: ChatAttachment): ImageBitmap? {
    val context = LocalContext.current
    return remember(attachment.uri) {
        runCatching {
            context.contentResolver.openInputStream(Uri.parse(attachment.uri))?.use { stream -> BitmapFactory.decodeStream(stream)?.asImageBitmap() }
        }.getOrNull()
    }
}
