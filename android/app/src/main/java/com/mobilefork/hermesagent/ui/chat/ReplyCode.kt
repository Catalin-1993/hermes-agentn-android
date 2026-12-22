package com.mobilefork.hermesagent.ui.chat

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.bleed
import com.mobilefork.hermesagent.ui.theme.HermesEasing
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesFadingSides
import kotlinx.coroutines.delay

/** Code in a reply: as it was written, on a quiet ground of its own, with what language it is and a way to copy it. */
@Composable
internal fun ReplyCode(part: ReplyPart.Code) {
    val context = LocalContext.current
    val ink = MaterialTheme.colorScheme.onSurface
    val scroll = rememberScrollState()
    Column(Modifier.bleed(4.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(ink.copy(alpha = 0.05f)).testTag("HermesReplyCode")) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(part.language, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1)
            CopyAction("HermesReplyCodeCopy") { copyTextToClipboard(context, part.language.ifBlank { "code" }, part.code) }
        }
        SelectionContainer {
            Text(
                part.code,
                Modifier.hermesFadingSides(scroll).horizontalScroll(scroll).padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = ink,
                softWrap = false,
            )
        }
    }
}

/** Copies, and says so with a tick for a moment. */
@Composable
internal fun CopyAction(tag: String, onCopy: () -> Unit) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500)
            copied = false
        }
    }
    ReplyAction(if (copied) R.drawable.ic_ui_check else R.drawable.ic_agent_copy, LocalShellStrings.current.copyMessage, tag) {
        onCopy()
        copied = true
    }
}

/** One of the bare icons under a reply. */
@Composable
internal fun ReplyAction(@DrawableRes iconRes: Int, label: String, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier.size(42.dp).testTag(tag)) {
        AnimatedContent(iconRes, transitionSpec = { (fadeIn(tween(140)) + scaleIn(tween(220, easing = HermesEasing), initialScale = 0.6f)) togetherWith fadeOut(tween(90)) }, label = "replyAction") { icon ->
            Icon(painterResource(icon), contentDescription = label, tint = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.size(20.dp))
        }
    }
}
