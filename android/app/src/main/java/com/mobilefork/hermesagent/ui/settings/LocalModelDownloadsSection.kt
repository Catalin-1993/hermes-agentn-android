package com.mobilefork.hermesagent.ui.settings

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.models.DetectedHfModel
import com.mobilefork.hermesagent.models.VerifiedLocalModelArtifacts
import com.mobilefork.hermesagent.models.VerifiedLocalModelMirrors
import com.mobilefork.hermesagent.ui.i18n.HermesStrings
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.ModelWords
import com.mobilefork.hermesagent.ui.i18n.modelScopeLicencesButton
import com.mobilefork.hermesagent.ui.i18n.modelScopeMirrorButton
import com.mobilefork.hermesagent.ui.i18n.modelScopeMirrorNote
import com.mobilefork.hermesagent.ui.i18n.modelScopeResearchNotice
import com.mobilefork.hermesagent.ui.i18n.modelSettingsText
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellConfirm
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellQuietButton
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellSheetPages
import com.mobilefork.hermesagent.ui.shell.ShellSwitchRow
import com.mobilefork.hermesagent.ui.theme.LinearProgressIndicator
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField

internal fun recommendedLocalModelCardTestTag(presetId: String): String =
    "RecommendedLocalModelCard-$presetId"

internal fun dispatchAcceptedLocalModelRuntimeHandoff(
    result: LocalModelRuntimeHandoffResult,
    onAccepted: (
        requiredLlamaCppRuntimeLane: String?,
        selectionGeneration: Long,
    ) -> Unit,
): Boolean {
    val accepted = result as? LocalModelRuntimeHandoffResult.Accepted ?: return false
    onAccepted(accepted.requiredLlamaCppRuntimeLane, accepted.selectionGeneration)
    return true
}

/** A model's name without how it was packed: that stands in its details. */
internal fun plainModelName(title: String): String = title
    .replace(Regex("\\s*\\([^)]*\\)"), "")
    .replace(Regex("\\s+I?Q\\d\\w*\\b"), "")
    .replace(" Claude Opus Fable5", " Thinking")
    .trim().ifBlank { title }

/** What is open over the list of models on this phone. */
private const val SHEET_OPTIONS = "options"
private const val SHEET_MORE = "more"
private const val SHEET_PRESET = "preset:"
private const val SHEET_MINE = "mine:"

/**
 * The models that run on the phone itself: the ones already here, a few to begin with, and a file of the
 * person's own. Every row opens a small page with one thing to do.
 */
