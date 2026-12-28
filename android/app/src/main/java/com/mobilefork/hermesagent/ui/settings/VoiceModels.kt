package com.mobilefork.hermesagent.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.chat.VoiceSettings
import com.mobilefork.hermesagent.ui.i18n.ModelWords
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellQuietButton
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellRowValue
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSwitchRow
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LinearProgressIndicator
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedButton
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import com.mobilefork.hermesagent.ui.theme.Slider
import com.mobilefork.hermesagent.ui.theme.TonalButton
import com.mobilefork.hermesagent.voice.LocalSpeechEngine
import com.mobilefork.hermesagent.voice.LocalSpeechModelStore
import com.mobilefork.hermesagent.voice.LocalTtsEngine
import com.mobilefork.hermesagent.voice.LocalTtsRequest
import com.mobilefork.hermesagent.voice.SpeechModelPhase
import com.mobilefork.hermesagent.voice.SpokenLanguages
import com.mobilefork.hermesagent.voice.VoiceModelCatalog
import com.mobilefork.hermesagent.voice.VoiceModelPhase
import com.mobilefork.hermesagent.voice.VoiceModelSpec
import com.mobilefork.hermesagent.voice.VoiceModelStatus
import com.mobilefork.hermesagent.voice.VoiceModelStore
import com.mobilefork.hermesagent.voice.VoiceSampleRecorder
import com.mobilefork.hermesagent.voice.VoiceSamples
import java.util.Locale
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SHEET_ELEVEN = "eleven"
private const val SHEET_HEARING = "hearing"
private const val SHEET_NOTICING = "noticing"
private const val SHEET_LANGUAGE = "language"

/**
 * The voice that reads replies, and what hears the person. One tick says which voice speaks; a tap on any
 * other one chooses it, or opens the small page that gets it first.
 */
