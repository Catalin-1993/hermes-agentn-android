package com.mobilefork.hermesagent.ui.teach

import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.browser.GOOGLE_HOME
import com.mobilefork.hermesagent.browser.GOOGLE_SEARCH
import com.mobilefork.hermesagent.browser.PAGE_TEXT_JS
import com.mobilefork.hermesagent.browser.RECORDER_FLUSH_JS
import com.mobilefork.hermesagent.browser.RECORDER_JS
import com.mobilefork.hermesagent.browser.RECORDER_NAME
import com.mobilefork.hermesagent.browser.browserAddressToUrl
import com.mobilefork.hermesagent.browser.browserKeepsOut
import com.mobilefork.hermesagent.browser.setUpAsBrowser
import com.mobilefork.hermesagent.teach.MAX_TEACH_STEPS
import com.mobilefork.hermesagent.teach.TaughtTask
import com.mobilefork.hermesagent.teach.TeachAct
import com.mobilefork.hermesagent.teach.TeachStep
import com.mobilefork.hermesagent.teach.landedOn
import com.mobilefork.hermesagent.teach.parseTeachEvent
import com.mobilefork.hermesagent.teach.plusStep
import com.mobilefork.hermesagent.teach.stepsFrom
import com.mobilefork.hermesagent.teach.stepsJson
import com.mobilefork.hermesagent.teach.tidyAddress
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellConfirm
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.theme.LinearProgressIndicator
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONTokener

private val RecordRed = Color(0xFFE5453B)

/**
 * Receives what the page's recorder saw. A named, public class: the WebView bridge calls it by reflection,
 * and the keep rule for @JavascriptInterface methods holds it in release builds.
 */
internal class TeachBridge(private val recording: AtomicBoolean, private val onEvent: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun event(json: String) {
        if (recording.get()) main.post { onEvent(json) }
    }
}

/** What the page held when the recording was over. */
internal class ShownEnd(val title: String, val text: String)

private val StepsSaver = Saver<List<TeachStep>, String>(save = { it.stepsJson().toString() }, restore = { stepsFrom(JSONArray(it)) })

/**
 * A browser the person uses to show the agent a task once. It opens on Google. While recording, everything done
 * in it is written down: pages opened, presses, choices, text (never a password), Enter, going back. "Teach"
 * stops the recording and has the agent make its plan of it ([TeachPlanSheet]), which then runs on a schedule
 * ([onSchedule]) or whenever it is asked for ([onLearn]).
 */
