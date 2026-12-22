package com.mobilefork.hermesagent.ui.chat

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.theme.AlertDialog
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface

/**
 * The microphone permission, with one way to ask for it: Android's own question straight away. Once the
 * person has refused for good Android stays silent, so then a dialog leads to the app's permissions, and
 * what they wanted to do starts as soon as they come back with the microphone allowed.
 */
@Composable
internal fun rememberMicAccess(onAllowed: () -> Unit, onRefused: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val allowed by rememberUpdatedState(onAllowed)
    val refused by rememberUpdatedState(onRefused)
    var blocked by remember { mutableStateOf(false) }
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        when {
            yes -> allowed()
            context.activity()?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO) } == false -> blocked = true
            else -> refused()
        }
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (granted()) allowed() else refused()
    }
    if (blocked) {
        val words = LocalChatStrings.current
        AlertDialog(
            onDismissRequest = { blocked = false },
            modifier = Modifier.testTag("HermesMicBlocked"),
            title = { Text(words.micBlockedTitle) },
            text = { Text(words.micBlockedBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        blocked = false
                        val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        runCatching { settings.launch(page) }.onFailure { refused() }
                    },
                    modifier = Modifier.testTag("HermesMicOpenSettings"),
                ) { Text(words.micBlockedOpen) }
            },
            dismissButton = { TextButton(onClick = { blocked = false }) { Text(LocalShellStrings.current.cancel) } },
        )
    }
    return { if (granted()) allowed() else question.launch(Manifest.permission.RECORD_AUDIO) }
}

internal tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Something the microphone has to say, for a few seconds above the message box. */
internal class VoiceNotice(val text: String, val actionLabel: String = "", val onAction: () -> Unit = {})

@Composable
internal fun VoiceNoticeCard(notice: VoiceNotice, onDone: () -> Unit) {
    Row(
        modifier = Modifier
            .hermesGlassSurface(RoundedCornerShape(18.dp), shadowRadius = 8.dp)
            .padding(start = 14.dp, end = if (notice.actionLabel.isBlank()) 14.dp else 4.dp, top = 4.dp, bottom = 4.dp)
            .testTag("HermesVoiceNotice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            notice.text,
            modifier = Modifier.weight(1f, fill = false).padding(vertical = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (notice.actionLabel.isNotBlank()) {
            TextButton(onClick = { onDone(); notice.onAction() }, modifier = Modifier.testTag("HermesVoiceNoticeAction")) { Text(notice.actionLabel) }
        }
    }
}
