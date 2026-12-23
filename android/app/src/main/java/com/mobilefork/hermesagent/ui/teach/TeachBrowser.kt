package com.mobilefork.hermesagent.ui.teach

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.automations.Routine
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellActionRow
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.theme.LinearProgressIndicator
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import java.util.concurrent.atomic.AtomicBoolean

private val RecordRed = Color(0xFFE5453B)

/**
 * Receives what the page's recorder saw. A named, public class: the WebView bridge calls it by reflection,
 * and the keep rule for @JavascriptInterface methods holds it in release builds.
 */
internal class TeachBridge(private val recording: AtomicBoolean, private val onStep: (TeachStep) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun event(json: String) {
        if (!recording.get()) return
        val step = parseTeachEvent(json) ?: return
        main.post { onStep(step) }
    }
}

/** Turns what was typed in the address field into a page to open: an address as is, anything else a search. */
internal fun teachAddressToUrl(raw: String): String? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    return when {
        Regex("^[A-Za-z][A-Za-z0-9+.-]*://").containsMatchIn(text) -> text
        text.contains(' ') || !text.contains('.') -> "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(text, "UTF-8")
        else -> "https://$text"
    }
}

/**
 * A browser the person uses to show the agent a task once. While recording, the pages opened, the clicks, the
 * text typed (never a password) and Enter presses are written down as steps. "Teach" stops the recording and
 * asks when it should run: on a schedule ([onSchedule]) or when asked, which the agent learns as a skill ([onTeach]).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TeachBrowserHost(onClose: () -> Unit, onTeach: (String) -> Unit, onSchedule: (Routine) -> Unit) {
    val words = LocalChatStrings.current
    val glass = LocalHermesGlassTokens.current
    val focus = LocalFocusManager.current
    var steps by remember { mutableStateOf(emptyList<TeachStep>()) }
    var recording by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var editingAddress by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(100) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val recordingFlag = remember { AtomicBoolean(false) }

    fun load(raw: String) {
        val url = teachAddressToUrl(raw) ?: return
        focus.clearFocus()
        editingAddress = false
        webView?.loadUrl(url)
    }

    fun setRecording(on: Boolean) {
        recording = on
        recordingFlag.set(on)
        // Starting here also counts the page that is already open as the first step.
        val current = webView?.url
        if (on && current != null && current.startsWith("http")) steps = steps.plusStep(TeachStep.Open(current))
    }

    BackHandler(enabled = true) {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else onClose()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("HermesTeachBrowser"),
    ) {
        // The address bar: close on the left, one pill for the address, reload on the right.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShellRoundButton(
                iconRes = R.drawable.ic_action_close,
                contentDescription = words.teachStopRecording,
                onClick = onClose,
                size = 42.dp,
                testTag = "HermesTeachClose",
            )
            val pill = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .hermesGlassSurface(pill, shadowRadius = 8.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(if (address.startsWith("https://")) R.drawable.ic_ui_lock else R.drawable.ic_ui_search),
                    contentDescription = null,
                    tint = glass.mutedText,
                    modifier = Modifier.size(16.dp),
                )
                BasicTextField(
                    value = if (editingAddress) address else address.removePrefix("https://").removePrefix("www.").trimEnd('/'),
                    onValueChange = { address = it; editingAddress = true },
                    modifier = Modifier.weight(1f).testTag("HermesTeachAddress"),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { load(address) }),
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
            ShellRoundButton(
                iconRes = R.drawable.ic_action_refresh,
                contentDescription = "Reload",
                onClick = { webView?.reload() },
                size = 42.dp,
                testTag = "HermesTeachReload",
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(2.dp)) {
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxSize(),
                    trackColor = Color.Transparent,
                )
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        addJavascriptInterface(TeachBridge(recordingFlag) { step -> steps = steps.plusStep(step) }, "HermesTeach")
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                if (!editingAddress) address = url
                                if (recordingFlag.get() && url.startsWith("http")) steps = steps.plusStep(TeachStep.Open(url))
                            }

                            // Injected as soon as the page shows, and again when it is done, so early taps count too.
                            override fun onPageCommitVisible(view: WebView, url: String) {
                                view.evaluateJavascript(RECORDER_JS, null)
                            }

                            override fun onPageFinished(view: WebView, url: String) {
                                view.evaluateJavascript(RECORDER_JS, null)
                            }
                        }
                        webView = this
                    }
                },
                onRelease = { it.destroy(); webView = null },
            )
            if (webView?.url == null && address.isBlank()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(28.dp)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier.size(52.dp).clip(CircleShape).background(RecordRed.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(18.dp).clip(CircleShape).background(RecordRed))
                    }
                    Text(words.teachHintTitle, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
                    Text(words.teachHint, style = MaterialTheme.typography.bodyMedium, color = glass.mutedText, textAlign = TextAlign.Center)
                }
            }
        }
        TeachControls(
            recording = recording,
            steps = steps,
            onToggle = { setRecording(!recording) },
            onUndo = { steps = steps.dropLast(1) },
            onTeach = {
                setRecording(false)
                asking = true
            },
        )
    }
    if (asking) {
        TeachWhenSheet(
            onDismiss = { asking = false },
            onSchedule = { asking = false; onSchedule(buildTaughtRoutine(steps)) },
            onWhenAsked = { asking = false; onTeach(buildTeachPrompt(steps)) },
        )
    }
}

/** The last question of a recording: does it run by itself, or only when the person asks for it. */
@Composable
internal fun TeachWhenSheet(onDismiss: () -> Unit, onSchedule: () -> Unit, onWhenAsked: () -> Unit) {
    val language = LocalShellStrings.current.extra.mkLanguage
    val words = remember(language) { AutomationWords(language) }
    ShellEntrySheet(title = words.whenToRun, onDismiss = onDismiss, testTag = "HermesTeachWhen") {
        ShellGroup {
            ShellActionRow(words.onSchedule, R.drawable.ic_tab_calendar, Modifier.testTag("HermesTeachOnSchedule"), subtitle = words.onScheduleHint, onClick = onSchedule)
            ShellActionRow(words.whenAsked, R.drawable.ic_tab_chat, Modifier.testTag("HermesTeachWhenAsked"), subtitle = words.whenAskedHint, onClick = onWhenAsked)
        }
    }
}