@Composable
internal fun TeachBrowserHost(onClose: () -> Unit, onSchedule: (TaughtTask, String) -> Unit, onLearn: (TaughtTask, String) -> Unit) {
    val language = LocalShellStrings.current.extra.mkLanguage
    val words = remember(language) { AutomationWords(language) }
    val offline = LocalAgentHubStrings.current.browserOffline
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var steps by rememberSaveable(stateSaver = StepsSaver) { mutableStateOf(emptyList()) }
    var recording by rememberSaveable { mutableStateOf(false) }
    // The page to come back to when the phone is turned.
    var open by rememberSaveable { mutableStateOf(GOOGLE_HOME) }
    var end by remember { mutableStateOf<ShownEnd?>(null) }
    var leaving by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var editingAddress by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(100) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var life by remember { mutableIntStateOf(0) }
    val recordingFlag = remember { AtomicBoolean(recording) }
    var choosing by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        choosing?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        choosing = null
    }

    fun show(url: String, view: WebView? = webView) {
        if (browserKeepsOut(context, url)) Toast.makeText(context, offline, Toast.LENGTH_LONG).show() else view?.loadUrl(url)
    }

    fun load(raw: String) {
        val url = browserAddressToUrl(raw, GOOGLE_SEARCH) ?: return
        focus.clearFocus()
        editingAddress = false
        if (recording) steps = steps.plusStep(TeachStep(TeachAct.Open, url = tidyAddress(url)))
        show(url)
    }

    fun setRecording(on: Boolean) {
        recording = on
        recordingFlag.set(on)
        // Starting here also counts the page that is already open as the first step.
        val current = webView?.url
        if (on && current != null && current.startsWith("http")) {
            val here = tidyAddress(current)
            if (steps.lastOrNull()?.let { it.opens.ifBlank { it.url } } != here) steps = steps.plusStep(TeachStep(TeachAct.Open, url = here))
        }
    }

    suspend fun ask(script: String): String = withTimeoutOrNull(1_200L) {
        suspendCancellableCoroutine { done ->
            val view = webView
            if (view == null) done.resume("") else view.evaluateJavascript(script) { raw ->
                if (done.isActive) done.resume(runCatching { JSONTokener(raw.orEmpty()).nextValue() as? String }.getOrNull().orEmpty())
            }
        }
    }.orEmpty()

    fun finish() {
        focus.clearFocus()
        scope.launch {
            // What is still being typed belongs to the recording.
            if (recording) ask(RECORDER_FLUSH_JS)
            setRecording(false)
            end = ShownEnd(webView?.title.orEmpty(), ask(PAGE_TEXT_JS))
        }
    }

    fun close() { if (steps.size > 1) leaving = true else onClose() }

    BackHandler(enabled = true) {
        val view = webView
        if (view != null && view.canGoBack()) {
            if (recording) steps = steps.plusStep(TeachStep(TeachAct.Back, url = tidyAddress(view.url.orEmpty())))
            view.goBack()
        } else {
            close()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("HermesTeachBrowser"),
    ) {
        TeachAddressBar(
            address = address,
            editing = editingAddress,
            recording = recording,
            onEdit = { address = it; editingAddress = true },
            onGo = { load(address) },
            onClose = ::close,
            onReload = { webView?.reload() },
            words = words,
        )
        Box(modifier = Modifier.fillMaxWidth().height(2.dp)) {
            if (progress in 1..99) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxSize(), trackColor = Color.Transparent)
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
            key(life) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { host ->
                        WebView(host).apply {
                            setUpAsBrowser()
                            addJavascriptInterface(
                                TeachBridge(recordingFlag) { json -> parseTeachEvent(json, url.orEmpty())?.let { steps = steps.plusStep(it) } },
                                RECORDER_NAME,
                            )
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView, newProgress: Int) {
                                    progress = newProgress
                                }

                                override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                                    choosing?.onReceiveValue(null)
                                    choosing = callback
                                    return runCatching { files.launch(params.createIntent()) }.onFailure { choosing = null }.isSuccess
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                                    browserKeepsOut(context, request.url.toString())

                                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) = at(url)

                                // Also what a page does without loading another one.
                                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = at(url)

                                private fun at(url: String) {
                                    if (!url.startsWith("http")) return
                                    if (!editingAddress) address = url
                                    open = url
                                    if (recordingFlag.get()) steps = steps.landedOn(url)
                                }

                                // Injected as soon as the page shows, and again when it is done, so early taps count too.
                                override fun onPageCommitVisible(view: WebView, url: String) = view.evaluateJavascript(RECORDER_JS, null)

                                override fun onPageFinished(view: WebView, url: String) = view.evaluateJavascript(RECORDER_JS, null)

                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    // The page crashed or the system took its memory back: it opens again where it was.
                                    life++
                                    return true
                                }
                            }
                            webView = this
                            show(open, this)
                        }
                    },
                    onRelease = { if (webView === it) webView = null; it.destroy() },
                )
            }
        }
        // While something is typed the page needs the room; the red dot by the address says it is recording.
        if (WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
            TeachControls(
                recording = recording,
                steps = steps,
                last = steps.lastOrNull()?.let(words::shownStep).orEmpty(),
                onToggle = { setRecording(!recording) },
                onUndo = { steps = steps.dropLast(1) },
                onTeach = ::finish,
                words = words,
            )
        }
    }
    end?.let { shown ->
        TeachPlanSheet(
            steps = steps,
            end = shown,
            words = words,
            language = language,
            onDismiss = { end = null },
            onSchedule = { task, note -> end = null; onSchedule(task, note) },
            onLearn = { task, note -> end = null; onLearn(task, note) },
        )
    }
    if (leaving) {
        ShellConfirm(
            words.leaveShowing, words.leave, { leaving = false; onClose() }, { leaving = false },
            text = words.leaveShowingHint, dismiss = words.cancel, destructive = true, confirmTag = "HermesTeachLeave",
        )
    }
}

