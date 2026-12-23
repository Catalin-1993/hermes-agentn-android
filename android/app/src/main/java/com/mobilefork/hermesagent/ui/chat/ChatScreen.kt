package com.mobilefork.hermesagent.ui.chat

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.api.assistantDisplayText
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.ui.agents.AgentAvatar
import com.mobilefork.hermesagent.ui.agents.AgentPresence
import com.mobilefork.hermesagent.ui.agents.AgentTask
import com.mobilefork.hermesagent.ui.agents.AnimatedAgentAvatar
import com.mobilefork.hermesagent.ui.agents.GroupAvatar
import com.mobilefork.hermesagent.ui.agents.presenceOf
import com.mobilefork.hermesagent.ui.auth.AuthViewModel
import com.mobilefork.hermesagent.ui.chat.LibraryPick
import com.mobilefork.hermesagent.ui.chat.rich.RichBlockCard
import com.mobilefork.hermesagent.ui.chat.rich.RichImageGroup
import com.mobilefork.hermesagent.ui.chat.rich.RichSegment
import com.mobilefork.hermesagent.ui.chat.rich.RichTableCard
import com.mobilefork.hermesagent.ui.chat.rich.parseRichSegments
import com.mobilefork.hermesagent.ui.chat.rich.speakableReplyText
import com.mobilefork.hermesagent.ui.i18n.LocalCallStrings
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalConversationStrings
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.greetingFor
import com.mobilefork.hermesagent.ui.i18n.playEditionSummary
import com.mobilefork.hermesagent.ui.privacy.AiContentReportDialog
import com.mobilefork.hermesagent.ui.shell.AppSection
import com.mobilefork.hermesagent.ui.shell.ShellActionItem
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.shell.shellAboveBarAndKeyboard
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.HermesEasing
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.canvasVeil
import com.mobilefork.hermesagent.ui.theme.chosenInk
import com.mobilefork.hermesagent.ui.theme.hermesGlass
import com.mobilefork.hermesagent.ui.theme.hermesPressScale
import java.io.File
import kotlin.math.pow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal const val CHAT_BOTTOM_ANCHOR_KEY = "HermesChatBottomAnchor"
private const val CHAT_FOLLOW_RATE = 0.22f
private const val CHAT_FOLLOW_SETTLE_FRAMES = 45

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = viewModel(),
    keywordHighlightingEnabled: Boolean,
    aboveTabBar: Boolean = false,
    /** Opens the browser where the person shows the agent a task once. */
    onOpenTeachBrowser: () -> Unit = {},
    authViewModel: AuthViewModel,
    onNavigateToSection: (AppSection) -> Unit,
    onContextActionsChanged: (List<ShellActionItem>) -> Unit = {},
    onOpenContextActions: (() -> Unit)? = null,
    onOpenAgentProfile: ((AgentProfile) -> Unit)? = null,
    onOpenGroupDetails: ((String) -> Unit)? = null,
    onApplyProvider: (String) -> Boolean,
    onApplyModel: (String) -> Boolean,
    onOpenSettingsPage: (com.mobilefork.hermesagent.ui.settings.SettingsPage) -> Unit = {},
    onOpenMenu: (() -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsState()
    val remoteConsentTarget by viewModel.remoteConsentTarget.collectAsState()
    remoteConsentTarget?.let { target ->
        com.mobilefork.hermesagent.ui.privacy.RemoteProcessingConsentDialog(
            target, viewModel::acceptRemoteProcessingConsent, viewModel::declineRemoteProcessingConsent,
        )
    }
    var generationElapsedSeconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(uiState.isSending) {
        if (!uiState.isSending) {
            generationElapsedSeconds = 0L
            return@LaunchedEffect
        }
        val startedAt = SystemClock.elapsedRealtime()
        while (true) {
            generationElapsedSeconds = ((SystemClock.elapsedRealtime() - startedAt) / 1_000L)
                .coerceAtLeast(0L)
            delay(1_000L)
        }
    }
    val strings = LocalHermesStrings.current
    val shell = LocalShellStrings.current
    val agentsRevision by AgentStore.revision.collectAsState()
    val participants = remember(uiState.activeConversationId, agentsRevision, uiState.conversationSummaries) {
        viewModel.participantsFor(uiState.activeConversationId)
    }
    val activeAgent = participants.agent
    val activeSpeaker = participants.agentsById[uiState.activeSpeakerId]
    val visibleMessages = remember(uiState.messages, uiState.showIntermediateSteps, participants.isGroup) {
        when {
            // A member's turn appears with its first words; until then the indicator shows who writes.
            participants.isGroup -> uiState.messages.filter { it.role == "user" || it.content.isNotBlank() }
            uiState.showIntermediateSteps -> uiState.messages
            else -> uiState.messages.filter { it.role == "user" || it.eventType == AgentEventType.FinalAnswer }
        }
    }
    val workSteps = remember(uiState.messages, participants.isGroup) {
        if (participants.isGroup) emptyList() else workStepsOfLastTurn(uiState.messages)
    }
    // Each reply's steps, for the work line on it; the reply being written is the live one.
    val workStepsByReply = remember(uiState.messages, participants.isGroup) {
        if (participants.isGroup) emptyMap() else workStepsByReply(uiState.messages)
    }
    val liveReplyId = remember(uiState.messages, uiState.isSending, participants.isGroup) {
        if (!uiState.isSending || participants.isGroup) {
            null
        } else {
            val turnStart = uiState.messages.indexOfLast { it.role == "user" } + 1
            uiState.messages.drop(turnStart).lastOrNull { it.eventType == AgentEventType.FinalAnswer }?.id
        }
    }
    var stepsSheetReplyId by rememberSaveable(uiState.activeConversationId) { mutableStateOf<String?>(null) }
    stepsSheetReplyId?.let { replyId ->
        val steps = workStepsByReply[replyId]
        if (!steps.isNullOrEmpty()) {
            WorkStepsSheet(
                steps = steps,
                live = replyId == liveReplyId,
                elapsed = formatGenerationElapsed(generationElapsedSeconds),
                onDismiss = { stepsSheetReplyId = null },
            )
        }
    }
    // The step in hand, held long enough to be seen: the face, its badge and the live line all show this one.
    val stepInHand = rememberHeld(workSteps.lastOrNull { it.running }?.let(::workStepKind).takeIf { uiState.isSending }, LIVE_LABEL_MIN_MILLIS)
    val setbacks = remember(workSteps) { workSteps.count { it.failed } }
    // What the agent asks, and what it asked, each under the message it belongs to.
    val asks = rememberChatAsks(uiState.activeConversationId)
    val waitingAsks = asks.filter { it.waits }.map { it.id }
    val asksByMessage = remember(asks, visibleMessages) { placeChatAsks(visibleMessages, asks) }
    // What the agent is doing, for the avatar: waiting, thinking, using a tool, or writing the reply.
    val presence = remember(uiState.isSending, uiState.messages, workSteps) {
        presenceOf(
            isSending = uiState.isSending,
            writing = uiState.messages.lastOrNull { it.role == "assistant" }?.content?.isNotBlank() == true,
            toolRunning = workSteps.any { it.running },
        )
    }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard = remember(focusManager, keyboardController) {
        {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
    }
    val conversationWords = LocalConversationStrings.current
    var editingReplyId by rememberSaveable { mutableStateOf<String?>(null) }
    var sourcesOfId by rememberSaveable { mutableStateOf<String?>(null) }
    // Follows a reply only until the reader scrolls back through it themselves.
    var followReply by rememberSaveable { mutableStateOf(true) }
    // User drag/fling on the transcript must dismiss the IME so scrolling near the composer
    // never re-opens or resizes the keyboard (imeNestedScroll was the main cause).
    val dismissKeyboardOnScroll = remember(dismissKeyboard) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Any vertical nested scroll (user drag near composer/list) hides IME.
                // source filter avoided for BOM compatibility (Drag/Fling vs UserInput).
                if (available.y != 0f) {
                    dismissKeyboard()
                }
                if (available.y > 0f) {
                    followReply = false
                }
                return Offset.Zero
            }
        }
    }
    val listState = rememberLazyListState()
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total <= 0) {
                true
            } else {
                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf true
                lastVisible >= (total - 2).coerceAtLeast(0)
            }
        }
    }
    val scrollScope = rememberCoroutineScope()
    val latestMessageFingerprint = uiState.messages.lastOrNull()?.let { message ->
        "${message.id}:${message.role}:${message.content.length}:${uiState.messages.size}"
    }.orEmpty()
    val showScrollToBottom by remember {
        derivedStateOf {
            val totalItems = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible < totalItems - 2
        }
    }
    var ttsController by remember(context) { mutableStateOf<HermesTtsController?>(null) }
    var composerActionMenuOpen by rememberSaveable { mutableStateOf(false) }
    var quickMenuOpen by rememberSaveable { mutableStateOf(false) }
    var contextPage by rememberSaveable { mutableStateOf(ContextPage.Home) }
    var voiceDisclosureOpen by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        onDispose {
            ttsController?.shutdown()
        }
    }

    // What went wrong with the microphone, or is worth knowing about it. It is always shown: a button that
    // does nothing and says nothing looks broken.
    var voiceNotice by remember { mutableStateOf<VoiceNotice?>(null) }
    LaunchedEffect(voiceNotice) {
        val shown = voiceNotice ?: return@LaunchedEffect
        delay(if (shown.actionLabel.isBlank()) 5_000L else 9_000L)
        voiceNotice = null
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.setListening(false)
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val transcript = SpeechInputController.extractBestResult(result.data)
        if (transcript.isNullOrBlank()) {
            voiceNotice = VoiceNotice(strings.noSpeechCaptured())
        } else {
            viewModel.applyVoiceInput(transcript)
        }
    }
    // Speech recognition that runs on this phone, when its model is downloaded and switched on.
    val voiceSettings = remember(context) { VoiceSettings(context) }
    val localWords = LocalChatStrings.current
    // The dictation in progress: the on-phone model when it is downloaded, otherwise the phone's recognizer.
    var localVoice by remember { mutableStateOf<com.mobilefork.hermesagent.voice.DictationSession?>(null) }
    // The recording bar: shown from the tap until the words are in the field (or sent, or thrown away).
    var voiceBar by remember { mutableStateOf<VoiceBarUi?>(null) }
    var voiceLevel by remember { mutableFloatStateOf(0f) }
    var sendAfterVoice by remember { mutableStateOf(false) }
    DisposableEffect(context) { onDispose { localVoice?.cancel() } }
    val live = rememberChatLive(viewModel, activeAgent, onRefused = { voiceNotice = VoiceNotice(strings.microphonePermissionRequired()) }) {
        // One voice at a time: a reply being read out would be heard as the person speaking.
        ttsController?.shutdown()
        ttsController = null
        localVoice?.cancel()
        localVoice = null
        voiceBar = null
        viewModel.setListening(false)
        dismissKeyboard()
    }
    fun localRecognitionReady(): Boolean =
        !com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION &&
            voiceSettings.useLocalRecognition &&
            com.mobilefork.hermesagent.voice.LocalSpeechEngine.isAvailable(context)
    /** The phone's own speech window, for phones whose recognizer works only that way. */
    fun openSpeechWindow() {
        viewModel.setListening(true)
        runCatching { speechLauncher.launch(SpeechInputController.buildIntent()) }.onFailure {
            viewModel.setListening(false)
            voiceNotice = VoiceNotice(strings.voiceRecognitionUnavailable())
        }
    }
    fun beginListening() {
        // Both recognizers keep listening through pauses: the dictation ends only when the person stops
        // it, or after a minute in which nothing is said. Words already in the field are kept.
        val systemDictation = !localRecognitionReady() &&
            android.speech.SpeechRecognizer.isRecognitionAvailable(context)
        if (localRecognitionReady() || systemDictation) {
            val startedAt = SystemClock.elapsedRealtime()
            val voiceListener = object : com.mobilefork.hermesagent.voice.LocalVoiceListener {
                    override fun onLevel(level: Float) {
                        voiceLevel = level
                    }

                    override fun onPartial(text: String) {
                        voiceBar = voiceBar?.copy(heard = text)
                    }

                    override fun onListening() {
                        viewModel.setListening(true)
                    }

                    override fun onTranscribing() {
                        voiceBar = voiceBar?.copy(finishing = true)
                    }

                    override fun onResult(text: String) {
                        localVoice = null
                        voiceBar = null
                        voiceLevel = 0f
                        if (text.isBlank()) {
                            sendAfterVoice = false
                            viewModel.setListening(false)
                            voiceNotice = VoiceNotice(strings.noSpeechCaptured())
                        } else {
                            viewModel.applyVoiceInput(text)
                        }
                    }

                    override fun onFailed(message: String) {
                        localVoice = null
                        voiceBar = null
                        voiceLevel = 0f
                        sendAfterVoice = false
                        viewModel.setListening(false)
                        // A recognizer that gives up at once does not work from inside an app on this phone.
                        if (systemDictation && SystemClock.elapsedRealtime() - startedAt < 1_500L) openSpeechWindow() else voiceNotice = VoiceNotice(message)
                    }
                }
            val session: com.mobilefork.hermesagent.voice.DictationSession = if (systemDictation) {
                com.mobilefork.hermesagent.voice.SystemDictationSession(context, voiceListener)
            } else {
                com.mobilefork.hermesagent.voice.LocalVoiceSession(context, voiceListener, continuous = true)
            }
            localVoice = session
            voiceBar = VoiceBarUi(heard = "", finishing = false)
            viewModel.setListening(true)
            voiceNotice = null
            if (systemDictation && !com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION && !voiceSettings.phoneServiceExplained) {
                // Said once, beside the recording and not in front of it.
                voiceSettings.phoneServiceExplained = true
                voiceNotice = VoiceNotice(localWords.micPhoneService, localWords.localPromptOpen) {
                    // The speech model is downloaded in Settings, under Models, on the Voice tab.
                    com.mobilefork.hermesagent.ui.settings.SettingsNavigation.showVoiceModels()
                    onOpenSettingsPage(com.mobilefork.hermesagent.ui.settings.SettingsPage.Models)
                }
            }
            session.start()
        } else {
            openSpeechWindow()
        }
    }
    val askAndListen = rememberMicAccess(
        onAllowed = ::beginListening,
        onRefused = { voiceNotice = VoiceNotice(strings.microphonePermissionRequired()) },
    )
    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.attachImage(uri.toString())
        }
    }
    // The camera app writes a full-size photo into a file of ours. The camera permission is asked for
    // first: the app declares it, so the camera app refuses to start without it.
    val chatWords = LocalChatStrings.current
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = pendingCameraPath?.let(::File)
        pendingCameraPath = null
        live.resume()
        if (taken && file != null && file.length() > 0L) {
            viewModel.attachImage(Uri.fromFile(file).toString())
        } else {
            file?.delete()
            viewModel.setStatus(strings.cameraCaptureCanceled())
        }
    }
    fun launchCamera() {
        val directory = File(context.cacheDir, "hermes-camera").apply { mkdirs() }
        val file = File(directory, "camera-${System.currentTimeMillis()}.jpg")
        runCatching {
            val target = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            pendingCameraPath = file.absolutePath
            live.pause()
            cameraLauncher.launch(target)
        }.onFailure { error ->
            pendingCameraPath = null
            live.resume()
            viewModel.setStatus(
                when (error) {
                    is ActivityNotFoundException -> chatWords.cameraUnavailable
                    is SecurityException -> chatWords.cameraPermission
                    else -> strings.cameraAttachFailed(error.message ?: "unknown error")
                },
            )
        }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else viewModel.setStatus(chatWords.cameraPermission)
    }
    fun startCamera() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) launchCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.attachFile(uri.toString())
        }
    }

    fun speak(text: String): Boolean {
        val controller = ttsController ?: HermesTtsController(context).also { ttsController = it }
        val worked = controller.speak(text)
        if (!worked) {
            viewModel.setStatus(strings.speechPlaybackNotReady())
        }
        return worked
    }

    com.mobilefork.hermesagent.desktop.DesktopOfferHost()
    fun cancelVoiceBar() {
        localVoice?.cancel()
        localVoice = null
        voiceBar = null
        voiceLevel = 0f
        sendAfterVoice = false
        viewModel.setListening(false)
        viewModel.setStatus("")
    }
    fun startVoiceInput() {
        // A second tap while it listens ends the message; it is recognized right away.
        val running = localVoice
        if (running != null) {
            running.finish()
            return
        }
        // The Play edition must have the speech service agreed to before the microphone, once. Elsewhere
        // Android's own question comes straight away, and the service is explained while it listens.
        if (com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION && !voiceSettings.speechServiceAccepted) {
            voiceDisclosureOpen = true
        } else {
            askAndListen()
        }
    }
    if (voiceDisclosureOpen) {
        com.mobilefork.hermesagent.ui.privacy.VoiceInputDisclosureDialog(
            onAccept = {
                voiceDisclosureOpen = false
                voiceSettings.speechServiceAccepted = true
                askAndListen()
            },
            onDecline = { voiceDisclosureOpen = false },
        )
    }

    fun applyProvider(providerId: String): Boolean {
        return onApplyProvider(providerId)
    }

    fun applyModel(modelName: String): Boolean {
        return onApplyModel(modelName)
    }

    fun startAuthMethod(methodId: String): Boolean {
        if (com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) {
            onNavigateToSection(AppSection.Settings)
            return false
        }
        val supported = setOf("openrouter", "openai", "codex", "chatgpt", "claude", "gemini", "qwen", "qwen-coding-plan", "qwen-oauth", "zai", "google", "email", "phone")
        if (methodId !in supported) return false
        return authViewModel.startAuth(methodId)
    }

    val callWords = LocalCallStrings.current
    val liveSpeakerOn = live.state?.speakerOn
    val shellActions = remember(shell, uiState.messages, uiState.showIntermediateSteps, participants.isGroup, liveSpeakerOn) {
        buildList {
            if (liveSpeakerOn != null) {
                add(
                    ShellActionItem(
                        label = if (liveSpeakerOn) callWords.liveToEarpiece else callWords.liveToSpeaker,
                        iconRes = R.drawable.ic_call_volume,
                        onClick = live::toggleSpeaker,
                    ),
                )
            }
            if (participants.isGroup) {
                // A group keeps one conversation, and its members use no tools: no steps to show.
                if (onOpenGroupDetails != null) {
                    add(
                        ShellActionItem(
                            label = shell.editGroup,
                            iconRes = R.drawable.ic_app_people,
                            onClick = { onOpenGroupDetails(uiState.activeConversationId) },
                        ),
                    )
                }
            } else {
                add(
                    ShellActionItem(
                        label = shell.newChat,
                        iconRes = R.drawable.ic_ui_plus,
                        onClick = { viewModel.startNewConversation() },
                    ),
                )
                add(
                    ShellActionItem(
                        label = if (uiState.showIntermediateSteps) shell.hideSteps else shell.showSteps,
                        iconRes = R.drawable.ic_tab_history,
                        onClick = viewModel::toggleIntermediateSteps,
                    ),
                )
            }
            addAll(listOf(
            ShellActionItem(
                label = shell.speakLastReply,
                iconRes = R.drawable.ic_action_speaker,
                onClick = { if (live.active) live.say(viewModel.latestAssistantReply()) else speak(viewModel.latestAssistantReply()) },
            ),
            ShellActionItem(
                label = shell.clearConversation,
                iconRes = R.drawable.ic_action_trash,
                destructive = true,
                onClick = viewModel::clearCurrentConversation,
            ),
            ))
        }
    }

    SideEffect {
        onContextActionsChanged(shellActions)
    }

    // A new question rises to the top of the transcript and its answer grows underneath it.
    // The empty tail below the answer is what makes that position reachable; it shrinks by
    // exactly what the answer gains, so the question never moves until the answer is taller
    // than the screen. From there the transcript follows the newest line.
    var anchorMessageId by rememberSaveable { mutableStateOf<String?>(null) }
    var anchorTailPx by rememberSaveable { mutableIntStateOf(0) }
    var seenUserMessageId by rememberSaveable { mutableStateOf<String?>(null) }
    var seenConversationId by rememberSaveable { mutableStateOf<String?>(null) }
    val lastUserMessageId = visibleMessages.lastOrNull { it.role == "user" }?.id
    LaunchedEffect(uiState.activeConversationId, lastUserMessageId) {
        val sameConversation = seenConversationId == uiState.activeConversationId
        val isNewQuestion = lastUserMessageId != null &&
            lastUserMessageId != seenUserMessageId &&
            (sameConversation || uiState.isSending)
        seenConversationId = uiState.activeConversationId
        seenUserMessageId = lastUserMessageId
        if (isNewQuestion) {
            followReply = true
            anchorMessageId = lastUserMessageId
            anchorTailPx = snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
            withFrameNanos { }
            val index = visibleMessages.indexOfFirst { it.id == lastUserMessageId }
            if (index >= 0) listState.animateScrollToItem(index)
        } else if (!sameConversation) {
            anchorMessageId = null
            anchorTailPx = 0
            if (visibleMessages.isNotEmpty()) listState.scrollToItem(visibleMessages.size)
        }
    }
    LaunchedEffect(anchorMessageId) {
        val anchor = anchorMessageId ?: return@LaunchedEffect
        snapshotFlow { chatAnchorTailPx(listState.layoutInfo, anchor) }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { anchorTailPx = it }
    }
    LaunchedEffect(listState) {
        // The room of the transcript grows and shrinks: the message box, the keyboard, the island at the top. A
        // transcript that was at its last line stays there, instead of going under them.
        var clear = 0
        snapshotFlow { listState.layoutInfo }.collect { info ->
            val now = info.viewportEndOffset - info.afterContentPadding
            val grew = clear - now
            clear = now
            if (grew <= 0) return@collect
            val hidden = chatReplyOverflowPx(info)
            if (hidden > 0.5f && hidden <= grew + 1f) listState.dispatchRawDelta(hidden)
        }
    }
    val followStep = rememberUpdatedState(followReply)
    LaunchedEffect(uiState.isSending, anchorMessageId) {
        // Keeps running a moment past the end: the text reveal finishes after the last token.
        var settledFrames = 0
        while (uiState.isSending || settledFrames < CHAT_FOLLOW_SETTLE_FRAMES) {
            withFrameNanos { }
            val overflow = if (followStep.value && anchorTailPx == 0) chatReplyOverflowPx(listState.layoutInfo) else 0f
            if (overflow > 0.5f) {
                settledFrames = 0
                listState.scrollBy(overflow * CHAT_FOLLOW_RATE)
            } else {
                settledFrames++
            }
        }
    }
    LaunchedEffect(latestMessageFingerprint) {
        // Replies with no question above them, such as command feedback, stay in view.
        if (anchorMessageId == null && visibleMessages.isNotEmpty() && isNearBottom) {
            listState.animateScrollToItem(visibleMessages.size)
        }
    }

    LaunchedEffect(waitingAsks) {
        // A question is never asked below the edge: the transcript goes to it as its card opens.
        if (waitingAsks.isEmpty()) return@LaunchedEffect
        followReply = true
        repeat(CHAT_FOLLOW_SETTLE_FRAMES) {
            withFrameNanos { }
            val overflow = chatReplyOverflowPx(listState.layoutInfo)
            if (overflow > 0.5f) listState.scrollBy(overflow * CHAT_FOLLOW_RATE)
        }
    }

    LaunchedEffect(uiState.isSending) {
        if (uiState.isSending) {
            dismissKeyboard()
        }
    }

    fun copyMessage(message: ChatUiMessage) {
        val text = messageClipboardText(message, strings.attachmentFallback())
        if (text.isNotBlank()) {
            copyTextToClipboard(context, strings.messageClipboardLabel(), text)
            viewModel.setStatus("Message copied")
        }
    }

    fun actionsFor(message: ChatUiMessage): MessageActions {
        val isUser = message.role == "user"
        val isReply = !isUser && message.content.isNotBlank()
        val single = !participants.isGroup
        val play = com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION
        // While an answer is being written the conversation is not taken apart under it.
        val idle = !uiState.isSending
        val branchTitle = conversationWords.branchTitle(uiState.activeConversationTitle)
        return MessageActions(
            copy = { copyMessage(message) },
            edit = when {
                isUser -> { { viewModel.stageMessageEdit(message.id) } }
                isReply && idle -> { { editingReplyId = message.id } }
                else -> null
            },
            regenerate = if (isReply && idle && single) { { followReply = true; viewModel.regenerateReply(message.id, branchTitle) } } else null,
            resend = if (isUser) { { viewModel.resendMessage(message.id) } } else null,
            branch = if (idle && single && message.content.isNotBlank()) {
                { viewModel.branchConversation(uiState.activeConversationId, message.id, branchTitle) }
            } else null,
            sources = if (isReply) { { sourcesOfId = message.id } } else null,
            speak = if (isReply) { { if (live.active) live.say(message.content) else speak(speakableReplyText(message.content)) } } else null,
            saveToLibrary = if (isReply && !play) {
                {
                    viewModel.saveReplyToLibrary(message.id) { saved ->
                        if (saved) android.widget.Toast.makeText(context, conversationWords.savedToLibrary, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            } else null,
            share = if (message.content.isNotBlank()) { { shareText(context, messageClipboardText(message, strings.attachmentFallback())) } } else null,
            // The person reacts to the agent's replies; the agent reacts to the person's messages.
            react = if (isReply) { { emoji -> viewModel.reactTo(message.id, emoji) } } else null,
        )
    }

    editingReplyId?.let { id ->
        val reply = uiState.messages.firstOrNull { it.id == id }
        if (reply == null) editingReplyId = null else EditReplySheet(
            text = reply.content,
            onDismiss = { editingReplyId = null },
            onSave = { text ->
                editingReplyId = null
                viewModel.editReply(id, text)
            },
        )
    }
    sourcesOfId?.let { id ->
        ReplySourcesSheet(
            sources = remember(id, uiState.messages) { replySources(uiState.messages, id, conversationWords) },
            onDismiss = { sourcesOfId = null },
        )
    }

    fun handleSend() {
        if (live.state?.holding == true) {
            // Being heard out: what was said and what was typed go together.
            dismissKeyboard()
            live.done()
            return
        }
        val input = uiState.input.trim()
        if (input.isEmpty() && uiState.attachments.isEmpty()) return
        dismissKeyboard()
        if (input.isEmpty()) {
            viewModel.sendMessage()
            return
        }
        val commandResult = ChatCommandRouter.execute(
            rawInput = input,
            host = ChatCommandHost(
                openHistory = { onNavigateToSection(AppSection.History) },
                newConversation = viewModel::startNewConversation,
                clearConversation = viewModel::clearCurrentConversation,
                navigateToSection = onNavigateToSection,
                applyProvider = ::applyProvider,
                applyModel = ::applyModel,
                startAuthMethod = ::startAuthMethod,
                speakLastReply = { speak(viewModel.latestAssistantReply()) },
            ),
            strings = strings,
        )
        if (commandResult.handled) {
            viewModel.consumeCommandResult(input, commandResult.feedback)
        } else {
            viewModel.sendMessage()
        }
    }
    // "Send" on the recording bar: the words land in the field first, then go out as a normal message.
    LaunchedEffect(sendAfterVoice, uiState.input) {
        if (sendAfterVoice && uiState.input.isNotBlank() && !uiState.isListening) {
            sendAfterVoice = false
            handleSend()
        }
    }

    com.mobilefork.hermesagent.ui.shell.ShellFloatingBox(shown = aboveTabBar)
    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        BoxWithConstraints(
            // Do not use imeNestedScroll here — it makes dragging near the composer
            // open/resize the keyboard while scrolling the chat transcript.
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val tinyVerticalViewport = maxHeight < 360.dp
            val tinyHorizontalViewport = maxWidth < 260.dp
            val tinyRuntimeViewport = tinyVerticalViewport || tinyHorizontalViewport
            val imeVisible = WindowInsets.isImeVisible
            val density = LocalDensity.current
            // The transcript runs the whole height of the page. The header and the composer float
            // over it, and it fades out under them, so these three measurements place both.
            var pageTopInRoot by remember { mutableFloatStateOf(0f) }
            var headerBottomInRoot by remember { mutableFloatStateOf(0f) }
            var composerTopInRoot by remember { mutableFloatStateOf(0f) }
            var composerBottomInRoot by remember { mutableFloatStateOf(0f) }
            val pageHeightPx = constraints.maxHeight.toFloat()
            val topContentPadding = with(density) { (headerBottomInRoot - pageTopInRoot).coerceAtLeast(0f).toDp() } +
                ChatWorkLineHeight
            val bottomContentPadding = if (composerTopInRoot > 0f) {
                with(density) { (pageHeightPx - (composerTopInRoot - pageTopInRoot)).coerceAtLeast(0f).toDp() } + 8.dp
            } else {
                CHAT_COMPOSER_FALLBACK_CLEARANCE
            }
            // Talking with one agent, its picture has a stage of its own over the chat; a group and a small window keep the header.
            val liveStage = LocalLiveStage.current
            val onStage = liveStage != null && live.state != null && !participants.isGroup && maxHeight >= 480.dp && maxWidth >= 300.dp
            val livePresence = when {
                live.state?.phase == com.mobilefork.hermesagent.ui.calls.CallPhase.Speaking -> AgentPresence.Speaking
                live.state?.phase == com.mobilefork.hermesagent.ui.calls.CallPhase.Listening && live.state.muted.not() -> AgentPresence.Listening
                uiState.isSending && waitingAsks.isNotEmpty() -> AgentPresence.Waiting
                uiState.isSending && stepInHand != null -> AgentPresence.Working
                else -> presence
            }
            val workLabel = if (uiState.isSending && workSteps.isNotEmpty()) liveWorkLabel(workSteps, shell, com.mobilefork.hermesagent.ui.i18n.LocalWorkStageStrings.current) else ""
            if (liveStage != null) {
                val cast = live.state?.takeIf { onStage }?.let { state ->
                    LiveCast(
                        agent = activeAgent, live = live, state = state, presence = livePresence,
                        task = stepInHand?.task() ?: AgentTask.General, setbacks = setbacks, workLabel = workLabel,
                        sending = uiState.isSending, asks = waitingAsks.isNotEmpty(),
                        saying = { viewModel.uiState.value.messages.lastOrNull { it.role == "assistant" }?.content.orEmpty() },
                        onOpenMenu = onOpenMenu,
                    )
                }
                SideEffect { liveStage.cast = cast }
                DisposableEffect(liveStage) { onDispose { liveStage.cast = null } }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 960.dp)
                    .padding(horizontal = if (tinyRuntimeViewport) 4.dp else ShellPageMargin)
                    .onGloballyPositioned { coordinates ->
                        pageTopInRoot = coordinates.positionInRoot().y
                    },
            ) {
                if (uiState.messages.isEmpty() && asks.isEmpty()) {
                    EmptyChatHint(
                        body = shell.groupEmptyBody.takeIf { participants.isGroup },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topContentPadding, bottom = bottomContentPadding)
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { dismissKeyboard() })
                            },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // Nested scroll only — avoid parent detectTapGestures here so
                            // SelectionContainer long-press / message action hits stay reliable.
                            .nestedScroll(dismissKeyboardOnScroll),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .chatEdgeFade(
                                    headerBottom = { headerBottomInRoot - pageTopInRoot },
                                    composerTop = { composerTopInRoot - pageTopInRoot },
                                    composerBottom = { composerBottomInRoot - pageTopInRoot },
                                )
                                .testTag("HermesChatMessageList"),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding),
                        ) {
                            itemsIndexed(visibleMessages, key = { _, message -> message.id }) { index, message ->
                                val previous = visibleMessages.getOrNull(index - 1)
                                Column(
                                    // New messages fade in. They never slide: the anchor owns all movement.
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(durationMillis = 220),
                                        placementSpec = null,
                                        fadeOutSpec = tween(durationMillis = 120),
                                    ),
                                ) {
                                    if (shouldShowChatTimeSeparator(previous?.createdAtEpochMs, message.createdAtEpochMs)) {
                                        ChatTimeSeparator(message.createdAtEpochMs)
                                    }
                                    if (message.role != "user" && message.eventType != AgentEventType.FinalAnswer) {
                                        AgentEventCard(message = message)
                                    } else {
                                        ChatBubble(
                                            message = message,
                                            groupSender = message.senderAgentId
                                                .takeIf { participants.isGroup && message.role != "user" }
                                                ?.takeIf { it.isNotBlank() }
                                                ?.let { id ->
                                                    participants.agentsById[id] ?: AgentProfile(id = id, name = shell.agentRemoved)
                                                },
                                            keywordHighlightingEnabled = keywordHighlightingEnabled,
                                            onSendPrompt = viewModel::sendQuickPrompt,
                                            actions = actionsFor(message),
                                            workTrail = message.takeIf { it.role != "user" }?.let { reply ->
                                                val steps = workStepsByReply[reply.id].orEmpty()
                                                val live = reply.id == liveReplyId
                                                if (steps.isEmpty() && !live) null else WorkTrail(reply.id, steps, live) {
                                                    dismissKeyboard()
                                                    stepsSheetReplyId = reply.id
                                                }
                                            },
                                            latest = !uiState.isSending && index == visibleMessages.lastIndex && message.role != "user" && message.content.isNotBlank(),
                                        )
                                    }
                                    asksByMessage[message.id]?.let { ChatAsks(it, uiState.activeConversationId) }
                                }
                            }
                            asksByMessage[""]?.let { item(key = "HermesChatAsks") { ChatAsks(it, uiState.activeConversationId) } }
                            item(key = CHAT_BOTTOM_ANCHOR_KEY) {
                                Spacer(
                                    modifier = Modifier
                                        .height(with(density) { anchorTailPx.toDp() }.coerceAtLeast(1.dp))
                                        .testTag(CHAT_BOTTOM_ANCHOR_KEY),
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = showScrollToBottom,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = bottomContentPadding),
                            enter = fadeIn(tween(160)) + scaleIn(tween(240, easing = HermesEasing), initialScale = 0.6f),
                            exit = fadeOut(tween(140)) + scaleOut(tween(180, easing = HermesEasing), targetScale = 0.6f),
                        ) {
                            ShellRoundButton(
                                iconRes = R.drawable.ic_ui_arrow_down,
                                contentDescription = shell.scrollToBottom,
                                onClick = {
                                    dismissKeyboard()
                                    followReply = true
                                    scrollScope.launch {
                                        listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
                                    }
                                },
                                size = 40.dp,
                                testTag = "HermesChatScrollToBottom",
                            )
                        }
                    }
                }
                Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coordinates ->
                                headerBottomInRoot = coordinates.positionInRoot().y + coordinates.size.height
                            },
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                Column {
                ChatTopBar(
                    agent = activeAgent,
                    participants = participants,
                    // In a live conversation its face hears the person and speaks.
                    presence = livePresence,
                    stepInHand = stepInHand,
                    workLabel = workLabel,
                    setbacks = setbacks,
                    live = live,
                    compact = tinyVerticalViewport,
                    onOpenMenu = onOpenMenu,
                    saying = { uiState.messages.lastOrNull { it.role == "assistant" }?.content.orEmpty() },
                    onOpenProfile = if (participants.isGroup) {
                        onOpenGroupDetails?.let { open -> { open(uiState.activeConversationId) } }
                    } else {
                        onOpenAgentProfile?.let { open -> { open(activeAgent) } }
                    },
                    stage = liveStage.takeIf { onStage },
                    onOpenActions = if (onOpenContextActions != null) {
                        {
                            dismissKeyboard()
                            onContextActionsChanged(shellActions)
                            onOpenContextActions()
                        }
                    } else {
                        null
                    },
                )
                if (participants.isGroup) com.mobilefork.hermesagent.ui.shell.GroupIsland()
                }
                if (!tinyRuntimeViewport) {
                    ChatReadinessStrip(modifier = Modifier.fillMaxWidth())
                }
                if (uiState.error.isNotBlank()) {
                    StatusBanner(text = uiState.error, isError = true)
                }
                    }
                    ChatWorkIndicator(
                        isSending = uiState.isSending,
                        speaker = activeSpeaker,
                    )
                }
                ChatComposer(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .then(if (aboveTabBar) Modifier.shellAboveBarAndKeyboard(lowerBy = CHAT_COMPOSER_LOWER_BY) else Modifier.imePadding())
                        .padding(bottom = 4.dp)
                        .onGloballyPositioned { coordinates ->
                            composerTopInRoot = coordinates.positionInRoot().y
                            composerBottomInRoot = composerTopInRoot + coordinates.size.height
                        },
                    input = uiState.input,
                    attachments = uiState.attachments,
                    // While the agent works, its progress shows only under its picture, not here too.
                    // Run states such as "Stopped by user" no longer sit above the message box: the reply itself says it.
                    statusText = "",
                    notice = voiceNotice,
                    onNoticeDone = { voiceNotice = null },
                    isSending = uiState.isSending,
                    isListening = uiState.isListening,
                    optionBadges = run {
                        val options by viewModel.options.collectAsState()
                        buildList {
                            if (options.research) add(chatWords.researchTitle)
                            if (options.thinkingLevel > 0) add("${chatWords.thinkingTitle}: ${chatWords.thinkingLevels.getOrElse(options.thinkingLevel) { "" }}")
                        }
                    },
                    onInputChange = viewModel::updateInput,
                    contextOpen = quickMenuOpen || composerActionMenuOpen,
                    onOpenContext = { quickMenuOpen = true },
                    contextMenu = {
                        ChatQuickMenu(
                            expanded = quickMenuOpen,
                            isGroup = participants.isGroup,
                            onDismiss = { quickMenuOpen = false },
                            onCamera = ::startCamera,
                            onPhotos = { imageLauncher.launch(arrayOf("image/*")) },
                            onFiles = { fileLauncher.launch(arrayOf("*/*")) },
                            onOpenSheet = { page ->
                                contextPage = page
                                composerActionMenuOpen = true
                            },
                        )
                    },
                    onRemoveAttachment = viewModel::removeAttachment,
                    onMic = ::startVoiceInput,
                    voice = voiceBar,
                    voiceLevel = { voiceLevel },
                    onVoiceCancel = ::cancelVoiceBar,
                    onVoiceConfirm = { localVoice?.finish() },
                    onVoiceSend = { sendAfterVoice = true; localVoice?.finish() },
                    onLive = live.start,
                    live = live,
                    liveOnStage = onStage,
                    onSend = ::handleSend,
                    onStop = viewModel::stopCurrentTask,
                    mentionCandidates = if (participants.isGroup) participants.members else emptyList(),
                )
            }
        }
    }
    if (composerActionMenuOpen) {
        val skillsViewModel: com.mobilefork.hermesagent.ui.settings.SkillsViewModel = viewModel()
        val skillsState by skillsViewModel.uiState.collectAsState()
        val authState by authViewModel.uiState.collectAsState()
        val globalSettings = remember(composerActionMenuOpen) {
            com.mobilefork.hermesagent.data.AppSettingsStore(context).load()
        }
        LaunchedEffect(Unit) {
            if (!com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) skillsViewModel.refresh()
        }
        val hasSkills = !com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION && activeAgent.usesDeviceTools
        val chatOptions by viewModel.options.collectAsState()
        val invitable = remember(agentsRevision) { AgentStore(context).list() }
        ChatContextSheet(
            state = ChatContextState(
                agent = activeAgent,
                isGroup = participants.isGroup,
                globalProvider = globalSettings.provider,
                globalModel = globalSettings.model,
                skillsActive = if (hasSkills) skillsState.skills.count { it.enabled } else null,
                skillsTotal = skillsState.skills.size,
                connectedCount = authState.options.count { it.signedIn },
                quickActionsEnabled = !uiState.isSending && uiState.input.isBlank() && uiState.attachments.isEmpty(),
                showCommandsTip = !com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION,
                isListening = uiState.isListening,
                conversationId = uiState.activeConversationId,
                research = chatOptions.research,
                workUntilDone = chatOptions.workUntilDone,
                thinkingLevel = chatOptions.thinkingLevel,
                agents = invitable,
                groupMemberIds = participants.members.map { it.id },
                libraryPicks = remember { libraryPicksFor(context) },
            ),
            actions = ChatContextActions(
                onCamera = ::startCamera,
                onPhotos = { imageLauncher.launch(arrayOf("image/*")) },
                onFiles = { fileLauncher.launch(arrayOf("*/*")) },
                onPickFromLibrary = { pick ->
                    attachLibraryPick(context, pick)?.let(viewModel::attachFile)
                },
                onSetResearch = viewModel::setResearch,
                onSetWorkUntilDone = viewModel::setWorkUntilDone,
                onTeachByTalking = { viewModel.sendQuickPrompt(localWords.teachTalkPrompt) },
                onTeachInBrowser = onOpenTeachBrowser,
                onSetThinking = viewModel::setThinkingLevel,
                onInviteAgents = { ids ->
                    if (participants.isGroup) {
                        viewModel.updateGroup(
                            uiState.activeConversationId,
                            participants.groupName,
                            participants.members.map { it.id } + ids,
                            participants.groupAvatarPath,
                        )
                    } else {
                        val everyone = listOf(activeAgent.id) + ids
                        val names = everyone.mapNotNull { id -> if (id == activeAgent.id) activeAgent.name else invitable.firstOrNull { it.id == id }?.name }
                        viewModel.createGroup(names.joinToString(", ").take(48), everyone, "")
                    }
                },
                onPickModel = { provider, model ->
                    if (activeAgent.isMain) {
                        if (onApplyProvider(provider)) onApplyModel(model)
                    } else {
                        viewModel.setAgentModel(activeAgent.id, provider, model)
                    }
                },
                onUseMainModel = if (activeAgent.isMain) null else {
                    { viewModel.setAgentModel(activeAgent.id, "", "") }
                },
                onOpenSkills = { onOpenSettingsPage(com.mobilefork.hermesagent.ui.settings.SettingsPage.Tools) },
                onOpenModels = { onOpenSettingsPage(com.mobilefork.hermesagent.ui.settings.SettingsPage.Models) },
                onOpenConnectors = { onNavigateToSection(AppSection.Accounts) },
                onSignalQuickAction = { action -> viewModel.sendQuickPrompt(action.prompt) },
                onDismiss = {
                    composerActionMenuOpen = false
                },
            ),
            startPage = contextPage,
        )
    }
}