/** The bar under the page: record or stop, the last step written down, undo, and "Teach". */
@Composable
private fun TeachControls(
    recording: Boolean,
    steps: List<TeachStep>,
    onToggle: () -> Unit,
    onUndo: () -> Unit,
    onTeach: () -> Unit,
) {
    val words = LocalChatStrings.current
    val glass = LocalHermesGlassTokens.current
    val pulse = rememberInfiniteTransition(label = "rec")
    val dot by pulse.animateFloat(1f, 0.35f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "dot")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .hermesGlassSurface(RoundedCornerShape(26.dp), shadowRadius = 16.dp)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(visible = steps.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = words.teachSteps.format(steps.size),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("HermesTeachStepCount"),
                )
                Text(
                    text = steps.lastOrNull()?.describe()?.substringBefore(" (selector").orEmpty(),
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
                    Icon(painterResource(R.drawable.ic_ui_back), contentDescription = null, tint = glass.mutedText, modifier = Modifier.size(16.dp))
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
                Box(
                    modifier = Modifier
                        .size(if (recording) 12.dp else 14.dp)
                        .alpha(if (recording) dot else 1f)
                        .clip(if (recording) RoundedCornerShape(3.dp) else CircleShape)
                        .background(RecordRed),
                )
                Text(
                    text = if (recording) words.teachRecording + " · " + words.teachStopRecording else words.teachRecord,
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

/**
 * Runs inside each page: reports clicks, typed values (as they are typed) and Enter presses to the app.
 * Password fields are never reported.
 */
private val RECORDER_JS = """
(function () {
  if (window.__hermesTeach || !window.HermesTeach) return;
  window.__hermesTeach = true;
  function css(e) {
    if (!e || e.nodeType !== 1) return '';
    if (e.id) return '#' + (window.CSS && CSS.escape ? CSS.escape(e.id) : e.id);
    var n = e.getAttribute('name');
    if (n) return e.tagName.toLowerCase() + '[name="' + n + '"]';
    var a = e.getAttribute('aria-label');
    if (a) return e.tagName.toLowerCase() + '[aria-label="' + a + '"]';
    var parts = [];
    while (e && e.nodeType === 1 && parts.length < 4) {
      var i = 1, s = e;
      while ((s = s.previousElementSibling)) { if (s.tagName === e.tagName) i++; }
      parts.unshift(e.tagName.toLowerCase() + ':nth-of-type(' + i + ')');
      e = e.parentElement;
    }
    return parts.join(' > ');
  }
  function field(e) {
    return ((e.getAttribute('aria-label') || e.getAttribute('placeholder') || e.name || e.id || '') + '').trim().slice(0, 80);
  }
  function label(e) {
    var tag = (e.tagName || '').toLowerCase();
    if (tag === 'input' || tag === 'textarea' || tag === 'select') return field(e);
    return ((e.innerText || e.getAttribute('aria-label') || e.getAttribute('title') || '') + '').trim().slice(0, 80);
  }
  function typed(t) {
    if (!t || !t.tagName) return;
    var tag = t.tagName.toLowerCase();
    if (tag !== 'input' && tag !== 'textarea' && tag !== 'select' && !t.isContentEditable) return;
    if (t.type === 'checkbox' || t.type === 'radio' || t.type === 'submit' || t.type === 'button') return;
    var v = (t.type === 'password') ? '[hidden]' : String(t.isContentEditable ? t.innerText : (t.value || '')).slice(0, 200);
    HermesTeach.event(JSON.stringify({ type: 'input', selector: css(t), text: field(t), value: v }));
  }
  var timer = null;
  document.addEventListener('click', function (ev) {
    var t = (ev.target.closest && ev.target.closest('a,button,input,select,textarea,label,[role=button],[role=link],[role=tab],[role=menuitem],[onclick]')) || ev.target;
    HermesTeach.event(JSON.stringify({ type: 'click', selector: css(t), text: label(t) }));
  }, true);
  document.addEventListener('input', function (ev) {
    var t = ev.target;
    clearTimeout(timer);
    timer = setTimeout(function () { typed(t); }, 400);
  }, true);
  document.addEventListener('change', function (ev) { clearTimeout(timer); typed(ev.target); }, true);
  document.addEventListener('keydown', function (ev) {
    if (ev.key !== 'Enter') return;
    clearTimeout(timer);
    typed(ev.target);
    HermesTeach.event(JSON.stringify({ type: 'key', key: 'Enter', selector: css(ev.target), text: field(ev.target) }));
  }, true);
})();
"""
