package com.mobilefork.hermesagent.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.freemodels.FreeModels
import com.mobilefork.hermesagent.freemodels.FreeService
import com.mobilefork.hermesagent.freemodels.FreeServiceState
import com.mobilefork.hermesagent.ui.auth.AuthViewModel
import com.mobilefork.hermesagent.ui.i18n.FreeWords
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellQuietButton
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowValue
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

private const val OPENROUTER_PRIVACY = "https://openrouter.ai/settings/privacy"

/**
 * The free services: how each one is doing, and behind a tap the page that connects it. [onFirstConnected] runs
 * when the first one connects while this is on screen: from then on the agent can answer through them.
 */
@Composable
internal fun FreeServicesSection(model: FreeModelsViewModel, auth: AuthViewModel, words: FreeWords, onFirstConnected: () -> Unit = {}) {
    val glass = LocalHermesGlassTokens.current
    val free by FreeModels.state.collectAsState()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var had by rememberSaveable { mutableStateOf<Boolean?>(null) }
    // Coming back from a service's page, what it left is read again.
    LifecycleResumeEffect(model) {
        model.refresh()
        onPauseOrDispose {}
    }
    LaunchedEffect(free.connected.size, free.loaded) {
        if (!free.loaded) return@LaunchedEffect
        val has = free.connected.isNotEmpty()
        if (had == false && has) onFirstConnected()
        // What was being set up is connected now: its page has done its work.
        if (had != null && free.connected.any { it.service.id == open }) open = null
        had = has
    }
    Column(Modifier.fillMaxWidth().testTag("HermesFreeServices"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ShellGroupCard {
            free.services.forEachIndexed { index, state ->
                if (index > 0) ShellRowDivider(startInset = 70.dp)
                ShellListRow(
                    title = state.service.label,
                    subtitle = statusOf(state, words),
                    modifier = Modifier.testTag("HermesFreeService-${state.service.id}"),
                    onClick = { open = state.service.id },
                    leading = { ProviderMark(state.service.id, state.service.label, 38.dp) },
                    trailing = { ShellChevron() },
                )
            }
        }
        Text(words.privacy, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = glass.mutedText)
    }
    free.services.firstOrNull { it.service.id == open }?.let { FreeServiceSheet(it, model, auth, words) { open = null } }
}

/** One free service: how to connect it in a few steps and one button, or what it has left today. */
@Composable
private fun FreeServiceSheet(state: FreeServiceState, model: FreeModelsViewModel, auth: AuthViewModel, words: FreeWords, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val free by FreeModels.state.collectAsState()
    val setup by model.state.collectAsState()
    val service = state.service
    val problem = setup.problems[service] ?: state.problem
    val connected = state.connected && problem != "key"
    val busy = setup.busy == service
    var key by remember(service) { mutableStateOf("") }
    ShellSheet(onDismiss, "HermesFreeSheet-${service.id}", Modifier.animateContentSize(), footer = {
        when {
            problem == "privacy" -> ShellMainButton(words.openPrivacy, Modifier.testTag("HermesFreePrivacy")) { model.open(service, OPENROUTER_PRIVACY) }
            connected && free.connected.firstOrNull()?.service != service ->
                ShellMainButton(words.askSooner, Modifier.testTag("HermesFreeSooner-${service.id}")) { model.moveUp(service) }
        }
        if (connected) {
            ShellQuietButton(words.disconnect, Modifier.testTag("HermesFreeDisconnect-${service.id}"), destructive = true) {
                model.disconnect(service)
                onDismiss()
            }
        } else if (service == FreeService.OpenRouter) {
            ShellMainButton(words.connect, Modifier.testTag("HermesFreeConnect-${service.id}"), enabled = setup.busy == null || busy, busy = busy) {
                scope.launch {
                    // Signed in before, for the paid models: the same account serves the free ones.
                    if (problem != "key" && model.hasKey(service)) model.connect(service)
                    else if (auth.startAuth(service.id)) FreeModels.claimSignIn(context)
                }
            }
        } else {
            ShellMainButton(words.checkKey, Modifier.testTag("HermesFreeConnect-${service.id}"), enabled = busy || setup.busy == null && key.isNotBlank(), busy = busy) { model.connect(service, key) }
        }
    }) {
        ShellSheetHeader(
            service.label, note = if (state.connected) statusOf(state.copy(problem = ""), words) else words.about(service),
            leading = { ProviderMark(service.id, service.label, 44.dp) },
        )
        if (problem.isNotBlank()) {
            Text(
                words.problem(problem), Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
            )
        }
        if (!connected) {
            Steps(words.steps(service))
            if (service != FreeService.OpenRouter) {
                ShellGroup { SheetAction(words.getKey, R.drawable.ic_action_external, "HermesFreeKeyPage-${service.id}") { model.open(service, service.keyPage) } }
                OutlinedTextField(
                    value = key, onValueChange = { key = it }, singleLine = true,
                    label = { Text(words.pasteKey) }, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("HermesFreeKey-${service.id}"),
                )
            }
        }
    }
}

private fun statusOf(state: FreeServiceState, words: FreeWords): String = when {
    !state.connected -> words.about(state.service)
    state.problem.isNotBlank() -> words.problem(state.problem)
    state.restingUntil > System.currentTimeMillis() -> words.resting(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(state.restingUntil)))
    else -> words.used(state.usedToday, state.dailyLimit)
}

@Composable
private fun Steps(steps: List<String>) {
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        steps.forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${index + 1}", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = LocalHermesGlassTokens.current.mutedText)
                Text(step, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** The free models in Settings: the services, whether the agent uses them, and what they offer now. */
@Composable
internal fun FreeModelsCard(active: Boolean, languageTag: String, model: FreeModelsViewModel, auth: AuthViewModel, onUse: () -> Unit) {
    val words = remember(languageTag) { FreeWords(languageTag) }
    val free by FreeModels.state.collectAsState()
    val setup by model.state.collectAsState()
    var listed by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("HermesFreeModelsCard"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ShellSectionLabel(words.free)
        FreeServicesSection(model, auth, words)
        // Someone may already use a paid model: connecting here changes nothing until they say so.
        if (!active && free.connected.isNotEmpty()) ShellMainButton(words.use, Modifier.padding(top = 6.dp).testTag("HermesFreeUse"), onClick = onUse)
        if (active || setup.models.isNotEmpty()) {
            ShellGroupCard(Modifier.padding(top = 6.dp)) {
                if (active) {
                    ShellListRow(
                        title = words.inUse,
                        subtitle = free.lastAnswer?.let { "${it.model} · ${it.service.label}" } ?: words.automatic(null),
                        trailing = { InUseTick(words.inUse) },
                    )
                }
                if (active && setup.models.isNotEmpty()) ShellRowDivider(startInset = 16.dp)
                if (setup.models.isNotEmpty()) {
                    ShellListRow(title = words.now, modifier = Modifier.testTag("HermesFreeModelsNow"), onClick = { listed = true }, trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShellRowValue("${setup.models.size}")
                            ShellChevron()
                        }
                    })
                }
            }
        }
    }
    if (listed) {
        ShellSheet({ listed = false }, "HermesFreeModelsSheet") {
            ShellSheetHeader(words.now)
            ShellGroup {
                setup.models.forEach { ShellListRow(title = it.name, subtitle = listOfNotNull(it.service.label, words.seesImages.takeIf { _ -> it.images }).joinToString(" · ")) }
            }
        }
    }
}