@Composable
fun LocalModelDownloadsSection(
    dataSaverMode: Boolean,
    offlineAirplaneMode: Boolean,
    onDataSaverModeChange: (Boolean) -> Unit,
    selectedBackend: String,
    onRuntimeFlavorSelected: (String) -> Unit,
    onRequiredLlamaCppRuntimeLane: (String?) -> Unit,
    onCompletedDownloadReady: (runtimeFlavor: String, selectionGeneration: Long) -> Boolean,
    importModelClickOverride: (() -> Unit)? = null,
    /** How starting a model is going, in words. */
    runtimeStatus: String = "",
    viewModel: LocalModelDownloadsViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val strings = LocalHermesStrings.current
    val language = LocalShellStrings.current.extra.mkLanguage
    val words = remember(language) { ModelWords(language) }
    val muted = LocalHermesGlassTokens.current.mutedText
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRemovalId by rememberSaveable { mutableStateOf<String?>(null) }
    val onPhone = selectedBackend.isNotBlank() && selectedBackend != "none"
    val importModelLauncher = rememberLauncherForActivityResult(LocalModelDocumentPicker()) { uri ->
        if (uri != null) {
            viewModel.importLocalModelFile(uri)
        }
    }

    LaunchedEffect(selectedBackend) {
        viewModel.syncSelectedBackend(selectedBackend)
    }

    LaunchedEffect(uiState.pendingAutoStartRecordId, uiState.downloads) {
        val pendingId = uiState.pendingAutoStartRecordId
        if (pendingId.isNotBlank()) {
            val completed = uiState.downloads.firstOrNull { item ->
                item.id == pendingId && item.statusLabel == "completed"
            }
            if (completed != null) {
                var runtimeHandoffAccepted = false
                val promotionAccepted = dispatchAcceptedLocalModelRuntimeHandoff(
                    result = viewModel.promoteDownloadedModelForAutoStart(completed.id),
                ) { _, selectionGeneration ->
                    runtimeHandoffAccepted = runCatching {
                        onCompletedDownloadReady(completed.runtimeFlavor, selectionGeneration)
                    }.getOrDefault(false)
                }
                if (promotionAccepted) {
                    viewModel.completePendingAutoStartHandoff(completed.id, runtimeHandoffAccepted)
                }
            }
        }
    }

    // One that is already here stands in the first list only.
    val suggested = LocalModelDownloadsViewModel.recommendedModelPresets.filter { preset -> uiState.downloads.none { it.title == preset.title } }
    val download: (RecommendedLocalModelPreset, Boolean) -> Unit = { preset, mirror ->
        onRuntimeFlavorSelected(preset.runtimeFlavor)
        onRequiredLlamaCppRuntimeLane(viewModel.startRecommendedModelDownload(preset.id, dataSaverMode, useModelScope = mirror))
        open = null
    }

    Column(Modifier.fillMaxWidth().testTag("ModelPickerCard"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (uiState.downloads.isNotEmpty()) {
            ShellSectionLabel(modelSettingsText(strings.language, "installed"))
            ShellGroupCard {
                uiState.downloads.forEachIndexed { index, item ->
                    if (index > 0) ShellRowDivider(startInset = 16.dp)
                    val inUse = onPhone && item.isPreferred && item.statusLabel == "completed"
                    ShellListRow(
                        title = plainModelName(item.title),
                        subtitle = item.shortStatus(inUse, words),
                        titleLines = 1,
                        modifier = Modifier.testTag("LocalModel-${item.id}"),
                        onClick = { open = SHEET_MINE + item.id },
                        trailing = {
                            when {
                                inUse -> InUseTick(words.inUse)
                                item.canOpenSystemDownloads -> CircularProgressIndicator({ item.progressFraction }, Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                else -> ShellChevron()
                            }
                        },
                    )
                }
            }
        }
        if (uiState.isImporting) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("ModelImportProgress"))
        }
        listOf(uiState.inspectionStatus, uiState.candidateSummary).filter { it.isNotBlank() }.forEachIndexed { index, note ->
            Text(
                strings.localModelUiText(note), style = MaterialTheme.typography.bodyMedium, color = muted,
                modifier = Modifier.padding(horizontal = 4.dp).then(if (index == 0) Modifier.testTag("ModelImportStatus") else Modifier).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (uiState.candidateRamWarning.isNotBlank()) {
            Text(strings.localModelUiText(uiState.candidateRamWarning), Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (runtimeStatus.isNotBlank() && uiState.downloads.isNotEmpty()) {
            Text(runtimeStatus, Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = muted)
        }
        ShellSectionLabel(modelSettingsText(strings.language, "choose"))
        ShellGroupCard {
            suggested.forEach { preset ->
                ShellListRow(
                    title = plainModelName(preset.title),
                    subtitle = words.phoneModel(preset.id),
                    titleLines = 1,
                    modifier = Modifier.testTag(recommendedLocalModelCardTestTag(preset.id)),
                    onClick = { open = SHEET_PRESET + preset.id },
                    trailing = { SizeAndChevron(Formatter.formatShortFileSize(context, preset.expectedBytes)) },
                )
                ShellRowDivider(startInset = 16.dp)
            }
            ShellListRow(title = words.moreModels, modifier = Modifier.testTag("ModelDownloadCatalog"), onClick = { open = SHEET_MORE }, trailing = { ShellChevron() })
        }
        Text(
            if (offlineAirplaneMode) words.offline else words.phoneNote, Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            style = MaterialTheme.typography.bodySmall, color = muted,
        )
        ShellGroupCard(Modifier.padding(top = 6.dp)) {
            ShellListRow(
                title = modelSettingsText(strings.language, "import"),
                modifier = Modifier.testTag("HermesImportModelButton"),
                onClick = { if (!uiState.isImporting) importModelClickOverride?.invoke() ?: importModelLauncher.launch(arrayOf("*/*")) },
                leading = { ShellRowIcon(R.drawable.ic_action_file) },
            )
            ShellRowDivider(startInset = 54.dp)
            ShellListRow(
                title = words.options,
                modifier = Modifier.testTag("ModelDownloadOptions"),
                onClick = { open = SHEET_OPTIONS },
                leading = { ShellRowIcon(R.drawable.ic_form_download) },
                trailing = { ShellChevron() },
            )
        }
    }

    val page = open.orEmpty()
    val close = { open = null }
    when {
        page == SHEET_OPTIONS -> DownloadOptionsSheet(
            dataSaverMode, onDataSaverModeChange, uiState.huggingFaceToken, viewModel::updateHuggingFaceToken, viewModel::saveHuggingFaceToken,
            viewModel::refreshDownloads, words, strings, close,
        )
        page == SHEET_MORE -> MoreModelsSheet(uiState, offlineAirplaneMode, viewModel::refreshDetectedModels, words, strings, close) { selectedDetectedModel ->
            onRuntimeFlavorSelected(selectedDetectedModel.runtimeFlavor)
            onRequiredLlamaCppRuntimeLane(viewModel.selectDetectedModel(selectedDetectedModel.id))
            onRequiredLlamaCppRuntimeLane(viewModel.startDetectedModelDownload(dataSaverMode))
            close()
        }
        page.startsWith(SHEET_PRESET) -> LocalModelDownloadsViewModel.recommendedModelPresets.firstOrNull { it.id == page.removePrefix(SHEET_PRESET) }
            ?.let { preset -> PresetSheet(preset, !offlineAirplaneMode, words, strings, close) { mirror -> download(preset, mirror) } }
        page.startsWith(SHEET_MINE) -> uiState.downloads.firstOrNull { it.id == page.removePrefix(SHEET_MINE) }?.let { item ->
            InstalledModelSheet(
                item, inUse = onPhone && item.isPreferred, words = words, strings = strings, onDismiss = close,
                onUse = {
                    dispatchAcceptedLocalModelRuntimeHandoff(
                        result = viewModel.setPreferredDownload(item.id),
                    ) { _, selectionGeneration ->
                        onCompletedDownloadReady(item.runtimeFlavor, selectionGeneration)
                    }
                    close()
                },
                onMobileData = { viewModel.restartDownloadOnMobileData(item.id); close() },
                onSystemDownloads = viewModel::openSystemDownloads,
                onRemove = { pendingRemovalId = item.id },
            )
        }
    }
    pendingRemovalId?.let { recordId ->
        ShellConfirm(
            title = modelSettingsText(strings.language, "remove_title"),
            text = modelSettingsText(strings.language, "remove_help"),
            confirm = strings.remove.ifBlank { "Remove" },
            dismiss = modelSettingsText(strings.language, "cancel"),
            destructive = true,
            confirmTag = "RemoveLocalModelConfirm",
            onConfirm = {
                pendingRemovalId = null
                open = null
                viewModel.removeDownload(recordId)
            },
            onDismiss = { pendingRemovalId = null },
        )
    }
}

private fun LocalModelDownloadItemUi.shortStatus(inUse: Boolean, words: ModelWords): String = when {
    inUse -> words.inUse
    statusLabel == "completed" -> words.ready
    statusLabel == "paused" -> "${words.waiting} · $progressLabel"
    canOpenSystemDownloads -> "${words.downloading} · $progressLabel"
    else -> words.failed
}

@Composable
private fun SizeAndChevron(size: String) = androidx.compose.foundation.layout.Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    com.mobilefork.hermesagent.ui.shell.ShellRowValue(size)
    ShellChevron()
}

/** A model that can be downloaded: what it is good for, and one button. What it is made of waits under Details. */
@Composable
private fun PresetSheet(preset: RecommendedLocalModelPreset, online: Boolean, words: ModelWords, strings: HermesStrings, onDismiss: () -> Unit, onDownload: (mirror: Boolean) -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val muted = LocalHermesGlassTokens.current.mutedText
    val mirror = remember(preset.id) { VerifiedLocalModelArtifacts.find(preset.repoOrUrl, preset.filePath)?.let(VerifiedLocalModelMirrors::forArtifact) }
    ShellSheet(onDismiss, "HermesLocalModelSheet", Modifier.animateContentSize(), footer = {
        ShellMainButton(words.download, Modifier.testTag("HermesLocalModelDownload"), enabled = online) { onDownload(false) }
    }) {
        ShellSheetHeader(plainModelName(preset.title), note = Formatter.formatShortFileSize(context, preset.expectedBytes))
        Text(words.phoneModel(preset.id), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        if (!online) Text(words.offline, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
        SheetDisclosure("HermesLocalModelDetails", words.details) {
            Text(
                strings.recommendedLocalModelDescription(preset.id, preset.description), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
            )
            SheetFact(words.kind, "${preset.runtimeFlavor} · ${strings.recommendedLocalModelTestedLabel(preset.id, preset.testedLabel)}", long = true)
            SheetFact(words.source, preset.repoOrUrl, long = true)
            SheetFact(words.file, preset.filePath, long = true)
            SheetFact(words.version, preset.revision, long = true)
            SheetFact(words.check, "SHA-256 ${preset.sha256}", long = true)
            if (mirror != null) {
                SheetAction(strings.modelScopeMirrorButton(), R.drawable.ic_form_download, "ModelScopeMirror-${preset.id}", enabled = online) { onDownload(true) }
                Text(
                    strings.modelScopeMirrorNote(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("ModelScopeNote-${preset.id}"),
                    style = MaterialTheme.typography.bodyMedium, color = muted,
                )
                if (mirror.researchOnly) {
                    Text(
                        strings.modelScopeResearchNotice(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("ModelScopeResearch-${preset.id}"),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                    )
                }
                SheetAction(strings.modelScopeLicencesButton(), R.drawable.ic_action_external, "ModelScopeLicences-${preset.id}") {
                    uriHandler.openUri("https://modelscope.cn/models/${mirror.repoId}")
                }
            }
        }
    }
}

/** A model that is here, or on its way: use it, or remove it. */
@Composable
private fun InstalledModelSheet(
    item: LocalModelDownloadItemUi,
    inUse: Boolean,
    words: ModelWords,
    strings: HermesStrings,
    onDismiss: () -> Unit,
    onUse: () -> Unit,
    onMobileData: () -> Unit,
    onSystemDownloads: () -> Unit,
    onRemove: () -> Unit,
) {
    val muted = LocalHermesGlassTokens.current.mutedText
    val here = item.statusLabel == "completed"
    ShellSheet(onDismiss, "HermesLocalModelSheet", Modifier.animateContentSize(), footer = {
        if (here) ShellMainButton(if (inUse) words.startIt else words.useIt, Modifier.testTag("HermesLocalModelUse"), onClick = onUse)
        else if (item.canRestartOnMobileData) ShellMainButton(strings.restartOnMobileData(), Modifier.testTag("HermesLocalModelMobileData"), onClick = onMobileData)
        ShellQuietButton(words.remove, Modifier.testTag("RemoveLocalModel-${item.id}"), destructive = true, onClick = onRemove)
    }) {
        ShellSheetHeader(plainModelName(item.title), note = item.shortStatus(here && inUse, words))
        if (!here) {
            if (item.canOpenSystemDownloads) LinearProgressIndicator({ item.progressFraction }, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
            Text(strings.localModelUiText(item.statusMessage), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
        }
        if (item.ramWarning.isNotBlank()) {
            Text(strings.localModelUiText(item.ramWarning), Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (item.canOpenSystemDownloads) ShellGroup { SheetAction(strings.openSystemDownloads(), R.drawable.ic_form_download, onClick = onSystemDownloads) }
        SheetDisclosure("HermesLocalModelDetails", words.details) {
            SheetFact(words.kind, item.runtimeFlavor)
            SheetFact(words.size, item.progressLabel)
            SheetFact(words.place, item.localPath, long = true)
            if (here) SheetFact(words.ready, strings.localModelUiText(item.statusMessage), long = true)
        }
    }
}

/** The rest of the models that the app knows to work: the list, and each one's own page. */
@Composable
private fun MoreModelsSheet(
    uiState: LocalModelDownloadsUiState,
    offline: Boolean,
    onRefresh: () -> Unit,
    words: ModelWords,
    strings: HermesStrings,
    onDismiss: () -> Unit,
    onDownload: (DetectedHfModel) -> Unit,
) {
    val context = LocalContext.current
    val muted = LocalHermesGlassTokens.current.mutedText
    var selected by rememberSaveable { mutableStateOf("") }
    // The list comes from the internet, the first time it is asked for.
    LaunchedEffect(Unit) { if (uiState.detectedModels.isEmpty() && !offline) onRefresh() }
    ShellSheet(onDismiss, "HermesMoreModels", Modifier.animateContentSize()) {
        ShellSheetPages(selected, depth = { if (it.isBlank()) 0 else 1 }) { shown ->
            val model = uiState.detectedModels.firstOrNull { it.id == shown }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (model == null) {
                    ShellSheetHeader(words.moreModels)
                    if (uiState.detectedModels.isNotEmpty()) {
                        ShellGroup {
                            uiState.detectedModels.forEach { each ->
                                ShellListRow(
                                    title = plainModelName(each.title),
                                    modifier = Modifier.testTag("HermesDetectedModel-${each.id}"),
                                    onClick = { selected = each.id },
                                    trailing = { SizeAndChevron(each.expectedBytes?.let { Formatter.formatShortFileSize(context, it) }.orEmpty()) },
                                )
                            }
                        }
                    }
                    val note = if (offline) words.offline else strings.localModelUiText(uiState.workerCatalogStatus)
                    if (note.isNotBlank()) {
                        Text(note, Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = muted)
                    }
                    ShellGroup { SheetAction(strings.refreshCatalog(), R.drawable.ic_action_refresh, enabled = !offline, onClick = onRefresh) }
                } else {
                    ShellSheetHeader(plainModelName(model.title), note = model.expectedBytes?.let { Formatter.formatShortFileSize(context, it) }.orEmpty(), onBack = { selected = "" })
                    Text(strings.localModelUiText(model.summary), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    ShellMainButton(words.download, enabled = model.quickStartEligible && !offline) { onDownload(model) }
                    SheetDisclosure("HermesDetectedModelDetails", words.details) {
                        SheetFact(words.kind, model.runtimeFlavor)
                        SheetFact(words.source, model.repoOrUrl, long = true)
                        SheetFact(words.file, model.filePath, long = true)
                        SheetFact(words.version, model.revision, long = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadOptionsSheet(
    wifiOnly: Boolean,
    onWifiOnly: (Boolean) -> Unit,
    token: String,
    onToken: (String) -> Unit,
    onSaveToken: () -> Unit,
    onRefresh: () -> Unit,
    words: ModelWords,
    strings: HermesStrings,
    onDismiss: () -> Unit,
) {
    var typed by rememberSaveable { mutableStateOf(false) }
    ShellSheet(onDismiss, "HermesDownloadOptions", footer = if (typed) ({
        ShellMainButton(words.save) {
            onSaveToken()
            onDismiss()
        }
    }) else null) {
        ShellSheetHeader(words.options)
        ShellGroup {
            ShellSwitchRow(title = words.wifiOnly, subtitle = words.wifiOnlyNote, checked = wifiOnly, onChange = onWifiOnly, switchTag = "HermesDownloadWifiOnly")
            SheetAction(words.refresh, R.drawable.ic_action_refresh) { onRefresh(); onDismiss() }
        }
        OutlinedTextField(
            value = token,
            onValueChange = { typed = true; onToken(it) },
            label = { Text(strings.huggingFaceTokenOptional.ifBlank { "Hugging Face token (optional)" }) },
            modifier = Modifier.fillMaxWidth().testTag("HermesHuggingFaceToken"),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
        )
    }
}
