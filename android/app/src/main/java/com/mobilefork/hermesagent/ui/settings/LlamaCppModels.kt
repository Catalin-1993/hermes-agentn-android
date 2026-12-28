package com.mobilefork.hermesagent.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.data.AppSettings
import com.mobilefork.hermesagent.ui.i18n.HermesStrings
import com.mobilefork.hermesagent.ui.i18n.ModelWords
import com.mobilefork.hermesagent.ui.i18n.llamaCppAdvancedText
import com.mobilefork.hermesagent.ui.shell.ShellConfirm
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellQuietButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField

private val baseLlamaCppCacheTypes = listOf("default", "f32", "f16", "bf16", "q8_0", "q4_0", "q4_1", "iq4_nl", "q5_0", "q5_1")
private val turboQuantCacheTypes = baseLlamaCppCacheTypes + listOf("turbo2", "turbo3", "turbo4")

/** The settings of llama.cpp itself, for a person who knows them. */
@Composable
internal fun LlamaCppSheet(uiState: SettingsUiState, viewModel: SettingsViewModel, words: ModelWords, strings: HermesStrings, onDismiss: () -> Unit) {
    val language = strings.language
    val muted = LocalHermesGlassTokens.current.mutedText
    val lane = AppSettings.normalizeLlamaCppRuntimeLane(uiState.llamaCppRuntimeLane)
    val cacheK = AppSettings.normalizeLlamaCppCacheType(uiState.llamaCppCacheTypeK)
    val cacheV = AppSettings.normalizeLlamaCppCacheType(uiState.llamaCppCacheTypeV)
    val flash = AppSettings.normalizeLlamaCppFlashAttention(uiState.llamaCppFlashAttention)
    val arguments = uiState.llamaCppAdditionalArguments
    val cacheTypes = if (lane == "turboquant") turboQuantCacheTypes else baseLlamaCppCacheTypes
    val problem = llamaCppAdvancedValidationKey(lane = lane, cacheTypeK = cacheK, cacheTypeV = cacheV, flashAttention = flash, additionalArguments = arguments)
    var asking by rememberSaveable { mutableStateOf(false) }

    fun text(key: String) = llamaCppAdvancedText(language, key)

    ShellEntrySheet(words.expert, onDismiss, "LlamaCppAdvancedCard", note = words.expertNote, footer = {
        ShellMainButton(text("apply_restart"), Modifier.testTag("ApplyLlamaCppAdvancedSettingsButton"), enabled = problem == null, onClick = viewModel::applyLlamaCppAdvancedSettings)
    }) {
        SheetSetting(text("lane"), note = text(if (lane == "turboquant") "experimental_description" else "stable_description")) {
            SheetChoices(
                listOf("stable", "turboquant"), lane, { text(if (it == "stable") "stable" else "experimental") }, { "LlamaCppRuntimeLane-$it" },
                description = text("lane"), onSelect = viewModel::updateLlamaCppRuntimeLane,
            )
        }
        SheetSetting(text("cache_k"), description = "${text("cache_k")} $cacheK") {
            SheetChoices(cacheTypes, cacheK, { if (it == "default") text("default") else it }, { "LlamaCppCacheK-$it" }, description = text("cache_k"), onSelect = viewModel::updateLlamaCppCacheTypeK)
        }
        SheetSetting(text("cache_v"), note = text("q5_explanation"), description = "${text("cache_v")} $cacheV") {
            SheetChoices(cacheTypes, cacheV, { if (it == "default") text("default") else it }, { "LlamaCppCacheV-$it" }, description = text("cache_v"), onSelect = viewModel::updateLlamaCppCacheTypeV)
        }
        SheetSetting(text("flash_attention"), note = text("turbo_requirement")) {
            SheetChoices(listOf("default", "auto", "on", "off"), flash, { text(it) }, { "LlamaCppFlashAttention-$it" }, description = text("flash_attention"), onSelect = viewModel::updateLlamaCppFlashAttention)
        }
        OutlinedTextField(
            value = arguments.joinToString("\n"),
            onValueChange = { viewModel.updateLlamaCppAdditionalArguments(llamaCppArgumentLines(it)) },
            modifier = Modifier.fillMaxWidth().testTag("LlamaCppAdditionalArguments").semantics { contentDescription = text("additional_arguments") },
            label = { Text(text("additional_arguments")) },
            placeholder = { Text(text("arguments_placeholder")) },
            supportingText = { Text(text("arguments_description")) },
            minLines = 2,
            maxLines = 8,
        )
        problem?.let { key ->
            Text(
                text(key), Modifier.padding(horizontal = 4.dp).testTag("LlamaCppAdvancedValidationError").semantics { contentDescription = text(key) },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
            )
        }
        Text(
            "${text("effective")}: $lane · K=$cacheK · V=$cacheV · ${text("flash_attention")} $flash · ${text("additional_arguments")}: ${arguments.size}",
            Modifier.padding(horizontal = 4.dp).testTag("LlamaCppEffectiveArgumentsSummary"), style = MaterialTheme.typography.bodySmall, color = muted,
        )
        ShellQuietButton(
            text("danger_button"), Modifier.testTag("TryLlamaCppDespiteRamWarningButton").semantics { contentDescription = text("danger_button") },
            enabled = problem == null, destructive = true,
        ) { asking = true }
    }
    if (asking) {
        ShellConfirm(
            title = text("danger_dialog_title"), text = text("danger_dialog_body"), confirm = text("confirm"), dismiss = text("cancel"), destructive = true,
            modifier = Modifier.testTag("LlamaCppDangerousRamDialog"), confirmTag = "LlamaCppDangerousRamConfirm", dismissTag = "LlamaCppDangerousRamCancel",
            onConfirm = {
                asking = false
                viewModel.tryLlamaCppDespiteRamWarning()
            },
            onDismiss = { asking = false },
        )
    }
}

internal fun llamaCppArgumentLines(value: String): List<String> {
    if (value.isEmpty()) return emptyList()
    return value.replace("\r\n", "\n").replace('\r', '\n').split('\n')
}
