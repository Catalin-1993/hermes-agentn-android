package com.mobilefork.hermesagent.ui.chat

import android.app.Activity
import android.os.SystemClock
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.ui.chat.VoiceSettings
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.privacy.VoiceInputDisclosureDialog
import com.mobilefork.hermesagent.ui.settings.SettingsNavigation
import com.mobilefork.hermesagent.voice.DictationSession
import com.mobilefork.hermesagent.voice.LocalSpeechEngine
import com.mobilefork.hermesagent.voice.LocalVoiceListener
import com.mobilefork.hermesagent.voice.LocalVoiceSession
import com.mobilefork.hermesagent.voice.NO_INTERNET
import com.mobilefork.hermesagent.voice.NO_LANGUAGE
import com.mobilefork.hermesagent.voice.SpokenLanguages
import com.mobilefork.hermesagent.voice.SystemDictationSession
import com.mobilefork.hermesagent.voice.joinWords
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Words spoken into a message box. They stand in the box as they are heard, one after another, and the
 * person can correct them there while speaking goes on.
 */
internal class ChatDictation(private val scope: CoroutineScope) {
    internal var session by mutableStateOf<DictationSession?>(null)
    internal var sendWhenHeard = false
    internal var onListening: (Boolean) -> Unit = {}
    internal var ask: () -> Unit = {}
    internal var text: () -> String = { "" }
    internal var onText: (String) -> Unit = {}

    /** The text the field last had on the screen, which is what a change by the person starts from. */
    internal var fieldText = ""
    private var draft: DictationDraft? = null
    private var before = ""
    /** Newest readings not yet in the box, by stretch. */
    private val waiting = sortedMapOf<Int, Reading>()
    private var writer: Job? = null
    private var pause: Job? = null

    private class Reading(val words: List<String>, val final: Boolean)

    /** There from the tap on the microphone until the last words are in the box (or sent, or thrown away). */
    var bar by mutableStateOf<VoiceBarUi?>(null)
        internal set
    var level by mutableFloatStateOf(0f)
        internal set

    /**
     * What went wrong with the microphone, or is worth knowing about it. It is always shown: a button that
     * does nothing and says nothing looks broken.
     */
    var notice by mutableStateOf<VoiceNotice?>(null)

    /** Starts to listen; while it listens, ends the message, which is recognized right away. */
    fun start() = session?.finish() ?: ask()

    fun finish(send: Boolean = false) {
        if (send) sendWhenHeard = true
        session?.finish()
    }

    /** Stops, and the box has again what it had before the microphone. */
    fun cancel() {
        val running = session ?: return
        running.cancel()
        forget()
        onText(before)
        ended()
    }

    /** The person changed the box to [to]. While they type, words they say wait, so nothing moves under their fingers. */
    fun type(to: String) {
        val from = fieldText
        fieldText = to
        val open = draft ?: return onText(to)
        open.followBox()
        open.type(from, to)
        show(open)
        pause?.cancel()
        pause = scope.launch {
            delay(TYPING_PAUSE_MS)
            pause = null
            write()
        }
    }

    internal fun begin() {
        before = text()
        draft = DictationDraft(before)
        bar = VoiceBarUi()
    }

    internal fun hear(index: Int, text: String, final: Boolean) {
        if (draft == null || waiting[index]?.final == true) return
        waiting[index] = Reading(text.split(' ', '\n').filter { it.isNotBlank() }, final)
        write()
    }

    /** Puts the waiting words in the box, a word at a time. */
    private fun write() {
        if (writer?.isActive == true || pause != null) return
        writer = scope.launch {
            while (waiting.isNotEmpty() && pause == null) {
                writeNext()
                delay(WORD_MS)
            }
        }
    }

    private fun writeNext(all: Boolean = false) {
        val open = draft ?: return waiting.clear()
        val index = waiting.firstKey()
        val next = waiting.getValue(index)
        open.followBox()
        // Words already shown are corrected in place; only new ones come one by one, faster when many wait.
        val shown = open.reading(index).size.coerceAtMost(next.words.size)
        val count = if (all) next.words.size else shown + maxOf(1, (next.words.size - shown) / 5)
        if (count >= next.words.size) {
            waiting.remove(index)
            open.hear(index, next.words, next.final)
        } else {
            open.hear(index, next.words.take(count), final = false)
        }
        show(open)
    }

    /** The app may have put something else in the box meanwhile, such as an older message to change. */
    private fun DictationDraft.followBox() {
        val box = this@ChatDictation.text()
        if (box != text) replaceWith(box)
    }

    private fun show(open: DictationDraft) {
        onText(open.text)
        bar = bar?.copy(provisional = open.provisional)
    }

    /** The recognizer has said everything: what still waits is written at once. */
    internal fun ended() {
        while (waiting.isNotEmpty() && draft != null) writeNext(all = true)
        forget()
        session = null
        bar = null
        level = 0f
        sendWhenHeard = false
        onListening(false)
    }

    private fun forget() {
        writer?.cancel()
        pause?.cancel()
        writer = null
        pause = null
        waiting.clear()
        draft = null
    }

    private companion object {
        const val WORD_MS = 45L
        const val TYPING_PAUSE_MS = 900L
    }
}