@Composable
private fun ChatTopBar(
    agent: AgentProfile,
    participants: ChatConversationParticipants,
    presence: AgentPresence,
    stepInHand: WorkStepKind?,
    /** The running step in words, for the live line. */
    workLabel: String,
    setbacks: Int,
    live: ChatLive,
    compact: Boolean,
    onOpenMenu: (() -> Unit)?,
    /** The reply being written, for a mouth that goes with its words. */
    saying: () -> String,
    onOpenProfile: (() -> Unit)?,
    onOpenActions: (() -> Unit)?,
    /** Where the picture and its buttons are in a live conversation; the header then only leaves their place free. */
    stage: LiveStageState?,
) {
    if (stage != null) {
        DisposableEffect(Unit) {
            com.mobilefork.hermesagent.island.Island.talkingLive.value = true
            onDispose { com.mobilefork.hermesagent.island.Island.talkingLive.value = false }
        }
        Spacer(Modifier.fillMaxWidth().padding(top = 8.dp).height(stage.header))
        return
    }
    val shell = LocalShellStrings.current
    val voice = rememberLiveVoice(live)
    val swipeToOpen = LocalDensity.current.run { 56.dp.toPx() }
    val liveState = live.state
    // While live the picture grows; it is who the person is talking to.
    val growth by animateFloatAsState(
        targetValue = if (liveState != null) (if (compact) 1.4f else 1.8f) else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "liveAvatar",
    )
    val speakingLive = liveState?.phase == com.mobilefork.hermesagent.ui.calls.CallPhase.Speaking
    val onPicture = if (speakingLive) live::interrupt else onOpenProfile
    DisposableEffect(liveState != null) {
        com.mobilefork.hermesagent.island.Island.talkingLive.value = liveState != null
        onDispose { com.mobilefork.hermesagent.island.Island.talkingLive.value = false }
    }
    val pictureSize = if (compact) 36.dp else if (participants.isGroup) 44.dp else 56.dp
    // The buttons beside the picture stand level with its middle, and stay there while it grows.
    val buttonDrop = ((pictureSize - 44.dp) / 2).coerceAtLeast(0.dp)
    val island = com.mobilefork.hermesagent.ui.shell.LocalTopIsland.current
    SideEffect { island?.group = participants.isGroup }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .then(
                if (onOpenMenu == null) Modifier else Modifier.pointerInput(onOpenMenu) {
                    // A drag to the right along the header opens the side menu, as in the Brain project.
                    var dragged = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = 0f },
                        onDragEnd = { if (dragged > swipeToOpen) onOpenMenu() },
                    ) { _, amount -> dragged += amount }
                },
            )
            .testTag("HermesChatTopBar"),
    ) {
        if (onOpenMenu != null) {
            ShellRoundButton(
                iconRes = R.drawable.ic_ui_menu,
                contentDescription = shell.extra.openMenu,
                onClick = onOpenMenu,
                modifier = Modifier.align(Alignment.TopStart).padding(top = buttonDrop),
                testTag = "HermesChatMenuButton",
            )
        }
        // Drawn before the picture, which lies over its edge.
        if (!participants.isGroup) {
            com.mobilefork.hermesagent.ui.shell.ChatIsland(pictureSize * growth, agent.name, onOwn = onPicture, modifier = Modifier.align(Alignment.TopCenter))
        }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .clip(RoundedCornerShape(16.dp))
                .then(
                    if (onPicture != null) {
                        Modifier
                            .clickable(
                                onClickLabel = if (speakingLive) LocalCallStrings.current.liveInterrupt else shell.agentProfile,
                                onClick = onPicture,
                            )
                            .testTag("HermesChatAgentPicture")
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (participants.isGroup) {
                if (!compact) {
                    GroupAvatar(members = participants.members, avatarPath = participants.groupAvatarPath, size = pictureSize * growth)
                }
                Text(
                    text = participants.groupName,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                // One agent: only its living picture, no name line, so the page below starts higher.
                Box {
                    AnimatedAgentAvatar(
                        agent = agent,
                        presence = presence,
                        size = pictureSize * growth,
                        modifier = Modifier
                            .graphicsLayer {
                                // A little larger with every word, the person's or its own.
                                scaleX = 1f + 0.05f * voice.floatValue
                                scaleY = scaleX
                            }
                            .semantics { contentDescription = agent.name; heading() },
                        task = stepInHand?.task() ?: AgentTask.General,
                        setbacks = setbacks,
                        listening = { if (live.state?.phase == com.mobilefork.hermesagent.ui.calls.CallPhase.Listening) voice.floatValue else 0f },
                        saying = saying,
                    )
                    TaskBadge(
                        // Where the island says it in words, no sign is needed.
                        kind = stepInHand.takeIf { presence == AgentPresence.Working && !compact && island?.news?.own != true },
                        size = if (liveState != null) 28.dp else 20.dp,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
            if (participants.isGroup && !compact) {
                Text(
                    text = shell.groupMemberCount(participants.members.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalHermesGlassTokens.current.mutedText,
                )
            }
            if (liveState != null) LiveStatusLine(liveState, workLabel)
        }
        if (onOpenActions != null) {
            ShellRoundButton(
                iconRes = R.drawable.ic_ui_more_horiz,
                contentDescription = shell.more,
                onClick = onOpenActions,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = buttonDrop),
                testTag = "HermesChatPageActions",
            )
        }
    }
}

/** What the agent has in hand, as a small sign by its picture: it changes as the steps do. */
@Composable
private fun TaskBadge(kind: WorkStepKind?, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = kind,
        modifier = modifier,
        transitionSpec = { (scaleIn(tween(220), initialScale = 0.5f) + fadeIn(tween(160))) togetherWith (scaleOut(tween(160), targetScale = 0.6f) + fadeOut(tween(120))) },
        contentAlignment = Alignment.Center,
        label = "taskBadge",
    ) { shown ->
        if (shown != null) {
            Box(
                modifier = Modifier.size(size).background(MaterialTheme.colorScheme.primary, CircleShape).testTag("HermesTaskBadge"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(shown.icon(), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(size * 0.62f))
            }
        }
    }
}

/**
 * The empty chat's greeting, at the top left: a short greeting for the hour in small type, the name from
 * the profile larger beneath it, then a short question in small type.
 */
@Composable
private fun EmptyChatHint(
    modifier: Modifier = Modifier,
    body: String? = null,
) {
    val words = LocalChatStrings.current
    val strings = LocalHermesStrings.current
    val context = LocalContext.current
    val name = remember { com.mobilefork.hermesagent.data.OnboardingStore(context).answers().userName.trim() }
    val seed = remember { (System.currentTimeMillis() / 3_600_000L).toInt() }
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val greeting = remember(words) { words.greetingFor(hour, seed) }
    val question = body ?: if (com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) {
        strings.playEditionSummary()
    } else {
        words.questions[Math.floorMod(seed / 3, words.questions.size)]
    }
    val muted = LocalHermesGlassTokens.current.mutedText
    Column(
        modifier = modifier
            .padding(horizontal = 4.dp)
            .testTag("HermesEmptyChat"),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Top),
    ) {
        Spacer(Modifier.height(28.dp))
        // With a name, the greeting is the quiet line above it; without one, the greeting is the headline.
        Text(
            text = greeting,
            modifier = Modifier.testTag("HermesGreeting"),
            style = if (name.isNotBlank()) MaterialTheme.typography.titleMedium else MaterialTheme.typography.displaySmall,
            color = if (name.isNotBlank()) muted else MaterialTheme.colorScheme.onBackground,
        )
        if (name.isNotBlank()) {
            Text(
                text = name,
                modifier = Modifier.testTag("HermesGreetingName"),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = question,
            modifier = Modifier.padding(top = 6.dp).testTag("HermesGreetingQuestion"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
            color = muted,
        )
    }
}

private const val CHAT_TIME_SEPARATOR_GAP_MS = 15 * 60_000L

private val CHAT_COMPOSER_FALLBACK_CLEARANCE = 160.dp

/**
 * How far the message box sits below the tab bar's clearance. The bar has no backing any more, only
 * its buttons, so the box comes down to rest a thumb's breadth above the selected button's circle.
 */
internal val CHAT_COMPOSER_LOWER_BY = 14.dp

/** How thick the message box is with one line in it; the recording bar and the Marketplace's search are the same. */
internal val CHAT_COMPOSER_HEIGHT = 56.dp
private const val CHAT_FADE_STOPS = 48
private const val CHAT_FADE_TOP_BELOW_HEADER_DP = 40f
private const val CHAT_FADE_TOP_ABOVE_HEADER_DP = 18f
private const val CHAT_FADE_TOP_CURVE = 1.6f
private const val CHAT_FADE_BOTTOM_ABOVE_COMPOSER_DP = 24f
private const val CHAT_FADE_BOTTOM_BELOW_COMPOSER_DP = 4f
private const val CHAT_FADE_BOTTOM_CURVE = 2.4f

internal fun shouldShowChatTimeSeparator(previousEpochMs: Long?, currentEpochMs: Long): Boolean =
    previousEpochMs == null || currentEpochMs - previousEpochMs >= CHAT_TIME_SEPARATOR_GAP_MS

@Composable
private fun ChatTimeSeparator(epochMs: Long) {
    val shell = LocalShellStrings.current
    val label = remember(epochMs, shell.today) {
        if (DateUtils.isToday(epochMs)) {
            "${shell.today} ${DateFormat.format("HH:mm", epochMs)}"
        } else {
            DateFormat.format("d MMM HH:mm", epochMs).toString()
        }
    }
    Text(
        text = label,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 12.dp),
        style = MaterialTheme.typography.labelMedium,
        color = LocalHermesGlassTokens.current.mutedText,
        textAlign = TextAlign.Center,
    )
}

/**
 * One message. The person's words stand in a bubble at the end of the line, with what came along above them. A
 * reply stands straight on the page, as wide as the page, so a table, a picture or a card in it is the only frame there.
 */
@Composable
private fun ChatBubble(
    message: ChatUiMessage,
    groupSender: AgentProfile? = null,
    keywordHighlightingEnabled: Boolean,
    onSendPrompt: (String) -> Unit,
    actions: MessageActions,
    /** The steps that led to this reply, for its work line; null when there were none. */
    workTrail: WorkTrail? = null,
    /** The newest reply, and it is finished: what is done most with one stands under it. */
    latest: Boolean = false,
) {
    val isUser = message.role == "user"
    // A reply that was empty when it first showed is being written now, so its words come in one after
    // another; one from history is simply there.
    val arriving = remember(message.id) { !isUser && message.content.isBlank() }
    val segments = remember(message.content, isUser) {
        if (isUser) listOf(RichSegment.Text(message.content)) else parseRichSegments(message.content)
    }
    val lastTextIndex = segments.indexOfLast { it is RichSegment.Text }
    val glass = LocalHermesGlassTokens.current
    val shell = LocalShellStrings.current
    val contentColor = MaterialTheme.colorScheme.onSurface
    var actionsOpen by rememberSaveable(message.id) { mutableStateOf(false) }
    // The menu opens where the person touched, not at the top or bottom of a long reply.
    var anchorInWindow by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var touchInWindow by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var anchorHeightPx by remember { mutableStateOf(0) }
    val menuDensity = LocalDensity.current
    fun openActions(at: androidx.compose.ui.geometry.Offset) {
        touchInWindow = at
        actionsOpen = true
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val widest = when {
            maxWidth >= 760.dp -> 640.dp
            isUser -> maxWidth * 0.84f
            else -> maxWidth
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        ) {
            if (groupSender != null) AgentAvatar(agent = groupSender, size = 30.dp, modifier = Modifier.padding(start = 4.dp, end = 6.dp, top = 2.dp))
            Box(
                modifier = Modifier.widthIn(max = widest).onGloballyPositioned {
                    anchorInWindow = it.positionInWindow()
                    anchorHeightPx = it.size.height
                },
            ) {
                Column(
                    modifier = if (isUser) Modifier else Modifier.padding(top = 4.dp, bottom = 8.dp),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(if (isUser) 6.dp else 12.dp),
                ) {
                    if (groupSender != null) Text(groupSender.name, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, color = contentColor)
                    if (workTrail != null && message.content.isNotBlank()) {
                        // Once the reply has words, the work that led to it sits above them as one quiet line.
                        WorkTrailLine(trail = workTrail)
                    }
                    if (isUser) AttachmentPreviewColumn(message.attachments, contentColor, Alignment.End) { openActions(anchorInWindow) }
                    segments.forEachIndexed { index, segment ->
                        when (segment) {
                            is RichSegment.Block -> RichBlockCard(
                                block = segment,
                                onSendPrompt = onSendPrompt,
                                onOpenActions = { actionsOpen = true },
                                modifier = Modifier,
                            )
                            is RichSegment.Images -> RichImageGroup(images = segment.images, modifier = Modifier)
                            is RichSegment.Table -> RichTableCard(table = segment, modifier = Modifier)
                            is RichSegment.Text -> if (isUser) {
                                if (segment.text.isNotBlank() || message.attachments.isEmpty()) {
                                    MessageText(
                                        onTap = ::openActions,
                                        modifier = Modifier.clip(RoundedCornerShape(22.dp)).background(glass.bubbleUser).padding(horizontal = 16.dp, vertical = 11.dp),
                                    ) {
                                        HighlightedMessageText(segment.text.ifBlank { "…" }, contentColor, keywordHighlightingEnabled)
                                    }
                                }
                            } else {
                                MessageText(
                                    onTap = ::openActions,
                                    modifier = Modifier.fillMaxWidth().animateContentSize(tween(durationMillis = 140)).padding(horizontal = 4.dp),
                                ) {
                                    if (segment.text.isBlank()) {
                                        // The reply has not started: three dots wave, as when someone is typing,
                                        // followed by the step the agent is on.
                                        if (workTrail != null) WorkTrailLine(trail = workTrail, modifier = Modifier.offset(x = (-4).dp)) else TypingDots(modifier = Modifier.padding(vertical = 6.dp))
                                    } else {
                                        val written = message.role == "assistant"
                                        val parts = remember(segment.text, written) { if (written) replyParts(segment.text) else listOf(ReplyPart.Words(segment.text)) }
                                        parts.forEach { part ->
                                            when (part) {
                                                is ReplyPart.Words -> HighlightedMessageText(part.text, contentColor, keywordHighlightingEnabled, assistantText = written, arriving = arriving)
                                                is ReplyPart.Code -> ReplyCode(part)
                                            }
                                        }
                                    }
                                    if (index == lastTextIndex) {
                                        AttachmentPreviewColumn(message.attachments, contentColor, Alignment.Start) { actionsOpen = true }
                                        if (hasToolActivity(message.content)) CompactActivityRow(content = message.content, contentColor = contentColor)
                                    }
                                }
                            }
                        }
                    }
                    if (message.reaction.isNotBlank()) {
                        // What the other side reacted with.
                        Text(message.reaction, Modifier.padding(horizontal = 4.dp).testTag("HermesMessageReaction"), style = MaterialTheme.typography.titleMedium)
                    }
                    AnimatedVisibility(visible = latest, enter = fadeIn(tween(260, delayMillis = 120)) + expandVertically(tween(260, easing = HermesEasing)), exit = fadeOut(tween(90)) + shrinkVertically(tween(180))) {
                        ReplyActions(actions, onMore = ::openActions)
                    }
                }
                ChatMessageActionMenu(
                    message = message,
                    expanded = actionsOpen,
                    onDismiss = { actionsOpen = false },
                    actions = actions,
                    offset = with(menuDensity) {
                        val y = (touchInWindow.y - anchorInWindow.y).coerceIn(0f, anchorHeightPx.toFloat())
                        androidx.compose.ui.unit.DpOffset(
                            (touchInWindow.x - anchorInWindow.x).coerceAtLeast(0f).toDp(),
                            // DropdownMenu places itself below the anchor's bottom edge, so measure from there.
                            (y - anchorHeightPx).toDp(),
                        )
                    },
                )
            }
        }
    }
}

/** The words of a message: a tap opens what can be done with it, there; a long press stays text selection. */
@Composable
private fun MessageText(onTap: (androidx.compose.ui.geometry.Offset) -> Unit, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val label = LocalShellStrings.current.messageActions
    val tap by rememberUpdatedState(onTap)
    var place by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Column(
        modifier = Modifier
            .onGloballyPositioned { place = it.positionInWindow() }
            .pointerInput(Unit) { detectTapGestures(onTap = { tap(place + it) }) }
            .semantics { onClick(label = label) { tap(place); true } }
            .testTag("HermesMessageActionsButton")
            .then(modifier),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** What is done most with a reply, as bare icons in line with its words; the last one opens all the rest. */
@Composable
private fun ReplyActions(actions: MessageActions, onMore: (androidx.compose.ui.geometry.Offset) -> Unit) {
    val shell = LocalShellStrings.current
    var more by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // The first icon, not the room around it, stands where the words start.
    Row(Modifier.offset(x = (-7).dp).testTag("HermesReplyActions")) {
        CopyAction("HermesReplyCopy", actions.copy)
        actions.speak?.let { ReplyAction(R.drawable.ic_action_speaker, shell.speakReply, "HermesReplySpeak", onClick = it) }
        actions.regenerate?.let { ReplyAction(R.drawable.ic_action_refresh, LocalConversationStrings.current.regenerate, "HermesReplyRegenerate", onClick = it) }
        ReplyAction(R.drawable.ic_ui_more_horiz, shell.more, "HermesReplyMore", Modifier.onGloballyPositioned { more = it.positionInWindow() }) { onMore(more) }
    }
}

/** What can be done with one message. A null action is not offered for it. */
private class MessageActions(
    val copy: () -> Unit,
    val edit: (() -> Unit)? = null,
    val regenerate: (() -> Unit)? = null,
    val resend: (() -> Unit)? = null,
    val branch: (() -> Unit)? = null,
    val sources: (() -> Unit)? = null,
    val speak: (() -> Unit)? = null,
    val saveToLibrary: (() -> Unit)? = null,
    val share: (() -> Unit)? = null,
    val react: ((String) -> Unit)? = null,
)

@Composable
private fun ChatMessageActionMenu(
    message: ChatUiMessage,
    expanded: Boolean,
    onDismiss: () -> Unit,
    actions: MessageActions,
    offset: androidx.compose.ui.unit.DpOffset = androidx.compose.ui.unit.DpOffset.Zero,
) {
    val shell = LocalShellStrings.current
    val words = LocalConversationStrings.current
    var reportOpen by remember(message.id) { mutableStateOf(false) }
    if (reportOpen) AiContentReportDialog(message.content) { reportOpen = false }
    fun choose(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, offset = offset) {
        actions.react?.let { react ->
            // One row of emoji above the actions; choosing the one already chosen takes it back.
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).testTag("HermesReactionRow"),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                REACTION_CHOICES.forEach { emoji ->
                    val chosen = emoji == message.reaction
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (chosen) LocalHermesGlassTokens.current.accentContainer else Color.Transparent)
                            .clickable(onClick = choose { react(emoji) })
                            .semantics { contentDescription = emoji }
                            .testTag("HermesReaction-$emoji"),
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
                }
            }
        }
        MenuRow(shell.copyMessage, R.drawable.ic_agent_copy, "MessageCopy", onClick = choose(actions.copy))
        actions.edit?.let { MenuRow(words.edit, R.drawable.ic_ui_edit, "MessageEdit", onClick = choose(it)) }
        actions.regenerate?.let { MenuRow(words.regenerate, R.drawable.ic_action_refresh, "MessageRegenerate", onClick = choose(it)) }
        actions.resend?.let { MenuRow(shell.resendMessage, R.drawable.ic_action_refresh, "MessageResend", onClick = choose(it)) }
        MenuDivider()
        actions.branch?.let { MenuRow(words.branch, R.drawable.ic_menu_branch, "MessageBranch", onClick = choose(it)) }
        actions.sources?.let { MenuRow(words.sources, R.drawable.ic_set_globe, "MessageSources", onClick = choose(it)) }
        actions.speak?.let { MenuRow(shell.speakReply, R.drawable.ic_action_speaker, "MessageSpeak", onClick = choose(it)) }
        actions.saveToLibrary?.let { MenuRow(words.saveToLibrary, R.drawable.ic_tab_library, "MessageSaveToLibrary", onClick = choose(it)) }
        actions.share?.let { MenuRow(words.share, R.drawable.ic_agent_share, "MessageShare", onClick = choose(it)) }
        if (message.role != "user" && message.content.isNotBlank()) {
            MenuDivider()
            MenuRow(shell.reportContent, R.drawable.ic_menu_flag, "AiReportAction", onClick = choose { reportOpen = true })
        }
    }
}

@Composable
internal fun QuietMetaText(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color.copy(alpha = 0.64f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun HighlightedMessageText(
    text: String,
    color: androidx.compose.ui.graphics.Color,
    keywordHighlightingEnabled: Boolean,
    assistantText: Boolean = false,
    arriving: Boolean = false,
) {
    val strings = LocalHermesStrings.current
    // A reply's headings, lists and bold are drawn; what the person typed is shown as typed.
    val context = LocalContext.current
    val linkInk = chosenInk()
    val styled = remember(text, strings.language, assistantText, linkInk) {
        if (assistantText) {
            chatReplyAnnotated(assistantDisplayText(text), strings) { address ->
                LinkAnnotation.Url(address, TextLinkStyles(SpanStyle(color = linkInk))) { openPage(context, address) }
            }
        } else {
            androidx.compose.ui.text.AnnotatedString(sanitizeChatDisplayText(text, strings))
        }
    }
    val displayText = styled.text
    val shown = rememberRevealedChars(displayText.length, arriving)
    // While text is arriving, skipping keyword highlights keeps each frame cheap; they land when it settles.
    if (!keywordHighlightingEnabled || text.isBlank() || shown < displayText.length + REVEAL_SOFT_CHARS) {
        SelectionContainer {
            Text(
                text = softlyRevealed(styled, shown, color),
                color = color,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        return
    }
    val pattern = remember {
        Regex(
            pattern = """(?i)(/help|/history|/provider|/signin|camera|file attachment|image upload|voice input|native app commands?|skills?|tool calls?|agent actions?)""",
        )
    }
    val highlighted = buildAnnotatedString {
        append(styled)
        pattern.findAll(displayText).forEach { match ->
            addStyle(
                SpanStyle(
                    color = MaterialTheme.colorScheme.primary,
                    background = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    fontWeight = FontWeight.SemiBold,
                ),
                match.range.first,
                match.range.last + 1,
            )
        }
    }
    SelectionContainer {
        Text(text = highlighted, color = color, style = MaterialTheme.typography.bodyLarge)
    }
}

private val TRAILING_MENTION = Regex("""(?:^|\s)@([\p{L}\p{N}_ -]*)$""")

/** What follows a just-typed @ at the end of the text, or null when the person isn't typing one. */
internal fun trailingMentionQuery(input: String): String? =
    TRAILING_MENTION.find(input)?.groupValues?.get(1)

internal fun withCompletedMention(input: String, name: String): String {
    val match = TRAILING_MENTION.find(input) ?: return input
    val at = input.lastIndexOf('@', input.lastIndex)
    return if (at < match.range.first) input else input.substring(0, at) + "@" + name + " "
}

/** Tail needed for the anchor to reach the top of the clear area, or null while the anchor is off screen. */
internal fun chatAnchorTailPx(info: LazyListLayoutInfo, anchorKey: String): Int? {
    val anchor = info.visibleItemsInfo.firstOrNull { it.key == anchorKey } ?: return null
    val lastContent = info.visibleItemsInfo.lastOrNull { it.key != CHAT_BOTTOM_ANCHOR_KEY } ?: return null
    val contentHeight = lastContent.offset + lastContent.size - anchor.offset
    val clearHeight = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding
    return (clearHeight - contentHeight).coerceAtLeast(0)
}

/** How far the newest line sits below the visible part of the transcript. */
internal fun chatReplyOverflowPx(info: LazyListLayoutInfo): Float {
    val lastContent = info.visibleItemsInfo.lastOrNull { it.key != CHAT_BOTTOM_ANCHOR_KEY } ?: return 0f
    if (lastContent.index < info.totalItemsCount - 2) return info.viewportSize.height / 4f
    return (lastContent.offset + lastContent.size - (info.viewportEndOffset - info.afterContentPadding)).toFloat()
}

private fun smoothStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * How visible the transcript is at height [y]. Fully clear in the reading area; from just below the
 * header up, and from just above the composer down, it thins out along one smooth curve and is gone
 * before the tab bar: nothing shows between its buttons.
 */
internal fun chatEdgeAlpha(
    y: Float,
    headerBottom: Float,
    composerTop: Float,
    composerBottom: Float,
    density: Float,
): Float {
    val topClear = headerBottom + CHAT_FADE_TOP_BELOW_HEADER_DP * density
    val topGone = (headerBottom - CHAT_FADE_TOP_ABOVE_HEADER_DP * density).coerceAtLeast(0f)
    val top = smoothStep((y - topGone) / (topClear - topGone).coerceAtLeast(1f)).pow(CHAT_FADE_TOP_CURVE)
    val bottomClear = composerTop - CHAT_FADE_BOTTOM_ABOVE_COMPOSER_DP * density
    val bottomGone = composerBottom + CHAT_FADE_BOTTOM_BELOW_COMPOSER_DP * density
    val bottom = smoothStep((bottomGone - y) / (bottomGone - bottomClear).coerceAtLeast(1f)).pow(CHAT_FADE_BOTTOM_CURVE)
    return minOf(top, bottom)
}

/**
 * The veil over the transcript: at each height, the page's own canvas colour, as opaque as the text
 * should be faint there. It paints the theme's colours over the text instead of cutting the text out
 * of a separate layer, which showed black wherever that layer stayed opaque.
 */
internal fun chatEdgeVeilStops(
    height: Float,
    headerBottom: Float,
    composerTop: Float,
    composerBottom: Float,
    density: Float,
): List<Pair<Float, Float>> = List(CHAT_FADE_STOPS + 1) { index ->
    val at = index / CHAT_FADE_STOPS.toFloat()
    at to 1f - chatEdgeAlpha(at * height, headerBottom, composerTop, composerBottom, density)
}

/** Only redrawn when a bar moves, not when text scrolls under it. */
@Composable
private fun Modifier.chatEdgeFade(
    headerBottom: () -> Float,
    composerTop: () -> Float,
    composerBottom: () -> Float,
): Modifier = canvasVeil(over = true) {
    val height = size.height.coerceAtLeast(1f)
    chatEdgeVeilStops(
        height = height,
        headerBottom = headerBottom(),
        composerTop = composerTop().takeIf { it > 0f } ?: height,
        composerBottom = composerBottom().takeIf { it > 0f } ?: height,
        density = density,
    )
}

private fun messageClipboardText(message: ChatUiMessage, attachmentFallback: String): String {
    val attachmentText = message.attachments
        .joinToString(separator = "\n") { attachment ->
            attachment.displayName.ifBlank { attachment.mimeType }.ifBlank { attachmentFallback }
        }
    return listOf(message.content, attachmentText)
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .joinToString(separator = "\n")
}

internal fun copyTextToClipboard(context: Context, label: String, text: String) {
    if (text.isBlank()) {
        return
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

internal fun sanitizeChatDisplayText(
    text: String,
    strings: com.mobilefork.hermesagent.ui.i18n.HermesStrings? = null,
    /** Keeps bold as [CHAT_BOLD_START]/[CHAT_BOLD_END] marks for [chatReplyAnnotated] to draw. */
    keepBold: Boolean = false,
): String {
    if (text.isBlank()) return text
    val normalized = formatXmlToolCallsForDisplay(text.replace("\r\n", "\n"), strings)
    val cleanedLines = mutableListOf<String>()
    var insideCodeFence = false
    normalized.lines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            insideCodeFence = !insideCodeFence
            return@forEach
        }
        if (insideCodeFence) {
            cleanedLines.add(line)
            return@forEach
        }
        expandCollapsedMarkdownRows(line).forEach { expandedLine ->
            val markdownTableCells = markdownTableCells(expandedLine, keepBold)
            if (markdownTableCells.isNotEmpty()) {
                if (markdownTableCells.all(::isMarkdownTableSeparatorCell)) {
                    return@forEach
                }
                cleanedLines.add(markdownTableCells.joinToString("  "))
            } else {
                cleanedLines.add(cleanMarkdownInlineMarkers(expandedLine, keepBold))
            }
        }
    }
    return cleanedLines.joinToString("\n").trimEnd()
}

internal fun formatXmlToolCallsForDisplay(
    text: String,
    strings: com.mobilefork.hermesagent.ui.i18n.HermesStrings? = null,
): String {
    if ('<' !in text || '>' !in text) {
        return text
    }
    return formatNamedXmlToolCalls(
        XML_TOOL_CALL_BLOCK_REGEX.replace(text) { match ->
            val attributes = match.value.substringBefore(">")
            val body = match.groups[1]?.value.orEmpty().trim()
            val name = XML_TOOL_NAME_ATTRIBUTE_REGEX.find(attributes)
                ?.groupValues
                ?.getOrNull(1)
                ?.trim()
                ?.ifBlank { null }
                ?: XML_TOOL_JSON_NAME_REGEX.find(body)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.trim()
                    ?.ifBlank { null }
                ?: "tool"
            xmlToolCallDisplayBlock(name = name, arguments = body, strings = strings)
        },
        strings = strings,
    )
}

internal fun shouldShowComposerStatus(tinyRuntimeViewport: Boolean, imeVisible: Boolean): Boolean {
    return !tinyRuntimeViewport && !imeVisible
}

internal fun formatGenerationElapsed(elapsedSeconds: Long): String {
    val safeSeconds = elapsedSeconds.coerceAtLeast(0L)
    val minutes = safeSeconds / 60L
    val seconds = safeSeconds % 60L
    return if (minutes == 0L) {
        "${seconds}s"
    } else {
        "${minutes}m ${seconds.toString().padStart(2, '0')}s"
    }
}

private fun formatNamedXmlToolCalls(
    text: String,
    strings: com.mobilefork.hermesagent.ui.i18n.HermesStrings?,
): String {
    return XML_NAMED_TOOL_CALL_BLOCK_REGEX.replace(text) { match ->
        val name = match.groups[1]?.value.orEmpty().trim().ifBlank { "tool" }
        val body = match.groups[2]?.value.orEmpty().trim()
        xmlToolCallDisplayBlock(name = name, arguments = body, strings = strings)
    }
}

private fun xmlToolCallDisplayBlock(
    name: String,
    arguments: String,
    strings: com.mobilefork.hermesagent.ui.i18n.HermesStrings?,
): String {
    val cleanedName = name.trim().ifBlank { "tool" }
    val cleanedArguments = arguments.trim()
    val toolCallLabel = strings?.toolCallLabel() ?: "Tool call"
    val argumentsLabel = strings?.argumentsLabel() ?: "Arguments"
    return if (cleanedArguments.isBlank()) {
        "$toolCallLabel: $cleanedName"
    } else {
        "$toolCallLabel: $cleanedName\n$argumentsLabel: $cleanedArguments"
    }
}

private val XML_TOOL_CALL_BLOCK_REGEX = Regex(
    pattern = """(?is)<tool_call(?:\s+[^>]*)?>(.*?)</tool_call>""",
)

private val XML_NAMED_TOOL_CALL_BLOCK_REGEX = Regex(
    pattern = """(?is)<(terminal_tool|mcp_send_terminal_input|linux_sandbox_tool|mcp_run_in_proot|file_write_tool|android_device_diagnostics_tool|android_automation_tool|android_ui_tool|hy_memory_tool|hymemory_tool|hindsight_memory_tool|memory_tool|memory_search|memory_add|memory_delete|memory_list)(?:\s+[^>]*)?>(.*?)</\1>""",
)

private val XML_TOOL_NAME_ATTRIBUTE_REGEX = Regex(
    pattern = """(?i)\b(?:name|tool|function)=["']([^"']+)["']""",
)

private val XML_TOOL_JSON_NAME_REGEX = Regex(
    pattern = """["](?:name|tool|function)["]\s*:\s*["]([^"]+)["]""",
)

private fun expandCollapsedMarkdownRows(line: String): List<String> {
    if (line.count { it == '|' } < 2) {
        return listOf(line)
    }
    return line
        .replace(Regex("""\s*\|\|\s*"""), "\n| ")
        .lines()
}

private fun markdownTableCells(line: String, keepBold: Boolean = false): List<String> {
    val cleaned = cleanMarkdownInlineMarkers(line.trim(), keepBold)
    if (cleaned.count { it == '|' } < 2) {
        return emptyList()
    }
    return cleaned.trim('|')
        .split('|')
        .map { it.trim() }
        .filter { it.isNotBlank() }
}

private fun cleanMarkdownInlineMarkers(text: String, keepBold: Boolean = false): String {
    val bold = if (keepBold) "$CHAT_BOLD_START$1$CHAT_BOLD_END" else "$1"
    val code = if (keepBold) "$CHAT_CODE_START$1$CHAT_BOLD_END" else "$1"
    return text
        .replace(Regex("""\\\(([^\\\n]+)\\\)"""), "$1")
        .replace(Regex("""\\\[([^\\\n]+)\\\]"""), "$1")
        .replace(Regex("""\$\$([^$\n]+)\$\$"""), "$1")
        .replace(Regex("""(?<!\w)\$([^$\n]+)\$(?!\w)"""), "$1")
        .replace(Regex("""\*\*([^*\n]+)\*\*"""), bold)
        .replace(Regex("""__([^_\n]+)__"""), bold)
        .replace(Regex("""(?<!\*)\*([^*\n]+)\*(?!\*)"""), "$1")
        .replace(Regex("""`([^`\n]+)`"""), code)
}

private fun isMarkdownTableSeparatorCell(cell: String): Boolean {
    return cell.replace(" ", "").matches(Regex(""":?-{3,}:?"""))
}

/** The app's message box, the same on the chat page, in a project and in the library. */
@Composable
internal fun ChatComposer(
    modifier: Modifier = Modifier,
    input: String,
    attachments: List<ChatAttachment> = emptyList(),
    statusText: String = "",
    notice: VoiceNotice? = null,
    onNoticeDone: () -> Unit = {},
    isSending: Boolean = false,
    isListening: Boolean = false,
    onInputChange: (String) -> Unit,
    contextOpen: Boolean = false,
    onOpenContext: () -> Unit,
    /** A menu that opens at the plus button. */
    contextMenu: @Composable () -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onMic: () -> Unit,
    voice: VoiceBarUi? = null,
    voiceLevel: () -> Float = { 0f },
    onVoiceCancel: () -> Unit = {},
    onVoiceConfirm: () -> Unit = {},
    onVoiceSend: () -> Unit = {},
    onLive: () -> Unit = {},
    /** The live conversation going on in the chat: its buttons and its light belong to the message box. */
    live: ChatLive? = null,
    /** The microphone and hanging up are beside the agent's picture, so the message box does not repeat them. */
    liveOnStage: Boolean = false,
    onSend: () -> Unit,
    onStop: () -> Unit = {},
    mentionCandidates: List<AgentProfile> = emptyList(),
    optionBadges: List<String> = emptyList(),
) {
    val strings = LocalHermesStrings.current
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    val canSend = !isSending && (input.isNotBlank() || attachments.isNotEmpty())
    Column(
        modifier = modifier.testTag("HermesChatComposerFrame"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (optionBadges.isNotEmpty()) {
            // What is switched on for the next message, so Research or Thinking is never on unseen.
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(start = 4.dp).testTag("HermesChatOptionBadges")) {
                optionBadges.forEach { Text(it, style = MaterialTheme.typography.labelMedium, color = chosenInk()) }
            }
        }
        if (notice != null) VoiceNoticeCard(notice, onNoticeDone)
        if (statusText.isNotBlank()) {
            Box(Modifier.padding(start = 4.dp)) { QuietMetaText(text = strings.chatStatusText(statusText), color = MaterialTheme.colorScheme.onSurface) }
        }
        if (attachments.isNotEmpty()) AttachmentTray(attachments, onRemoveAttachment)
        val mentionQuery = remember(input) { trailingMentionQuery(input) }
        val mentionMatches = remember(mentionQuery, mentionCandidates) {
            mentionQuery?.let { query ->
                mentionCandidates.filter { it.name.startsWith(query, ignoreCase = true) }
            }.orEmpty()
        }
        if (mentionMatches.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("HermesMentionSuggestions"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                mentionMatches.forEach { agent ->
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(glass.tabSelected)
                            .clickable { onInputChange(withCompletedMention(input, agent.name)) }
                            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
                            .testTag("HermesMention-${agent.id}"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AgentAvatar(agent = agent, size = 26.dp)
                        Text(agent.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
        val pillShape = RoundedCornerShape(CHAT_COMPOSER_HEIGHT / 2)
        // A dark theme's surface colour is itself translucent, so it is flattened onto the canvas first.
        val composerFill = MaterialTheme.colorScheme.surface.compositeOver(glass.canvasDeep)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CHAT_COMPOSER_HEIGHT)
                .liveGlow(live, pillShape)
                // Solid, with the glass's rim and shadow: text passing behind must not show through.
                .hermesGlass(
                    shape = pillShape,
                    fillTop = composerFill,
                    fillBottom = composerFill,
                    rimTop = glass.glassRimTop,
                    rimBottom = glass.glassRimBottom,
                    shadowColor = glass.softShadow,
                    shadowRadius = 20.dp,
                )
                // Inside the glass: it clips to its bounds, which cut the shadow into square corners.
                .animateContentSize(),
        ) {
            if (voice != null) {
                VoiceBarContent(
                    ui = voice,
                    level = voiceLevel,
                    cancelLabel = shell.cancel,
                    confirmLabel = LocalCallStrings.current.voiceConfirm,
                    sendLabel = shell.send,
                    onCancel = onVoiceCancel,
                    onConfirm = onVoiceConfirm,
                    onSend = onVoiceSend,
                )
            } else Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("HermesChatComposerRow"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    IconButton(
                        onClick = onOpenContext,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("HermesChatMoreInputActionsButton"),
                    ) {
                        val turn by animateFloatAsState(if (contextOpen) 45f else 0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "plus")
                        Icon(
                            painter = painterResource(id = R.drawable.ic_ui_plus),
                            contentDescription = shell.addAttachment,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .size(24.dp)
                                .rotate(turn),
                        )
                    }
                    contextMenu()
                }
                BasicTextField(
                    value = input,
                    onValueChange = onInputChange,
                    enabled = !isSending,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 24.dp, max = 112.dp)
                        .testTag("HermesChatInput"),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (canSend) {
                                onSend()
                            }
                        },
                    ),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            val liveState = live?.state
                            if (input.isEmpty() && liveState != null) {
                                LiveFieldHint(liveState, idleHint = shell.messageHint)
                            } else if (input.isEmpty()) {
                                Text(
                                    text = shell.messageHint,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = glass.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                val liveNow = live?.state
                val moment = when {
                    liveNow != null -> ComposerMoment.Live
                    isSending -> ComposerMoment.Working
                    canSend -> ComposerMoment.Written
                    else -> ComposerMoment.Empty
                }
                // With words already in the field the microphone stays, so more can be dictated after them.
                if (moment == ComposerMoment.Written || moment == ComposerMoment.Empty) {
                    IconButton(
                        onClick = onMic,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("HermesChatMicButton"),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_ui_mic),
                            contentDescription = shell.voiceInput,
                            tint = if (isListening) MaterialTheme.colorScheme.primary else glass.mutedText,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                // One place at the end of the box: the button there turns into the one the moment calls for.
                AnimatedContent(
                    targetState = moment,
                    transitionSpec = {
                        (fadeIn(tween(160, delayMillis = 50)) + scaleIn(tween(260, easing = HermesEasing), initialScale = 0.6f)) togetherWith
                            (fadeOut(tween(110)) + scaleOut(tween(150, easing = HermesEasing), targetScale = 0.6f)) using SizeTransform(clip = false)
                    },
                    contentAlignment = Alignment.CenterEnd,
                    label = "composerButton",
                ) { shown ->
                    when (shown) {
                        ComposerMoment.Live -> if (live != null && liveNow != null) LiveComposerButtons(
                            live = live,
                            state = liveNow,
                            onStage = liveOnStage,
                            isSending = isSending,
                            canSend = canSend,
                            sendLabel = shell.send,
                            stopLabel = shell.stop,
                            onSend = onSend,
                        )
                        ComposerMoment.Working -> ComposerCircleButton(
                            iconRes = R.drawable.ic_ui_stop,
                            contentDescription = shell.stop,
                            containerColor = MaterialTheme.colorScheme.onSurface,
                            contentColor = MaterialTheme.colorScheme.surface,
                            testTag = "HermesStopAgentButton",
                            onClick = onStop,
                        )
                        ComposerMoment.Written -> ComposerCircleButton(
                            iconRes = R.drawable.ic_ui_send,
                            contentDescription = shell.send,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            testTag = "HermesChatSendButton",
                            onClick = onSend,
                        )
                        ComposerMoment.Empty -> IconButton(
                            onClick = onLive,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("HermesChatLiveButton"),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_ui_phone),
                                contentDescription = LocalCallStrings.current.liveStart,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** What the message box is for right now, which decides the button at its end. */
private enum class ComposerMoment { Live, Working, Written, Empty }

@Composable
internal fun ComposerCircleButton(
    iconRes: Int,
    contentDescription: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    testTag: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(44.dp)
            .hermesPressScale(interaction, pressedScale = 0.9f)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(36.dp),
            shape = CircleShape,
            color = containerColor,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = contentDescription,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** What the library offers to attach to a message. */
private fun libraryPicksFor(context: Context): List<LibraryPick> = runCatching {
    com.mobilefork.hermesagent.ui.brain.BrainDataStore.library(context).mapNotNull { item ->
        val title = item.title.ifBlank { item.originalFileName }.ifBlank { return@mapNotNull null }
        val file = item.filePath.takeIf { it.isNotBlank() }
        when {
            file != null && isImageAttachment(item.mimeType, file) -> LibraryPick(item.id, title, LibraryPickKind.Image)
            file != null -> LibraryPick(item.id, title, LibraryPickKind.Document)
            item.fullContent.isNotBlank() || item.blocks.isNotEmpty() -> LibraryPick(item.id, title, LibraryPickKind.Note)
            else -> null
        }
    }
}.getOrDefault(emptyList())

/** The address to attach for a library item: a note becomes a small text file, a file is used as it is. */
private fun attachLibraryPick(context: Context, pick: LibraryPick): String? = runCatching {
    val item = com.mobilefork.hermesagent.ui.brain.BrainDataStore.library(context).firstOrNull { it.id == pick.id } ?: return@runCatching null
    val path = item.filePath.takeIf { it.isNotBlank() }
    if (path != null) {
        Uri.fromFile(File(path)).toString()
    } else {
        val directory = File(context.cacheDir, "hermes-library").apply { mkdirs() }
        val name = item.title.replace(Regex("[^\\p{L}\\p{N} _.-]"), "_").trim().ifBlank { "note" }.take(60)
        val file = File(directory, "$name.md")
        val text = item.fullContent.ifBlank { item.blocks.joinToString("\n\n") { it.content } }
        file.writeText("# ${item.title}\n\n$text")
        Uri.fromFile(file).toString()
    }
}.getOrNull()
