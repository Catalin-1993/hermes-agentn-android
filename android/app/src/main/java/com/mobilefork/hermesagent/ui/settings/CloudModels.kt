package com.mobilefork.hermesagent.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.api.HermesEndpointUrl
import com.mobilefork.hermesagent.data.AppSettings
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.data.ProviderPreset
import com.mobilefork.hermesagent.data.ProviderPresets
import com.mobilefork.hermesagent.freemodels.FreeModels
import com.mobilefork.hermesagent.play.PlayNetworkPolicy
import com.mobilefork.hermesagent.ui.auth.connectorLogoFor
import com.mobilefork.hermesagent.ui.i18n.HermesStrings
import com.mobilefork.hermesagent.ui.i18n.ModelWords
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellSheetPages
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.chosenInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val popularProviderIds = listOf("openrouter", "anthropic", "openai", "deepseek", "moonshot", "alibaba")

/** What a provider's page does with what was filled in. Nothing about the model in use changes before [use]. */
internal class ProviderActions(
    val use: (provider: String, baseUrl: String, model: String, key: String) -> Unit,
    val openKeyPage: (provider: String, url: String) -> Unit,
    val copyKeyPage: (provider: String, url: String) -> Unit,
    val checkKeyPage: (provider: String, url: String) -> Unit,
    val importCredential: (provider: String) -> Unit,
)

/** The providers that answer with the person's own key. Each opens a small page: the key, the model, and one button. */
@Composable
internal fun OwnKeyModels(status: String, words: ModelWords, strings: HermesStrings, actions: ProviderActions) {
    val context = LocalContext.current
    val play = BuildConfig.HERMES_PLAY_EDITION
    // What the app answers with now, read again whenever something was saved.
    val saved = remember(status) { AppSettingsStore(context).load() }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val allowed = remember(play) {
        ProviderPresets.androidSettingsDefaults.filter { !play || PlayNetworkPolicy.supportsProvider(it.id) }
    }
    val popular = remember(allowed) { popularProviderIds.mapNotNull { id -> allowed.firstOrNull { it.id == id } } }
    val others = remember(allowed) { allowed.filter { it.id !in popularProviderIds }.sortedBy { it.id == "custom" } }
    // One from the longer list that is in use stands with the others in sight.
    val shown = popular + others.filter { it.id == saved.provider }

    Column(Modifier.fillMaxWidth().testTag("HermesRemoteProviderCard"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ShellSectionLabel(words.ownKey)
        ShellGroupCard {
            shown.forEach { preset ->
                ProviderRow(preset, saved, words, strings) { open = preset.id }
                ShellRowDivider(startInset = 70.dp)
            }
            ShellListRow(
                title = words.more,
                modifier = Modifier.testTag("HermesProviderOthersToggle"),
                onClick = { open = OTHERS },
                leading = { Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { ShellRowIcon(R.drawable.ic_ui_more_horiz) } },
                trailing = { ShellChevron() },
            )
        }
    }
    open?.let { first ->
        ShellSheet({ open = null }, "HermesProviderSheet", Modifier.animateContentSize()) {
            var page by rememberSaveable { mutableStateOf(first) }
            ShellSheetPages(page, depth = { if (it == OTHERS) 0 else 1 }) { shownPage ->
                val preset = allowed.firstOrNull { it.id == shownPage }
                if (preset == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ShellSheetHeader(words.more)
                        ShellGroup {
                            others.forEach { other -> ProviderRow(other, saved, words, strings) { page = other.id } }
                        }
                    }
                } else {
                    ProviderPage(preset, saved, status, words, strings, actions, onBack = if (first == OTHERS) ({ page = OTHERS }) else null, onDone = { open = null })
                }
            }
        }
    }
}

private const val OTHERS = "others"

@Composable
private fun ProviderRow(preset: ProviderPreset, saved: AppSettings, words: ModelWords, strings: HermesStrings, onClick: () -> Unit) {
    val inUse = preset.id == saved.provider && saved.onDeviceBackend.let { it.isBlank() || it == "none" }
    val name = if (preset.id == "custom") words.ownServer else strings.providerDisplayLabel(preset.id, preset.label)
    ShellListRow(
        title = name,
        subtitle = when {
            preset.id == saved.provider -> saved.model.ifBlank { preset.modelHint }.substringAfterLast('/')
            preset.id == "custom" -> words.ownServerNote
            else -> ""
        },
        titleLines = 1,
        subtitleLines = 1,
        modifier = Modifier.testTag("HermesProviderRow-${preset.id}"),
        onClick = onClick,
        leading = { ProviderMark(preset.id, name, 38.dp) },
        trailing = { if (inUse) InUseTick(words.inUse) else ShellChevron() },
    )
}

/** The tick of what the agent answers with now. */
@Composable
internal fun InUseTick(label: String) = Icon(
    painterResource(R.drawable.ic_ui_check), contentDescription = null, tint = chosenInk(),
    modifier = Modifier.size(22.dp).semantics { contentDescription = label },
)

/** A provider's own mark, or its first letter on a quiet ground: no colours of ours. */
@Composable
internal fun ProviderMark(id: String, name: String, size: Dp) {
    val ink = MaterialTheme.colorScheme.onSurface
    val logo = connectorLogoFor(markOf(id))
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(ink.copy(alpha = 0.06f)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            id == "custom" -> Icon(painterResource(R.drawable.ic_page_link), null, Modifier.size(size * 0.5f), tint = ink)
            logo == null -> Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = ink)
            else -> Icon(painterResource(logo.first), null, Modifier.size(size * 0.58f), tint = if (logo.second) ink else Color.Unspecified)
        }
    }
}