@Composable
internal fun VoiceModels(words: ModelWords, languageTag: String) {
    val context = LocalContext.current
    val play = BuildConfig.HERMES_PLAY_EDITION
    val settings = remember { VoiceSettings(context) }
    val statuses by VoiceModelStore.statuses.collectAsState()
    val hearing by LocalSpeechModelStore.status.collectAsState()
    LaunchedEffect(Unit) {
        if (!play) {
            VoiceModelStore.refresh(context)
            LocalSpeechModelStore.refresh(context)
        }
    }
    var provider by rememberSaveable { mutableStateOf(settings.provider) }
    var chosenVoice by rememberSaveable { mutableStateOf(settings.localVoiceModel) }
    var chosenDetector by rememberSaveable { mutableStateOf(settings.speechDetector) }
    var useHearing by rememberSaveable { mutableStateOf(settings.useLocalRecognition) }
    var spokenLanguage by rememberSaveable { mutableStateOf(settings.spokenLanguage) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val choose: (String) -> Unit = {
        provider = it
        settings.provider = it
    }
    val inUse: (VoiceModelSpec) -> Boolean = { provider == VoiceSettings.LOCAL && chosenVoice == it.id && statuses[it.id]?.phase == VoiceModelPhase.Ready }

    Column(Modifier.fillMaxWidth().testTag("HermesVoiceModels"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ShellSectionLabel(words.speaks)
        ShellGroupCard {
            ShellListRow(
                title = words.phoneVoice, subtitle = words.phoneVoiceNote, modifier = Modifier.testTag("HermesVoiceProvider0"),
                onClick = { choose(VoiceSettings.SYSTEM) },
                // A voice that is chosen but not here yet leaves the reading to the phone's own.
                trailing = { if (provider != VoiceSettings.ELEVENLABS && VoiceModelCatalog.voices.none(inUse)) InUseTick(words.inUse) },
            )
            if (!play) VoiceModelCatalog.voices.forEach { spec ->
                val status = statuses[spec.id] ?: VoiceModelStatus()
                ShellRowDivider(startInset = 16.dp)
                ShellListRow(
                    title = spec.name, titleLines = 1,
                    subtitle = when (status.phase) {
                        VoiceModelPhase.Downloading -> "${words.downloading} · ${status.progress}%"
                        VoiceModelPhase.Unpacking -> words.unpacking
                        else -> words.speaksLanguages(spec.languages.sorted().map { Locale.forLanguageTag(it).getDisplayLanguage(Locale.forLanguageTag(languageTag)) })
                    },
                    modifier = Modifier.testTag("HermesVoiceModel_${spec.id}"),
                    onClick = { open = spec.id },
                    trailing = { DownloadState(status.phase == VoiceModelPhase.Ready, status.busyProgress(), inUse(spec), spec.downloadMegabytes, words) },
                )
            }
            ShellRowDivider(startInset = 16.dp)
            ShellListRow(
                title = "ElevenLabs", subtitle = words.elevenNote, modifier = Modifier.testTag("HermesVoiceProvider1"), onClick = { open = SHEET_ELEVEN },
                trailing = { if (provider == VoiceSettings.ELEVENLABS) InUseTick(words.inUse) else ShellChevron() },
            )
        }
        ShellSectionLabel(words.listens)
        ShellGroupCard {
            ShellListRow(
                title = words.spokenLanguage, titleLines = 1, modifier = Modifier.testTag("HermesSpokenLanguage"), onClick = { open = SHEET_LANGUAGE },
                leading = { ShellRowIcon(R.drawable.ic_set_globe) },
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShellRowValue(if (spokenLanguage.isBlank()) words.automatic else languageName(spokenLanguage, languageTag))
                        ShellChevron()
                    }
                },
            )
            if (!play) {
                val ready = hearing.phase == SpeechModelPhase.Ready
                val hearingProgress = hearing.progress.takeIf { hearing.phase == SpeechModelPhase.Downloading }
                ShellRowDivider(startInset = 54.dp)
                ShellListRow(
                    title = words.hearing, subtitle = hearingProgress?.let { "${words.downloading} · $it%" } ?: words.hearingNote,
                    modifier = Modifier.testTag("HermesLocalSpeechCard"), onClick = { open = SHEET_HEARING },
                    leading = { ShellRowIcon(R.drawable.ic_ui_ear) },
                    trailing = { DownloadState(ready, hearingProgress, ready && useHearing, LocalSpeechModelStore.sizeMegabytes, words) },
                )
                ShellRowDivider(startInset = 54.dp)
                ShellListRow(
                    title = words.noticing, subtitle = words.noticingNote,
                    modifier = Modifier.testTag("HermesSpeechDetectors"), onClick = { open = SHEET_NOTICING },
                    leading = { ShellRowIcon(R.drawable.ic_form_wave) },
                    trailing = { if (statuses[chosenDetector]?.phase == VoiceModelPhase.Ready) InUseTick(words.inUse) else ShellChevron() },
                )
            }
        }
    }

    val close = { open = null }
    when (val page = open) {
        null -> Unit
        SHEET_ELEVEN -> ElevenLabsSheet(settings, words, close) { choose(VoiceSettings.ELEVENLABS) }
        SHEET_HEARING -> HearingSheet(words, useHearing, { useHearing = it; settings.useLocalRecognition = it }, close)
        SHEET_LANGUAGE -> SpokenLanguageSheet(spokenLanguage, words, languageTag, close) {
            spokenLanguage = it
            settings.spokenLanguage = it
            close()
        }
        SHEET_NOTICING -> DetectorsSheet(statuses, chosenDetector, words, close) {
            chosenDetector = it
            settings.speechDetector = it
        }
        else -> VoiceModelCatalog.voices.firstOrNull { it.id == page }?.let { spec ->
            VoiceSheet(spec, statuses[spec.id] ?: VoiceModelStatus(), inUse(spec), settings, words, languageTag, close) {
                chosenVoice = spec.id
                settings.localVoiceModel = spec.id
                choose(VoiceSettings.LOCAL)
            }
        }
    }
}

private fun VoiceModelStatus.busyProgress(): Int? = when (phase) {
    VoiceModelPhase.Downloading -> progress
    VoiceModelPhase.Unpacking -> 100
    else -> null
}

