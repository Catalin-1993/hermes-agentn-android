package com.mobilefork.hermesagent.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.backend.BackendKind
import com.mobilefork.hermesagent.data.AppSettings
import com.mobilefork.hermesagent.desktop.DesktopLinkSheet
import com.mobilefork.hermesagent.ui.diagnostics.DiagnosticsExportSheet
import com.mobilefork.hermesagent.ui.i18n.AppLanguage
import com.mobilefork.hermesagent.ui.i18n.HermesStrings
import com.mobilefork.hermesagent.ui.i18n.ModelWords
import com.mobilefork.hermesagent.ui.i18n.PlaySettingsText
import com.mobilefork.hermesagent.ui.i18n.settingsGenerationText
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellChipRow
import com.mobilefork.hermesagent.ui.shell.ShellChoiceRow
import com.mobilefork.hermesagent.ui.shell.ShellEntryArea
import com.mobilefork.hermesagent.ui.shell.ShellEntryField
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSwitchRow
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.Slider
import com.mobilefork.hermesagent.ui.theme.TextButton
import java.util.Locale

private enum class AdvancedPage { Answers, Engine, Expert, Computer, Share, Report }

/** What most people never need, in a short list: each row says what it is for and opens a small page of its own. */
@Composable
internal fun AdvancedModels(uiState: SettingsUiState, viewModel: SettingsViewModel, words: ModelWords, strings: HermesStrings) {
    var open by rememberSaveable { mutableStateOf<AdvancedPage?>(null) }
    val play = BuildConfig.HERMES_PLAY_EDITION

    @Composable
    fun Entry(title: String, note: String, icon: Int, tag: String, page: AdvancedPage) = ShellListRow(
        title = title,
        subtitle = note,
        modifier = Modifier.testTag(tag),
        onClick = { open = page },
        leading = { ShellRowIcon(icon) },
        trailing = { ShellChevron() },
    )

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ShellSectionLabel(words.answers)
        ShellGroupCard { Entry(words.answerStyle, words.answerStyleNote, R.drawable.ic_set_sliders, "ModelSettings-generation", AdvancedPage.Answers) }
        ShellSectionLabel(words.engine)
        ShellGroupCard {
            Entry(words.speedEngine, words.speedEngineNote, R.drawable.ic_form_chip, "ModelSettings-runtime", AdvancedPage.Engine)
            ShellRowDivider(startInset = 54.dp)
            Entry(words.expert, words.expertNote, R.drawable.ic_action_cog, "ModelSettings-advanced", AdvancedPage.Expert)
        }
        ShellSectionLabel(words.connections)
        ShellGroupCard {
            Entry(words.computer, words.computerNote, R.drawable.ic_page_link, "ModelSettings-computer", AdvancedPage.Computer)
            if (!play) {
                ShellRowDivider(startInset = 54.dp)
                Entry(words.share, words.shareNote, R.drawable.ic_set_plug, "ModelSettings-sharing", AdvancedPage.Share)
            }
        }
        ShellSectionLabel(words.help)
        ShellGroupCard { Entry(words.report, words.reportNote, R.drawable.ic_action_file, "ModelSettings-report", AdvancedPage.Report) }
    }

    val close = { open = null }
    when (open) {
        AdvancedPage.Answers -> AnswersSheet(uiState, viewModel, words, strings, close)
        AdvancedPage.Engine -> EngineSheet(uiState, viewModel, words, strings, close)
        AdvancedPage.Expert -> LlamaCppSheet(uiState, viewModel, words, strings, close)
        AdvancedPage.Computer -> DesktopLinkSheet(close)
        AdvancedPage.Share -> AgentEndpointSheet(uiState, words, strings, { viewModel.refreshAgentEndpoint(forceStart = true) }, close)
        AdvancedPage.Report -> DiagnosticsExportSheet(close)
        null -> Unit
    }
}

/** A setting on a sheet that is more than a row: its name, what it is now, and what sets it under them. */
@Composable
internal fun SheetSetting(title: String, value: String = "", note: String = "", description: String = "$title $value", content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().semantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(horizontal = 4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                if (value.isNotBlank()) Text(value, style = MaterialTheme.typography.bodyLarge, color = LocalHermesGlassTokens.current.mutedText)
            }
            if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText)
        }
        content()
    }
}

