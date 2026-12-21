package com.mobilefork.hermesagent.ui.automations

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.Error
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Webhook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mobilefork.hermesagent.automations.FlowNode
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.shell.ShellChoiceChip
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

/** Each kind's colour, the same family Brain gives it on the Mac. */
@Composable
internal fun kindTone(kind: NodeKind): Color = when (kind) {
    NodeKind.Trigger, NodeKind.Note -> Color(0xFFE0A526)
    NodeKind.Agent -> Color(0xFF3F84F0)
    NodeKind.Llm -> MaterialTheme.colorScheme.primary
    NodeKind.Image -> Color(0xFFC0508F)
    NodeKind.Video -> Color(0xFFE0603A)
    NodeKind.Condition -> Color(0xFF9466EE)
    NodeKind.Approval -> Color(0xFFEE8A2E)
    NodeKind.Answer -> Color(0xFF1FA9BF)
    NodeKind.Output -> Color(0xFF2E9E62)
    NodeKind.Text, NodeKind.Shape -> LocalHermesGlassTokens.current.mutedText
}

internal val RoutineTone = Color(0xFFE0A526)
internal val WorkflowTone = Color(0xFF9466EE)

internal fun kindIcon(kind: NodeKind, trigger: String = ""): ImageVector = when (kind) {
    NodeKind.Trigger -> when (trigger) {
        "schedule" -> Icons.Outlined.Schedule
        "manual" -> Icons.Outlined.PlayArrow
        "workflow" -> Icons.Outlined.AccountTree
        "webhook", "github" -> Icons.Outlined.Webhook
        "telegram", "discord", "slack" -> Icons.Outlined.Send
        else -> Icons.Outlined.Bolt
    }
    NodeKind.Agent -> Icons.Outlined.SmartToy
    NodeKind.Llm -> Icons.Outlined.AutoAwesome
    NodeKind.Image -> Icons.Outlined.Image
    NodeKind.Video -> Icons.Outlined.Videocam
    NodeKind.Condition -> Icons.Outlined.CallSplit
    NodeKind.Approval -> Icons.Outlined.Verified
    NodeKind.Answer -> Icons.Outlined.Checklist
    NodeKind.Output -> Icons.Outlined.Send
    NodeKind.Text -> Icons.Outlined.TextFields
    NodeKind.Note -> Icons.Outlined.StickyNote2
    NodeKind.Shape -> Icons.Outlined.CropSquare
}

internal fun FlowNode.icon() = kindIcon(kind, text("type"))

/** A kind's icon on a tile washed in its colour. */
@Composable
internal fun KindTile(icon: ImageVector, tone: Color, size: Dp = 34.dp) {
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(tone.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tone, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
internal fun statusTone(status: String): Color = when (status) {
    "succeeded" -> Color(0xFF2E9E62)
    "failed", "rejected" -> MaterialTheme.colorScheme.error
    "running", "queued" -> MaterialTheme.colorScheme.primary
    "waiting" -> Color(0xFFEE8A2E)
    else -> LocalHermesGlassTokens.current.mutedText
}

private fun statusIcon(status: String): ImageVector = when (status) {
    "succeeded" -> Icons.Outlined.CheckCircle
    "failed" -> Icons.Outlined.Error
    "rejected", "cancelled" -> Icons.Outlined.Cancel
    "waiting" -> Icons.Outlined.PauseCircle
    "running", "queued" -> Icons.Outlined.HourglassTop
    "skipped" -> Icons.Outlined.RemoveCircleOutline
    else -> Icons.Outlined.RemoveCircleOutline
}

@Composable
internal fun StatusMark(status: String, size: Dp = 18.dp) {
    Icon(statusIcon(status), contentDescription = null, tint = statusTone(status), modifier = Modifier.size(size))
}

@Composable
internal fun StatusPill(text: String, status: String, modifier: Modifier = Modifier) {
    val tone = statusTone(status)
    Row(
        modifier = modifier.clip(RoundedCornerShape(50)).background(tone.copy(alpha = 0.13f)).padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        StatusMark(status, 13.dp)
        Text(text, style = MaterialTheme.typography.labelMedium, color = tone, maxLines = 1)
    }
}

/** One labelled block of a form. */
@Composable
internal fun FormField(label: String, hint: String = "", content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        content()
        if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
    }
}

/**
 * A field on a quiet well, for the forms of a step and of a routine. While it has the focus it shows exactly
 * what is typed, since what is stored may be tidied up at once (a trimmed cron line, a number kept in range).
 */
@Composable
internal fun FormInput(
    value: String,
    onValueChange: (String) -> Unit,
    testTag: String,
    placeholder: String = "",
    lines: Int = 1,
    mono: Boolean = false,
    number: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val glass = LocalHermesGlassTokens.current
    val style = (if (mono) MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge)
        .copy(color = MaterialTheme.colorScheme.onSurface)
    var typed by remember { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = if (focused) typed else value,
        onValueChange = {
            typed = it
            onValueChange(it)
        },
        textStyle = style,
        singleLine = lines == 1,
        minLines = lines,
        maxLines = if (lines == 1) 1 else lines + 6,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .onFocusChanged {
                if (it.isFocused && !focused) typed = value
                focused = it.isFocused
            }
            .testTag(testTag),
        decorationBox = { inner ->
            Box(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                if ((if (focused) typed else value).isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = style.copy(color = glass.mutedText))
                inner()
            }
        },
    )
}

/** A few short options as chips; the chosen one is outlined. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChoiceRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, testTag: String) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { index, option ->
            ShellChoiceChip(label = label(option), selected = option == selected, onClick = { onSelect(option) }, testTag = "${testTag}_$index")
        }
    }
}

@Composable
internal fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit, testTag: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
        }
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(testTag))
    }
}

/** A titled part of a sheet's form. */
@Composable
internal fun FormSection(title: String = "", content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = LocalHermesGlassTokens.current.mutedText)
        content()
    }
}

/** A small text button on a quiet pill. */
@Composable
internal fun PillButton(text: String, onClick: () -> Unit, testTag: String, icon: ImageVector? = null, tone: Color = MaterialTheme.colorScheme.onSurface, filled: Boolean = false, enabled: Boolean = true) {
    val fill = if (filled) tone else tone.copy(alpha = 0.08f)
    val content = if (filled) MaterialTheme.colorScheme.surface else tone
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) fill else fill.copy(alpha = fill.alpha * 0.4f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = content, modifier = Modifier.size(17.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

/** "3 min ago", "12:40", "Jan 3": when something happened, said briefly. */
internal fun ago(at: Long, words: AutomationWords, now: Long = System.currentTimeMillis()): String {
    if (at <= 0) return words.never
    val minutes = (now - at) / 60_000
    val local = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())
    val today = java.time.LocalDate.now()
    return when {
        minutes < 1 -> words.locale.let { if (it.language == "ro") "acum" else if (it.language == "de") "jetzt" else "now" }
        minutes < 60 -> when (words.locale.language) { "ro" -> "acum $minutes min"; "de" -> "vor $minutes Min."; else -> "$minutes min ago" }
        local.toLocalDate() == today -> local.toLocalTime().withNano(0).withSecond(0).toString()
        else -> java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm", words.locale).format(local)
    }
}

internal fun whenText(at: Long, words: AutomationWords): String =
    java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", words.locale).format(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()))

/** Asks Android to let the app notify, the first time something is made that will have news to tell. */
@Composable
internal fun rememberNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            question.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