/** What a row says at its end about something that can be downloaded: its size, how far it is, or that it is in use. */
@Composable
private fun DownloadState(ready: Boolean, progress: Int?, inUse: Boolean, megabytes: Int, words: ModelWords) {
    when {
        inUse -> InUseTick(words.inUse)
        progress != null -> CircularProgressIndicator({ progress / 100f }, Modifier.size(22.dp), strokeWidth = 2.5.dp)
        ready -> ShellChevron()
        else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ShellRowValue("$megabytes MB")
            ShellChevron()
        }
    }
}

/** The end of a page that gets something: how far the download is and a way to stop it, or the button that starts it. */
@Composable
private fun DownloadFooter(progress: Int?, unpacking: Boolean, megabytes: Int, words: ModelWords, downloadTag: String, cancelTag: String, onDownload: () -> Unit, onCancel: () -> Unit) {
    if (progress == null) {
        ShellMainButton("${words.getIt} · $megabytes MB", Modifier.testTag(downloadTag), iconRes = R.drawable.ic_form_download, onClick = onDownload)
    } else {
        LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp))
        if (!unpacking) ShellQuietButton(words.stopDownload, Modifier.testTag(cancelTag), onClick = onCancel)
    }
}

@Composable
private fun VoiceSheet(
    spec: VoiceModelSpec,
    status: VoiceModelStatus,
    inUse: Boolean,
    settings: VoiceSettings,
    words: ModelWords,
    languageTag: String,
    onDismiss: () -> Unit,
    onUse: () -> Unit,
) {
    val context = LocalContext.current
    val ready = status.phase == VoiceModelPhase.Ready
    ShellEntrySheet(spec.name, onDismiss, "HermesVoiceSheet", note = spec.summary, footer = {
        if (ready) {
            ShellMainButton(if (inUse) words.inUse else words.useVoice, Modifier.testTag("HermesVoiceUse_${spec.id}"), done = inUse) {
                onUse()
                onDismiss()
            }
            ShellQuietButton(words.remove, Modifier.testTag("HermesVoiceRemove_${spec.id}"), destructive = true) { VoiceModelStore.remove(context, spec.id) }
        } else {
            DownloadFooter(
                status.busyProgress(), status.phase == VoiceModelPhase.Unpacking, spec.downloadMegabytes, words, "HermesVoiceDownload_${spec.id}", "HermesVoiceCancel_${spec.id}",
                onDownload = { VoiceModelStore.download(context, spec.id) }, onCancel = { VoiceModelStore.cancel(spec.id) },
            )
        }
    }) {
        Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (ready) VoiceExtras(spec, settings, words, languageTag)
            if (status.phase == VoiceModelPhase.Error) Problem(status.message.ifBlank { words.failed })
            Credit(spec.credit)
        }
    }
}

@Composable
private fun Problem(text: String) = Text(text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)

/** Who made it: its licence asks that this stays in sight wherever it is offered. */
@Composable
private fun Credit(text: String) = Text(text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)

@Composable
private fun ElevenLabsSheet(settings: VoiceSettings, words: ModelWords, onDismiss: () -> Unit, onUse: () -> Unit) {
    var key by rememberSaveable { mutableStateOf("") }
    var voice by rememberSaveable { mutableStateOf(settings.elevenLabsVoiceId) }
    val hasKey by produceState(false) { value = withContext(Dispatchers.IO) { settings.elevenLabsKey.isNotBlank() } }
    ShellEntrySheet("ElevenLabs", onDismiss, "HermesElevenLabsSheet", note = words.elevenNote, footer = {
        ShellMainButton(words.use, Modifier.testTag("HermesVoiceSave"), enabled = hasKey || key.isNotBlank()) {
            if (key.isNotBlank()) settings.elevenLabsKey = key
            settings.elevenLabsVoiceId = voice
            onUse()
            onDismiss()
        }
    }) {
        OutlinedTextField(
            value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth().testTag("HermesVoiceKey"), singleLine = true, label = { Text(words.key) },
            visualTransformation = PasswordVisualTransformation(), supportingText = if (hasKey && key.isBlank()) ({ Text(words.keySaved) }) else null,
        )
        OutlinedTextField(value = voice, onValueChange = { voice = it }, modifier = Modifier.fillMaxWidth().testTag("HermesVoiceId"), singleLine = true, label = { Text(words.voiceId) })
    }
}