/**
 * Dictation for a message box: the on-phone model when it is downloaded, otherwise the phone's recognizer.
 * [text] is what the box has now and [shown] what this composition draws in it; [onText] changes it, and
 * [onSend] sends it once the last word is in.
 */
@Composable
internal fun rememberChatDictation(
    onOpenVoiceModels: () -> Unit,
    onListening: (Boolean) -> Unit = {},
    shown: String,
    text: () -> String,
    onText: (String) -> Unit,
    onSend: () -> Unit,
): ChatDictation {
    val context = LocalContext.current
    val strings = LocalHermesStrings.current
    val words = LocalChatStrings.current
    val settings = remember(context) { VoiceSettings(context) }
    val scope = rememberCoroutineScope()
    val dictation = remember { ChatDictation(scope) }
    val sendNow by rememberUpdatedState(onSend)
    val openVoiceModels by rememberUpdatedState(onOpenVoiceModels)
    var disclosureOpen by remember { mutableStateOf(false) }
    dictation.onListening = onListening
    dictation.text = text
    dictation.onText = onText
    SideEffect { dictation.fieldText = shown }
    DisposableEffect(context) { onDispose { dictation.session?.cancel() } }
    LaunchedEffect(dictation.notice) {
        val shown = dictation.notice ?: return@LaunchedEffect
        delay(if (shown.actionLabel.isBlank()) 5_000L else 9_000L)
        dictation.notice = null
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        dictation.onListening(false)
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val transcript = SpeechInputController.extractBestResult(result.data)
        if (transcript.isNullOrBlank()) dictation.notice = VoiceNotice(strings.noSpeechCaptured()) else dictation.onText(joinWords(dictation.text(), transcript))
    }

    fun localRecognitionReady(): Boolean =
        !BuildConfig.HERMES_PLAY_EDITION && settings.useLocalRecognition && LocalSpeechEngine.isAvailable(context)

    /** The phone's own speech window, for phones whose recognizer works only that way. */
    fun openSpeechWindow() {
        dictation.onListening(true)
        runCatching { speechLauncher.launch(SpeechInputController.buildIntent(SpokenLanguages.of(context).first())) }.onFailure {
            dictation.onListening(false)
            dictation.notice = VoiceNotice(strings.voiceRecognitionUnavailable())
        }
    }

    // Both recognizers keep listening through pauses: the dictation ends only when the person stops
    // it, or after a minute in which nothing is said. Words already in the field are kept.
    fun beginListening() {
        val local = localRecognitionReady()
        if (!local && !SpeechRecognizer.isRecognitionAvailable(context)) return openSpeechWindow()
        val startedAt = SystemClock.elapsedRealtime()
        val listener = object : LocalVoiceListener {
            override fun onLevel(level: Float) {
                dictation.level = level
            }

            override fun onStretch(index: Int, text: String, final: Boolean) = dictation.hear(index, text, final)

            override fun onListening() = dictation.onListening(true)

            override fun onTranscribing() {
                dictation.bar = dictation.bar?.copy(finishing = true)
            }

            override fun onResult(text: String) {
                val send = dictation.sendWhenHeard
                dictation.ended()
                // Asked to send: what was typed goes, even when nothing was heard.
                if (send && dictation.text().isNotBlank()) sendNow() else if (text.isBlank()) dictation.notice = VoiceNotice(strings.noSpeechCaptured())
            }

            override fun onFailed(message: String) {
                dictation.ended()
                // A recognizer that gives up at once does not work from inside an app on this phone.
                val saysWhy = message == NO_INTERNET || message == NO_LANGUAGE
                if (!local && !saysWhy && SystemClock.elapsedRealtime() - startedAt < 1_500L) openSpeechWindow() else dictation.notice = VoiceNotice(message)
            }
        }
        val session = if (local) LocalVoiceSession(context, listener, continuous = true) else SystemDictationSession(context, listener)
        dictation.session = session
        dictation.begin()
        dictation.onListening(true)
        dictation.notice = null
        if (!local && !BuildConfig.HERMES_PLAY_EDITION && !settings.phoneServiceExplained) {
            // Said once, beside the recording and not in front of it.
            settings.phoneServiceExplained = true
            dictation.notice = VoiceNotice(words.micPhoneService, words.localPromptOpen) {
                // The speech model is downloaded in Settings, under Models, on the Voice tab.
                SettingsNavigation.showVoiceModels()
                openVoiceModels()
            }
        }
        session.start()
    }
    val askAndListen = rememberMicAccess(
        onAllowed = ::beginListening,
        onRefused = { dictation.notice = VoiceNotice(strings.microphonePermissionRequired()) },
    )
    // The Play edition must have the speech service agreed to before the microphone, once. Elsewhere
    // Android's own question comes straight away, and the service is explained while it listens.
    dictation.ask = { if (BuildConfig.HERMES_PLAY_EDITION && !settings.speechServiceAccepted) disclosureOpen = true else askAndListen() }
    if (disclosureOpen) {
        VoiceInputDisclosureDialog(
            onAccept = {
                disclosureOpen = false
                settings.speechServiceAccepted = true
                askAndListen()
            },
            onDecline = { disclosureOpen = false },
        )
    }
    return dictation
}
