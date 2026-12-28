package com.mobilefork.hermesagent.ui.brain

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.chat.ChatComposer
import com.mobilefork.hermesagent.ui.chat.ChatLiveRequest
import com.mobilefork.hermesagent.ui.shell.ShellActionRow
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import com.mobilefork.hermesagent.ui.theme.hermesPressScale
import com.mobilefork.hermesagent.ui.theme.sheetCanvas

/**
 * The ways from a page of the app to the agent: a request it starts on at once, or words left in the chat's box.
 * Either may take an item of the library along, by its id.
 */
internal class AgentDoor(private val onAsk: (String, String?) -> Unit, private val onWrite: (String, String?) -> Unit) {
    fun ask(prompt: String, libraryItem: String? = null) = onAsk(prompt, libraryItem)

    fun write(words: String, libraryItem: String? = null) = onWrite(words, libraryItem)
}

/** What the agent can do with what is on the page, in one tap. */
internal data class AgentSuggestion(val label: String, @DrawableRes val icon: Int, val prompt: String)

/** The button that opens [AskAgentSheet], small and out of the way in the page's lower corner. */
@Composable
internal fun AskAgentButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .hermesPressScale(touch, pressedScale = 0.95f)
            .hermesGlassSurface(shape, shadowRadius = 14.dp)
            .clip(shape)
            // What scrolls under it does not shine through its word.
            .background(sheetCanvas())
            .clickable(interactionSource = touch, indication = null, role = Role.Button, onClick = onClick)
            .height(46.dp)
            .padding(start = 16.dp, end = 18.dp)
            .testTag("HermesAskAgent"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_menu_sparkle), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Asks the agent about what is on the page: ready requests, and the chat's own box for anything else.
 * [context] goes in front of what is typed, so the agent knows what is meant by "this".
 */
@Composable
internal fun AskAgentSheet(title: String, note: String, context: String, hint: String, suggestions: List<AgentSuggestion>, door: AgentDoor, onDismiss: () -> Unit, /** An item of the library that goes along. */ attach: String? = null) {
    var words by rememberSaveable { mutableStateOf("") }
    fun full(text: String) = listOf(context, text.trim()).filter { it.isNotBlank() }.joinToString("\n\n")
    val goOn = {
        onDismiss()
        door.write(full(words), attach)
    }
    ShellSheet(onDismiss, "HermesAskAgentSheet") {
        ShellSheetHeader(title, note = note)
        ShellGroup {
            suggestions.forEachIndexed { index, it ->
                ShellActionRow(it.label, it.icon, Modifier.testTag("HermesAskAgent$index")) {
                    onDismiss()
                    door.ask(it.prompt, attach)
                }
            }
        }
        ChatComposer(
            modifier = Modifier.fillMaxWidth(),
            input = words,
            onInputChange = { words = it },
            hint = hint,
            // Files, dictation and the live conversation belong to the chat; what was typed goes along.
            onOpenContext = goOn,
            onMic = goOn,
            onLive = {
                ChatLiveRequest.pending.value = true
                goOn()
            },
            onSend = {
                onDismiss()
                door.ask(full(words), attach)
            },
        )
    }
}