@Composable
private fun HearingSheet(words: ModelWords, use: Boolean, onUse: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val status by LocalSpeechModelStore.status.collectAsState()
    val ready = status.phase == SpeechModelPhase.Ready
    ShellEntrySheet(words.hearing, onDismiss, "HermesHearingSheet", note = words.hearingNote, footer = {
        if (ready) {
            ShellQuietButton(words.remove, Modifier.testTag("HermesLocalSpeechRemove"), destructive = true) { LocalSpeechModelStore.remove(context) }
        } else {
            DownloadFooter(
                status.progress.takeIf { status.phase == SpeechModelPhase.Downloading }, false, LocalSpeechModelStore.sizeMegabytes, words, "HermesLocalSpeechDownload", "HermesLocalSpeechCancel",
                onDownload = { LocalSpeechModelStore.download(context) }, onCancel = LocalSpeechModelStore::cancel,
            )
        }
    }) {
        if (ready) ShellGroup { ShellSwitchRow(title = words.useForMic, checked = use, onChange = onUse, switchTag = "HermesLocalSpeechSwitch") }
        if (status.phase == SpeechModelPhase.Error) Problem(status.message.ifBlank { words.failed })
        Credit(LocalSpeechModelStore.CREDIT)
    }
}

private fun languageName(tag: String, inLanguage: String): String {
    val reader = Locale.forLanguageTag(inLanguage)
    return Locale.forLanguageTag(tag).getDisplayLanguage(reader).replaceFirstChar { it.titlecase(reader) }
}

/** Which language the microphone listens in: found out while the person speaks, or always the same one. */
@Composable
private fun SpokenLanguageSheet(chosen: String, words: ModelWords, languageTag: String, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    val context = LocalContext.current
    val offered = remember { SpokenLanguages.offered(context) }
    ShellEntrySheet(words.spokenLanguage, onDismiss, "HermesSpokenLanguageSheet") {
        ShellGroup {
            ShellListRow(
                title = words.automatic, subtitle = words.automaticNote, modifier = Modifier.testTag("HermesSpokenLanguage_auto"), onClick = { onChoose("") },
                trailing = { if (chosen.isBlank()) InUseTick(words.inUse) },
            )
            offered.forEach { tag ->
                ShellListRow(
                    title = languageName(tag, languageTag), titleLines = 1, modifier = Modifier.testTag("HermesSpokenLanguage_$tag"), onClick = { onChoose(tag) },
                    trailing = { if (chosen == tag) InUseTick(words.inUse) },
                )
            }
        }
    }
}

/** The tiny models that notice when someone starts and stops talking. A tap gets one, or turns it on and off. */
@Composable
private fun DetectorsSheet(statuses: Map<String, VoiceModelStatus>, chosen: String, words: ModelWords, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    val context = LocalContext.current
    ShellEntrySheet(words.noticing, onDismiss, "HermesDetectorsSheet", note = words.noticingNote) {
        ShellGroup {
            VoiceModelCatalog.detectors.forEach { spec ->
                val status = statuses[spec.id] ?: VoiceModelStatus()
                val ready = status.phase == VoiceModelPhase.Ready
                ShellListRow(
                    title = spec.name, subtitle = if (status.phase == VoiceModelPhase.Error) status.message.ifBlank { words.failed } else spec.summary, subtitleLines = 3,
                    modifier = Modifier.testTag("HermesVoiceUse_${spec.id}"),
                    onClick = {
                        when {
                            ready -> onChoose(if (chosen == spec.id) "" else spec.id)
                            status.busyProgress() == null -> VoiceModelStore.download(context, spec.id)
                        }
                    },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when {
                                ready -> {
                                    if (chosen == spec.id) InUseTick(words.inUse)
                                    IconButton(onClick = { VoiceModelStore.remove(context, spec.id) }, modifier = Modifier.testTag("HermesVoiceRemove_${spec.id}")) {
                                        Icon(painterResource(R.drawable.ic_action_trash), words.remove, Modifier.size(20.dp), tint = LocalHermesGlassTokens.current.mutedText)
                                    }
                                }
                                status.busyProgress() != null -> CircularProgressIndicator({ (status.busyProgress() ?: 0) / 100f }, Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                else -> {
                                    ShellRowValue("${spec.downloadMegabytes.coerceAtLeast(1)} MB")
                                    Icon(painterResource(R.drawable.ic_form_download), words.getIt, Modifier.padding(start = 10.dp).size(20.dp), tint = LocalHermesGlassTokens.current.mutedText)
                                }
                            }
                        }
                    },
                )
            }
        }
        Credit(VoiceModelCatalog.detectors.joinToString("\n") { it.credit })
    }
}