/** Several entries of the list are one company: they carry its mark. */
private fun markOf(id: String): String = when {
    id == "anthropic" -> "claude"
    id.startsWith("alibaba") -> "qwen"
    id.startsWith("openai") || id.startsWith("chatgpt") -> "openai"
    else -> id
}

@Composable
private fun ProviderPage(
    preset: ProviderPreset,
    saved: AppSettings,
    status: String,
    words: ModelWords,
    strings: HermesStrings,
    actions: ProviderActions,
    onBack: (() -> Unit)?,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val play = BuildConfig.HERMES_PLAY_EDITION
    val muted = LocalHermesGlassTokens.current.mutedText
    val isCustom = preset.id == "custom"
    val mine = preset.id == saved.provider
    val name = if (isCustom) words.ownServer else strings.providerDisplayLabel(preset.id, preset.label)
    var baseUrl by rememberSaveable(preset.id) { mutableStateOf(if (mine) saved.baseUrl else if (isCustom) "" else preset.baseUrl) }
    var model by rememberSaveable(preset.id) { mutableStateOf(if (mine) saved.model else preset.modelHint) }
    var key by rememberSaveable(preset.id) { mutableStateOf("") }
    // The key store is slow and can fail, so it is asked away from the page.
    val hasKey by produceState(false, preset.id, status) {
        value = withContext(Dispatchers.IO) { runCatching { FreeModels.ready(context, preset.id) }.getOrDefault(false) }
    }
    val keyUrl = preset.apiKeyUrl.takeIf { it.isNotBlank() && !play }
    // The words of a save that was asked for on this page, from its start to how it ended.
    val before = rememberSaveable(preset.id) { status }
    var asked by rememberSaveable(preset.id) { mutableIntStateOf(0) }
    val busy = asked > 0 && status == strings.settingsSaveStarted()
    val done = asked > 0 && !busy && status != before && mine && saved.model == model.trim() && status in finished(strings, preset.id, key)
    LaunchedEffect(done) {
        if (done) {
            delay(900)
            onDone()
        }
    }

    Column(Modifier.fillMaxWidth().testTag("HermesProviderEditor-${preset.id}"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ShellSheetHeader(name, onBack = onBack, leading = if (onBack == null) ({ ProviderMark(preset.id, name, 44.dp) }) else null)
        if (isCustom) {
            val customEndpointPreview = remember(baseUrl) { if (baseUrl.isBlank()) null else runCatching { HermesEndpointUrl.chatCompletionsUrl(baseUrl) }.getOrNull() }
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text(words.address) },
                placeholder = { Text("https://example.com/v1") },
                modifier = Modifier.fillMaxWidth().testTag("HermesBaseUrlField"),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                supportingText = customEndpointPreview?.let { preview -> { Text(words.goesTo(preview), Modifier.testTag("HermesEndpointDebugPreview")) } },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text(words.key) },
                modifier = Modifier.fillMaxWidth().testTag("HermesApiKeyField"),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                supportingText = if (hasKey && key.isBlank()) ({ Text(words.keySaved, Modifier.testTag("HermesRemoteKeyState")) }) else null,
            )
            if (keyUrl != null && !hasKey) {
                TextButton(onClick = { actions.openKeyPage(preset.id, keyUrl) }, modifier = Modifier.testTag("HermesProviderGetKey")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(words.getKey, fontWeight = FontWeight.SemiBold)
                        Icon(painterResource(R.drawable.ic_action_external), null, Modifier.size(16.dp))
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text(words.model) },
                modifier = Modifier.fillMaxWidth().testTag("HermesModelField"),
                singleLine = true,
            )
            preset.modelHint.takeIf { it.isNotBlank() && it != model.trim() }?.let { hint ->
                TextButton(onClick = { model = hint }) { Text(words.suggested(hint), maxLines = 1) }
            }
        }
        ShellMainButton(
            words.use, Modifier.testTag("HermesRemoteSave"), busy = busy, done = done,
            enabled = model.isNotBlank() && (!isCustom || baseUrl.isNotBlank()),
        ) {
            asked++
            actions.use(preset.id, baseUrl, model.trim(), key.trim())
        }
        if (status.isNotBlank() && status != before && !busy && !done) {
            Text(status, Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = muted)
        }
        if (!play) {
            SheetDisclosure("HermesProviderMore", words.moreOptions) {
                if (keyUrl != null) {
                    if (hasKey) SheetAction(strings.openProviderKeyPage(name), R.drawable.ic_action_external) { actions.openKeyPage(preset.id, keyUrl) }
                    SheetAction(strings.copyProviderSetupUrl(), R.drawable.ic_agent_copy) { actions.copyKeyPage(preset.id, keyUrl) }
                    SheetAction(strings.checkProviderSetupUrl(), R.drawable.ic_set_globe) { actions.checkKeyPage(preset.id, keyUrl) }
                }
                if (!isCustom) SheetAction(strings.importSavedProviderCredential(), R.drawable.ic_page_key) { actions.importCredential(preset.id) }
                ProviderPresets.apiKeyEnvVars(preset.id).takeIf { it.isNotEmpty() }?.let {
                    Text(
                        strings.providerCredentialInputHelp(it), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = muted,
                    )
                }
            }
        }
    }
}

/** How a save says that all went well. */
private fun finished(strings: HermesStrings, provider: String, key: String): Set<String> = setOf(
    strings.settingsSavedImportedCredential(ProviderPresets.parseCredentialInput(provider, key).sourceLabel),
    strings.settingsSavedBackendRestarted(), strings.settingsSavedPreservedCredential(), strings.settingsSavedDataSaver(),
    com.mobilefork.hermesagent.ui.i18n.PlaySettingsText.saved(strings.language),
)