/** Close on the left, one pill for the address, reload on the right. */
@Composable
private fun TeachAddressBar(
    address: String,
    editing: Boolean,
    recording: Boolean,
    onEdit: (String) -> Unit,
    onGo: () -> Unit,
    onClose: () -> Unit,
    onReload: () -> Unit,
    words: AutomationWords,
) {
    val glass = LocalHermesGlassTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ShellRoundButton(iconRes = R.drawable.ic_action_close, contentDescription = LocalAgentHubStrings.current.close, onClick = onClose, size = 42.dp, testTag = "HermesTeachClose")
        Row(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .hermesGlassSurface(RoundedCornerShape(50), shadowRadius = 8.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (recording) {
                Box(Modifier.size(16.dp).testTag("HermesTeachRecordingDot"), contentAlignment = Alignment.Center) { RecordDot(pulsing = true, size = 10.dp) }
            } else {
                Icon(
                    painter = painterResource(if (address.startsWith("https://")) R.drawable.ic_ui_lock else R.drawable.ic_ui_search),
                    contentDescription = null,
                    tint = glass.mutedText,
                    modifier = Modifier.size(16.dp),
                )
            }
            BasicTextField(
                value = if (editing) address else address.removePrefix("https://").removePrefix("www.").trimEnd('/'),
                onValueChange = onEdit,
                modifier = Modifier.weight(1f).testTag("HermesTeachAddress"),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onGo() }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (address.isEmpty()) {
                            Text(words.teachSearch, style = MaterialTheme.typography.bodyMedium, color = glass.mutedText, maxLines = 1)
                        }
                        inner()
                    }
                },
            )
        }
        ShellRoundButton(iconRes = R.drawable.ic_action_refresh, contentDescription = LocalAgentHubStrings.current.browserReload, onClick = onReload, size = 42.dp, testTag = "HermesTeachReload")
    }
}

@Composable
private fun RecordDot(pulsing: Boolean, size: androidx.compose.ui.unit.Dp) {
    val pulse = rememberInfiniteTransition(label = "rec")
    val light by pulse.animateFloat(1f, 0.35f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "dot")
    Box(Modifier.size(size).alpha(if (pulsing) light else 1f).clip(CircleShape).background(RecordRed))
}

/** The bar under the page: record or stop, the last step written down, undo, and "Teach". */
@Composable
private fun TeachControls(
    recording: Boolean,
    steps: List<TeachStep>,
    last: String,
    onToggle: () -> Unit,
    onUndo: () -> Unit,
    onTeach: () -> Unit,
    words: AutomationWords,
) {
    val glass = LocalHermesGlassTokens.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .hermesGlassSurface(RoundedCornerShape(26.dp), shadowRadius = 16.dp)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (steps.isEmpty()) {
            Text(words.teachHint, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.bodySmall, color = glass.mutedText)
        }
        AnimatedVisibility(visible = steps.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = words.steps(steps.size) + if (steps.size >= MAX_TEACH_STEPS) " (max)" else "",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("HermesTeachStepCount"),
                )
                Text(
                    text = last,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = glass.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onUndo)
                        .semantics { contentDescription = words.teachUndo }
                        .testTag("HermesTeachUndo"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_page_undo), contentDescription = null, tint = glass.mutedText, modifier = Modifier.size(18.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (recording) RecordRed.copy(alpha = 0.12f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    .clickable(role = Role.Button, onClick = onToggle)
                    .testTag("HermesTeachRecord"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (recording) Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(RecordRed)) else RecordDot(pulsing = false, size = 14.dp)
                Text(
                    text = if (recording) words.teachRecording else words.teachRecord,
                    modifier = Modifier.padding(start = 10.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (recording) RecordRed else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            val ready = steps.isNotEmpty()
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .clickable(enabled = ready, role = Role.Button, onClick = onTeach)
                    .padding(horizontal = 18.dp)
                    .testTag("HermesTeachFinish"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = words.teachFinish,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (ready) MaterialTheme.colorScheme.onPrimary else glass.mutedText,
                    maxLines = 1,
                )
            }
        }
    }
}