/** Listening to a voice, choosing one of its speakers and how fast it reads, and for cloning voices the recording they copy. */
@Composable
private fun ColumnScope.VoiceExtras(spec: VoiceModelSpec, settings: VoiceSettings, words: ModelWords, languageTag: String) {
    val context = LocalContext.current
    var voice by remember(spec.id) { mutableIntStateOf(settings.localVoice(spec.id).coerceIn(0, spec.voiceNames.lastIndex)) }
    var speed by remember { mutableFloatStateOf(settings.localVoiceSpeed) }
    var speaking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    // Bumped whenever the recording or its words change, so Listen follows what is there now.
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(spec.id) { onDispose { if (speaking) LocalTtsEngine.stop() } }

    if (spec.canClone) CloneRecording(spec, onChanged = { revision += 1 })
    val reference = remember(spec.id, revision) { VoiceSamples.referenceFor(context, spec) }
    if (spec.voiceNames.size > 1) {
        fun move(by: Int) {
            voice = (voice + by + spec.voiceNames.size) % spec.voiceNames.size
            settings.setLocalVoice(spec.id, voice)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SettingsStepButton(R.drawable.ic_ui_arrow_left, "${words.speaker} −", enabled = true, modifier = Modifier.testTag("HermesVoicePrev_${spec.id}")) { move(-1) }
            Column(Modifier.weight(1f)) {
                Text(spec.voiceNames[voice], Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "${words.speaker} ${voice + 1} / ${spec.voiceNames.size}", Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText,
                )
            }
            SettingsStepButton(R.drawable.ic_ui_arrow_right, "${words.speaker} +", enabled = true, modifier = Modifier.testTag("HermesVoiceNext_${spec.id}")) { move(1) }
        }
    }
    SheetSetting(words.speed, "${"%.1f".format(Locale.ROOT, speed)}×") {
        Slider(
            value = speed,
            onValueChange = {
                speed = it
                settings.localVoiceSpeed = it
            },
            valueRange = 0.6f..1.6f,
            modifier = Modifier.testTag("HermesVoiceSpeed"),
        )
    }
    ShellGroup {
        SheetAction(if (speaking) words.stop else words.listen, if (speaking) R.drawable.ic_ui_stop else R.drawable.ic_action_speaker, "HermesVoiceListen_${spec.id}", enabled = !spec.canClone || reference != null) {
            if (speaking) {
                LocalTtsEngine.stop()
                speaking = false
            } else {
                problem = ""
                val wanted = AppSettingsStore(context).load().languageTag.ifBlank { languageTag }
                val tag = if (spec.speaks(wanted)) wanted else "en"
                speaking = true
                LocalTtsEngine.speak(
                    context,
                    LocalTtsRequest(
                        spec = spec,
                        text = sampleSentence(tag),
                        languageTag = tag,
                        voice = settings.localVoice(spec.id),
                        speed = speed,
                        reference = if (spec.canClone) VoiceSamples.referenceFor(context, spec) else null,
                    ),
                ) { failed, message ->
                    speaking = false
                    if (failed) problem = message.ifBlank { "The voice could not speak." }
                }
            }
        }
    }
    if (problem.isNotBlank()) Problem(problem)
}