/** A few values to pick one of, in a line of chips. */
@Composable
internal fun <V> SheetChoices(values: List<V>, selected: V, label: (V) -> String, tag: (V) -> String, description: String = "", onSelect: (V) -> Unit) = ShellChipRow {
    values.forEach { value ->
        SettingsChoiceChip(
            label = label(value), selected = value == selected, onClick = { onSelect(value) }, modifier = Modifier.testTag(tag(value)),
            description = if (description.isBlank()) label(value) else "$description: ${label(value)}",
        )
    }
}

private fun thousands(tokens: Int): String = if (tokens % 1024 == 0) "${tokens / 1024}K" else "$tokens"

@Composable
private fun AnswersSheet(uiState: SettingsUiState, viewModel: SettingsViewModel, words: ModelWords, strings: HermesStrings, onDismiss: () -> Unit) {
    val language = strings.language
    val default = settingsGenerationText(language, "default")
    val muted = LocalHermesGlassTokens.current.mutedText
    ShellEntrySheet(words.answerStyle, onDismiss, "HermesAnswersSheet", footer = {
        ShellMainButton(words.save, Modifier.testTag("SaveLocalModelGenerationConfigButton")) {
            viewModel.saveModelGenerationConfig()
            onDismiss()
        }
    }) {
        val lengths = listOf(AppSettings.DEFAULT_LOCAL_MODEL_MAX_TOKENS, 512, 1024, 2048, 4096, 8192)
        SheetSetting(words.length) {
            SheetChoices((lengths + uiState.localModelMaxTokens).distinct().sorted(), uiState.localModelMaxTokens, { if (it <= 0) default else thousands(it) }, { "LocalModelMaxTokens$it" }, onSelect = viewModel::updateLocalModelMaxTokens)
        }
        GenerationSliderRow(
            words.creativity, words.creativityNote, uiState.localModelTemperature,
            AppSettings.MIN_LOCAL_MODEL_TEMPERATURE..AppSettings.MAX_LOCAL_MODEL_TEMPERATURE, viewModel::updateLocalModelTemperature, "LocalModelTemperature",
        )
        SheetSetting(words.memory) {
            SheetChoices(listOf(0, 2048, 4096, 8192, 16384, 32768, 65536), uiState.localModelContextTokens, { if (it == 0) default else thousands(it) }, { "LocalModelContext$it" }, onSelect = viewModel::updateLocalModelContextTokens)
        }
        ShellGroup {
            ShellSwitchRow(
                title = words.alsoCloud, subtitle = words.alsoCloudNote,
                checked = uiState.apiGenerationKnobsEnabled, onChange = viewModel::updateApiGenerationKnobsEnabled, switchTag = "LocalModelApiKnobs",
            )
        }
        SheetDisclosure("LocalModelConfigTab1", words.instructions) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ShellEntryArea {
                    ShellEntryField(
                        uiState.customSystemPrompt, viewModel::updateCustomSystemPrompt, settingsGenerationText(language, "system_prompt_placeholder"),
                        "LocalModelSystemPrompt", minLines = 3, maxLines = 8,
                    )
                }
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${uiState.customSystemPrompt.length} / ${AppSettings.MAX_CUSTOM_SYSTEM_PROMPT_CHARS}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = muted)
                    if (uiState.customSystemPrompt.isNotBlank()) {
                        TextButton(onClick = viewModel::clearAgentPersona, modifier = Modifier.testTag("ClearLocalModelSystemPromptButton")) { Text(settingsGenerationText(language, "clear_prompt")) }
                    }
                }
            }
        }
        SheetDisclosure("HermesFineTuning", words.fineTuning) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SheetSetting(settingsGenerationText(language, "accelerator"), note = settingsGenerationText(language, "accelerator_description")) {
                    SheetChoices(
                        listOf("auto", "cpu", "gpu"), uiState.localModelAccelerator, { if (it == "auto") settingsGenerationText(language, "auto") else it.uppercase(Locale.ROOT) },
                        { "LocalModelAccelerator-$it" }, onSelect = viewModel::updateLocalModelAccelerator,
                    )
                }
                GenerationIntegerRow(
                    settingsGenerationText(language, "cpu_threads"), if (uiState.localModelCpuThreads == 0) default else "${uiState.localModelCpuThreads}",
                    uiState.localModelCpuThreads, 0, 0, 12, 1, viewModel::updateLocalModelCpuThreads, "LocalModelCpuThreads", language,
                )
                GenerationIntegerRow(
                    settingsGenerationText(language, "max_tokens"), if (uiState.localModelMaxTokens <= 0) default else "${uiState.localModelMaxTokens}",
                    uiState.localModelMaxTokens, AppSettings.DEFAULT_LOCAL_MODEL_MAX_TOKENS, AppSettings.DEFAULT_LOCAL_MODEL_MAX_TOKENS, AppSettings.MAX_LOCAL_MODEL_MAX_TOKENS,
                    256, viewModel::updateLocalModelMaxTokens, "LocalModelMaxTokens", language,
                )
                GenerationIntegerRow(
                    strings.topKLabel(), "${uiState.localModelTopK}", uiState.localModelTopK, AppSettings.DEFAULT_LOCAL_MODEL_TOP_K, AppSettings.MIN_LOCAL_MODEL_TOP_K,
                    AppSettings.MAX_LOCAL_MODEL_TOP_K, 1, viewModel::updateLocalModelTopK, "LocalModelTopK", language,
                )
                GenerationSliderRow(
                    strings.topPLabel(), "", uiState.localModelTopP, AppSettings.MIN_LOCAL_MODEL_TOP_P..AppSettings.MAX_LOCAL_MODEL_TOP_P, viewModel::updateLocalModelTopP, "LocalModelTopP",
                )
                if (!BuildConfig.HERMES_PLAY_EDITION) {
                    SheetSetting(settingsGenerationText(language, "tool_guidance"), note = settingsGenerationText(language, "tool_mode_${uiState.localModelToolMode}_description")) {
                        SheetChoices(
                            listOf("small", "general", "large"), uiState.localModelToolMode, { settingsGenerationText(language, "tool_mode_$it") },
                            { "LocalModelToolMode-$it" }, onSelect = viewModel::updateLocalModelToolMode,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GenerationIntegerRow(
    title: String,
    valueLabel: String,
    value: Int,
    defaultValue: Int,
    minValue: Int,
    maxValue: Int,
    step: Int,
    onValueChange: (Int) -> Unit,
    testTagPrefix: String,
    language: AppLanguage,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).semantics { contentDescription = "$title $valueLabel" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(valueLabel, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText)
        }
        if (value != defaultValue) {
            TextButton(onClick = { onValueChange(defaultValue) }, modifier = Modifier.testTag("${testTagPrefix}Default")) { Text(settingsGenerationText(language, "default")) }
        }
        SettingsStepButton(
            iconRes = R.drawable.ic_ui_minus, description = "$title −", enabled = value != defaultValue && value > minValue, modifier = Modifier.testTag("${testTagPrefix}Decrease"),
        ) { onValueChange(decrementGenerationValue(value, defaultValue, minValue, step)) }
        SettingsStepButton(
            iconRes = R.drawable.ic_ui_plus, description = "$title +", enabled = value < maxValue, modifier = Modifier.testTag("${testTagPrefix}Increase"),
        ) { onValueChange(incrementGenerationValue(value, defaultValue, maxValue, step)) }
    }
}

@Composable
private fun GenerationSliderRow(title: String, note: String, value: Float, valueRange: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit, testTag: String) =
    SheetSetting(title, value = String.format(Locale.US, "%.2f", value), note = note) {
        Slider(value = value.coerceIn(valueRange.start, valueRange.endInclusive), onValueChange = onValueChange, valueRange = valueRange, modifier = Modifier.fillMaxWidth().testTag(testTag))
    }

private fun incrementGenerationValue(value: Int, defaultValue: Int, maxValue: Int, step: Int): Int {
    val base = if (value == defaultValue) 0 else value
    return (base + step).coerceAtMost(maxValue)
}

private fun decrementGenerationValue(value: Int, defaultValue: Int, minValue: Int, step: Int): Int {
    val next = (value - step).coerceAtLeast(minValue)
    return if (next <= 0) defaultValue else next
}

/** What runs the models that are on the phone. */
@Composable
private fun EngineSheet(uiState: SettingsUiState, viewModel: SettingsViewModel, words: ModelWords, strings: HermesStrings, onDismiss: () -> Unit) {
    val muted = LocalHermesGlassTokens.current.mutedText
    ShellEntrySheet(words.speedEngine, onDismiss, "HermesEngineSheet") {
        ShellGroup {
            ShellChoiceRow(
                title = words.cloudOnly, selected = uiState.onDeviceBackend == BackendKind.NONE.persistedValue, modifier = Modifier.testTag("LocalEngine-none"),
                onSelect = { viewModel.updateOnDeviceBackend(BackendKind.NONE.persistedValue) },
            )
            ShellChoiceRow(
                title = strings.llamaCppLabel.ifBlank { "llama.cpp (GGUF)" }, selected = uiState.onDeviceBackend == BackendKind.LLAMA_CPP.persistedValue, modifier = Modifier.testTag("LocalEngine-llama"),
                onSelect = { viewModel.updateOnDeviceBackend(BackendKind.LLAMA_CPP.persistedValue); viewModel.startLocalRuntimeForFlavor("GGUF") },
            )
            ShellChoiceRow(
                title = strings.liteRtLmLabel.ifBlank { "LiteRT-LM" }, selected = uiState.onDeviceBackend == BackendKind.LITERT_LM.persistedValue, modifier = Modifier.testTag("LocalEngine-litert"),
                onSelect = { viewModel.updateOnDeviceBackend(BackendKind.LITERT_LM.persistedValue); viewModel.startLocalRuntimeForFlavor("LiteRT-LM") },
            )
        }
        if (uiState.onDeviceBackend != BackendKind.NONE.persistedValue) SelectionContainer {
            Text(localizedOnDeviceSummary(uiState.onDeviceSummary, strings), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
        }
        SheetSetting(strings.gemma4MtpTitle(), note = strings.gemma4MtpDescription()) {
            SheetChoices(
                listOf("auto", "enabled", "disabled"), uiState.liteRtLmSpeculativeDecodingMode,
                { when (it) { "enabled" -> strings.gemma4MtpEnabledLabel(); "disabled" -> strings.gemma4MtpDisabledLabel(); else -> strings.gemma4MtpAutoLabel() } },
                { "LiteRtLmMtpMode-$it" }, onSelect = viewModel::updateLiteRtLmSpeculativeDecodingMode,
            )
        }
        SheetDisclosure("HermesEngineDetails", words.details) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.onDeviceInferenceTitle.ifBlank { "On-device inference" }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                listOf(strings.onDeviceInferenceDescription, PlaySettingsText.localModelHelp(strings, BuildConfig.HERMES_PLAY_EDITION), strings.liteRtLmDescription).forEachIndexed { index, note ->
                    Text(note, if (index == 1) Modifier.testTag("HermesLocalModelHelp") else Modifier, style = MaterialTheme.typography.bodyMedium, color = muted)
                }
                LocalModelDiagnosticsControls()
            }
        }
    }
}

private fun localizedOnDeviceSummary(summary: String, strings: HermesStrings): String {
    val trimmed = summary.trim()
    return when {
        trimmed.isBlank() -> strings.noCompatibleLocalModel
        trimmed == "Remote provider mode" -> strings.remoteProviderMode()
        trimmed == "Checking preferred local model…" -> strings.checkingPreferredLocalModel()
        trimmed.startsWith("No preferred local model") -> strings.noCompatibleLocalModel
        trimmed.startsWith("Preferred local model:") -> "${strings.preferredLocalModel}: ${trimmed.substringAfter(':').trim()}"
        else -> trimmed
    }
}
