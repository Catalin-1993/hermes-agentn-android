package com.mobilefork.hermesagent.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.freemodels.FreeModels
import com.mobilefork.hermesagent.freemodels.FreeService
import com.mobilefork.hermesagent.freemodels.FreeServiceState
import com.mobilefork.hermesagent.ui.auth.AuthViewModel
import com.mobilefork.hermesagent.ui.auth.MarketAppIcon
import com.mobilefork.hermesagent.ui.i18n.FreeWords
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

private const val OPENROUTER_PRIVACY = "https://openrouter.ai/settings/privacy"

/**
 * The free services, each with how to connect it. [onFirstConnected] fires when the first one is connected
 * while this is on screen: from then on the agent can answer through them.
 */
@Composable
internal fun FreeServicesSection(model: FreeModelsViewModel, auth: AuthViewModel, words: FreeWords, onFirstConnected: () -> Unit = {}) {
    val glass = LocalHermesGlassTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val free by FreeModels.state.collectAsState()
    val setup by model.state.collectAsState()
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
        had = has
        if (has) open = null
    }
    Column(Modifier.fillMaxWidth().testTag("HermesFreeServices"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(words.intro, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = glass.mutedText)
        ShellGroupCard {
            free.services.forEachIndexed { index, state ->
                if (index > 0) ShellRowDivider(startInset = 72.dp)
                val service = state.service
                val expanded = open == service.id
                ShellListRow(
                    title = service.label,
                    subtitle = statusOf(state, words),
                    modifier = Modifier.testTag("HermesFreeService-${service.id}"),
                    onClick = { open = if (expanded) null else service.id },
                    leading = { MarketAppIcon(service.id, service.label, state.connected, size = 40.dp) },
                    trailing = {
                        Icon(painterResource(R.drawable.ic_ui_chevron_right), null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f), tint = glass.mutedText)
                    },
                )
                AnimatedVisibility(expanded) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val problem = setup.problems[service] ?: state.problem
                        if (problem.isNotBlank()) {
                            Text(
                                words.problem(problem), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (problem == "privacy") DetailButton(words.openPrivacy, true, "HermesFreePrivacy") { model.open(service, OPENROUTER_PRIVACY) }
                        if (state.connected && problem != "key") {
                            if (free.connected.firstOrNull()?.service != service) QuietButton(words.askSooner, "HermesFreeSooner-${service.id}") { model.moveUp(service) }
                            QuietButton(words.disconnect, "HermesFreeDisconnect-${service.id}", danger = true) { model.disconnect(service) }
                        } else {
                            Steps(words.steps(service))
                            if (setup.busy == service) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text(words.checking, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                }
                            } else if (service == FreeService.OpenRouter) {
                                DetailButton(words.connect, setup.busy == null, "HermesFreeConnect-${service.id}") {
                                    scope.launch {
                                        // Signed in before, for the paid models: the same account serves the free ones.
                                        if (problem != "key" && model.hasKey(service)) model.connect(service)
                                        else if (auth.startAuth(service.id)) FreeModels.claimSignIn(context)
                                    }
                                }
                            } else {
                                KeyEntry(service, words, setup.busy == null, onOpen = { model.open(service, service.keyPage) }) { model.connect(service, it) }
                            }
                        }
                    }
                }
            }
        }
        Text(words.privacy, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelMedium, color = glass.mutedText)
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${index + 1}", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
                Text(step, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun KeyEntry(service: FreeService, words: FreeWords, enabled: Boolean, onOpen: () -> Unit, onConnect: (String) -> Unit) {
    var key by remember(service) { mutableStateOf("") }
    QuietButton(words.getKey, "HermesFreeKeyPage-${service.id}", onClick = onOpen)
    OutlinedTextField(
        value = key, onValueChange = { key = it }, singleLine = true,
        label = { Text(words.pasteKey) }, visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().testTag("HermesFreeKey-${service.id}"),
    )
    DetailButton(words.checkKey, enabled && key.isNotBlank(), "HermesFreeConnect-${service.id}") { onConnect(key) }
}

/** The free models in Settings: whether the agent uses them, the services, and what they offer now. */
@Composable
internal fun FreeModelsCard(active: Boolean, languageTag: String, model: FreeModelsViewModel, auth: AuthViewModel, onUse: () -> Unit) {
    val words = remember(languageTag) { FreeWords(languageTag) }
    val glass = LocalHermesGlassTokens.current
    val free by FreeModels.state.collectAsState()
    val setup by model.state.collectAsState()
    var listed by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("HermesFreeModelsCard"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(words.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                if (active) {
                    Text(
                        free.lastAnswer?.let { words.last("${it.model} · ${it.service.label}") } ?: words.inUse,
                        style = MaterialTheme.typography.bodyMedium, color = glass.success,
                    )
                }
            }
        }
        // Someone may already use a paid model: connecting here changes nothing until they say so.
        FreeServicesSection(model, auth, words)
        if (!active && free.connected.isNotEmpty()) DetailButton(words.use, true, "HermesFreeUse", onUse)
        if (setup.models.isNotEmpty()) {
            ShellGroupCard {
                ShellListRow(
                    title = words.now, subtitle = "${setup.models.size}", modifier = Modifier.testTag("HermesFreeModelsNow"), onClick = { listed = !listed },
                    trailing = { Icon(painterResource(R.drawable.ic_ui_chevron_right), null, Modifier.size(20.dp).rotate(if (listed) 90f else 0f), tint = glass.mutedText) },
                )
                if (listed) {
                    setup.models.forEach {
                        ShellRowDivider(startInset = 16.dp)
                        ShellListRow(title = it.name, subtitle = listOfNotNull(it.service.label, words.seesImages.takeIf { _ -> it.images }).joinToString(" · "))
                    }
                }
            }
        }
    }
}