/** Recording the voice a cloning model copies, and the words said in it when the model needs them. */
@Composable
private fun CloneRecording(spec: VoiceModelSpec, onChanged: () -> Unit) {
    val context = LocalContext.current
    val glass = LocalHermesGlassTokens.current
    var hasOwn by remember { mutableStateOf(VoiceSamples.hasOwn(context)) }
    var recording by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf(VoiceSamples.ownText(context)) }
    var working by remember { mutableStateOf(false) }
    val recorder = remember {
        VoiceSampleRecorder(
            onTick = { seconds = it },
            onDone = { samples ->
                recording = false
                if (samples == null) {
                    message = "The microphone could not start."
                } else if (samples.size < VoiceSamples.MIN_SECONDS * 16_000) {
                    message = "That was too short. Speak for at least ${VoiceSamples.MIN_SECONDS.toInt()} seconds."
                } else {
                    VoiceSamples.saveOwn(context, samples, 16_000)
                    hasOwn = true
                    onChanged()
                    message = "Saved ${samples.size / 16_000} seconds of your voice."
                }
            },
        )
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            recording = true
            seconds = 0
            recorder.start()
        } else {
            message = "The microphone is needed to record your voice."
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            when {
                hasOwn -> "Copying: your recording"
                spec.needsReferenceText -> "Copying: nothing yet"
                else -> "Copying: the demo voice that comes with the model"
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton(
                onClick = {
                    if (recording) {
                        recorder.stop()
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        message = ""
                        recording = true
                        seconds = 0
                        recorder.start()
                    } else {
                        permission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                modifier = Modifier.weight(1f).testTag("HermesVoiceRecord"),
            ) { Text(if (recording) "Stop (${seconds}s)" else if (hasOwn) "Record again" else "Record my voice") }
            if (hasOwn && !recording) {
                OutlinedButton(
                    onClick = {
                        VoiceSamples.removeOwn(context)
                        hasOwn = false
                        transcript = ""
                        message = ""
                        onChanged()
                    },
                    modifier = Modifier.testTag("HermesVoiceRecordingDelete"),
                ) { Text("Delete") }
            }
        }
        Text(
            "Speak clearly for 8 to ${VoiceSamples.MAX_SECONDS} seconds, in a quiet room, in the language the voice will speak.",
            style = MaterialTheme.typography.bodyMedium,
            color = glass.mutedText,
        )
        if (spec.needsReferenceText && hasOwn) {
            OutlinedTextField(
                value = transcript,
                onValueChange = {
                    transcript = it
                    VoiceSamples.saveOwnText(context, it)
                    onChanged()
                },
                label = { Text("The words you said, exactly") },
                modifier = Modifier.fillMaxWidth().testTag("HermesVoiceTranscript"),
                minLines = 2,
            )
            if (LocalSpeechEngine.isAvailable(context)) {
                OutlinedButton(
                    onClick = {
                        working = true
                        thread(name = "hermes-voice-transcript") {
                            val text = runCatching {
                                VoiceSamples.ownSamples(context)?.let { LocalSpeechEngine.transcribe(context, it) }.orEmpty()
                            }.getOrDefault("")
                            VoiceSamples.saveOwnText(context, text)
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                transcript = text
                                onChanged()
                                working = false
                                if (text.isBlank()) message = "The speech model could not hear any words. Type them instead."
                            }
                        }
                    },
                    enabled = !working,
                    modifier = Modifier.fillMaxWidth().testTag("HermesVoiceTranscribe"),
                ) { Text(if (working) "Listening…" else "Fill in from the recording") }
            }
        }
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium, color = glass.mutedText)
    }
}

private fun sampleSentence(languageTag: String): String = when (languageTag.substringBefore('-').lowercase()) {
    "ro" -> "Bună ziua! Mă numesc Brain și sunt asistentul tău personal. Astăzi calendarul tău arată o întâlnire la ora zece."
    "fr" -> "Bonjour ! Je m'appelle Brain, votre assistant personnel. Aujourd'hui, votre agenda indique une réunion à dix heures."
    "de" -> "Guten Tag! Ich bin Brain, dein persönlicher Assistent. Heute zeigt dein Kalender einen Termin um zehn Uhr."
    "es" -> "¡Hola! Soy Brain, tu asistente personal. Hoy tu calendario muestra una reunión a las diez."
    "it" -> "Ciao! Sono Brain, il tuo assistente personale. Oggi il tuo calendario mostra una riunione alle dieci."
    else -> "Hello! I am Brain, your personal assistant. Today your calendar shows a meeting at ten o'clock."
}
