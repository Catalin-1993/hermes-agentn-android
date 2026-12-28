package com.mobilefork.hermesagent.ui.privacy

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.mobilefork.hermesagent.ui.i18n.*
import com.mobilefork.hermesagent.ui.shell.ShellConfirm

@Composable
fun VoiceInputDisclosureDialog(onAccept: () -> Unit, onDecline: () -> Unit) {
    val strings = LocalHermesStrings.current
    ShellConfirm(
        VoicePrivacyText.title(strings.language), VoicePrivacyText.accept(strings.language), onAccept, onDecline, Modifier.testTag("VoiceInputDisclosure"),
        text = VoicePrivacyText.body(strings.language), dismiss = strings.privacyText(PrivacyText.CANCEL),
        confirmTag = "VoiceInputConsentAccept", dismissTag = "VoiceInputConsentDecline",
    )
}
