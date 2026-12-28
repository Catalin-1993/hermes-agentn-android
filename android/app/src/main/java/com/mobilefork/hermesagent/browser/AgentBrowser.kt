package com.mobilefork.hermesagent.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.mobilefork.hermesagent.data.HermesNetworkPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONTokener
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Who may act on the page right now. */
enum class BrowserControl { Agent, Person }

/** What the browser shows, for the app's screens. */
data class AgentBrowserState(
    /** Blank while no page is open. */
    val url: String = "",
    val title: String = "",
    val progress: Int = 100,
    /** Counts the views a page was opened in, so a screen knows when it must show a new one. */
    val page: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val control: BrowserControl = BrowserControl.Agent,
    /** The agent is doing something on the page at this moment. */
    val agentBusy: Boolean = false,
    /** Why the agent asks the person to take over, or null. */
    val request: String? = null,
)

/**
 * The one browser the agent and the person share. The agent works on it through [AgentBrowserTools], off
 * screen or while the person watches; the person can take control at any time, and from then on every
 * action of the agent waits until the browser is handed back.
 *
 * The page lives in a single [WebView] that belongs to the app, not to a screen, so leaving the browser
 * page never loses what the agent has open. It is touched only on the main thread.
 */
object AgentBrowser {
    const val CONTROL_WAIT_MS = 10 * 60 * 1000L
    private const val MAIN_THREAD_WAIT_MS = 15_000L

    private val main = Handler(Looper.getMainLooper())
    private val lock = Object()
    private val _state = MutableStateFlow(AgentBrowserState())
    val state: StateFlow<AgentBrowserState> = _state.asStateFlow()

    private var webView: WebView? = null
    private var wrapper: MutableContextWrapper? = null

    @Volatile
    private var loading = false

    /** A JavaScript dialog answered for the agent since its last look, so it learns what the page said. */
    @Volatile
    private var lastDialog: String? = null
    private var declined = false

    // ------------------------------------------------------------------ control

    /** The person takes over; a waiting request of the agent counts as answered. */
    fun takeControl() = change { it.copy(control = BrowserControl.Person, request = null) }

    /** The person is done: whatever the agent was waiting to do goes on. */
    fun handBack() = change { it.copy(control = BrowserControl.Agent, request = null) }

    /** The person will not do the step the agent asked for. */
    fun declineRequest() {
        synchronized(lock) { declined = true }
        change { it.copy(request = null) }
    }

    private fun change(transform: (AgentBrowserState) -> AgentBrowserState) {
        synchronized(lock) {
            _state.update(transform)
            lock.notifyAll()
        }
    }

    /** Blocks the agent's thread while the person has the browser. Null when it never came back. */
    internal fun awaitAgentControl(timeoutMs: Long = CONTROL_WAIT_MS): Boolean? {
        if (_state.value.control == BrowserControl.Agent) return false
        return if (waitUntil(timeoutMs) { it.control == BrowserControl.Agent }) true else null
    }

    internal enum class HandoffResult { HandedBack, Declined, NoAnswer }

    /** Asks the person to take over, then waits until the browser is handed back or the request refused. */
    internal fun requestPerson(reason: String, timeoutMs: Long = CONTROL_WAIT_MS): HandoffResult {
        synchronized(lock) { declined = false }
        change { if (it.control == BrowserControl.Person) it else it.copy(request = reason) }
        val answered = waitUntil(timeoutMs) { it.request == null && it.control == BrowserControl.Agent }
        if (!answered) {
            change { it.copy(request = null) }
            return HandoffResult.NoAnswer
        }
        return if (synchronized(lock) { declined }) HandoffResult.Declined else HandoffResult.HandedBack
    }

    private fun waitUntil(timeoutMs: Long, done: (AgentBrowserState) -> Boolean): Boolean {
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        synchronized(lock) {
            while (!done(_state.value)) {
                val left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime())
                if (left <= 0) return false
                lock.wait(left)
            }
        }
        return true
    }

    internal fun setAgentBusy(busy: Boolean) = change { it.copy(agentBusy = busy) }

    // ------------------------------------------------------------------ the view on screen

    /** Shows the page inside [frame]; it moves there from wherever it was shown before. */
    fun attachTo(frame: FrameLayout) {
        val view = webView ?: return
        if (view.parent === frame) return
        (view.parent as? ViewGroup)?.removeView(view)
        wrapper?.baseContext = frame.context
        frame.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    fun detachFrom(frame: FrameLayout) {
        val view = webView ?: return
        if (view.parent !== frame) return
        frame.removeView(view)
        wrapper?.baseContext = frame.context.applicationContext
        layOutOffScreen(view)
    }

    // ------------------------------------------------------------------ what the person's buttons do

    /** Opens what was typed in the address field. False while offline mode blocks it. Main thread. */
    fun open(context: Context, address: String): Boolean {
        val url = browserAddressToUrl(address) ?: return true
        if (HermesNetworkPolicy.isExternalNetworkBlocked(context, url)) return false
        val view = view(context)
        loading = true
        view.loadUrl(url)
        return true
    }

    fun back() { webView?.takeIf { it.canGoBack() }?.goBack() }
    fun forward() { webView?.takeIf { it.canGoForward() }?.goForward() }
    fun reload() { webView?.reload() }

    /** Closes the page: the next one starts fresh, with no history behind it. */
    fun closePage() {
        val view = webView ?: return
        (view.parent as? ViewGroup)?.removeView(view)
        webView = null
        wrapper = null
        loading = false
        view.destroy()
        change { it.copy(url = "", title = "", progress = 100, canGoBack = false, canGoForward = false) }
    }

    // ------------------------------------------------------------------ what the agent's thread calls

    internal fun <T> onMain(block: () -> T): T {
        check(Looper.myLooper() != Looper.getMainLooper()) { "The browser tool cannot run on the main thread" }
        val latch = CountDownLatch(1)
        var result: Result<T>? = null
        main.post {
            result = runCatching(block)
            latch.countDown()
        }
        check(latch.await(MAIN_THREAD_WAIT_MS, TimeUnit.MILLISECONDS)) { "The browser did not answer in time" }
        return requireNotNull(result).getOrThrow()
    }

    internal fun load(context: Context, url: String) {
        onMain {
            loading = true
            view(context).loadUrl(url)
        }
    }

    internal fun hasPage(): Boolean = _state.value.url.isNotBlank()

    /** Waits for the page that is loading, if one is. A slow page is read as far as it got. */
    internal fun awaitLoad(timeoutMs: Long) {
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        synchronized(lock) {
            while (loading) {
                val left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime())
                if (left <= 0) return
                lock.wait(left)
            }
        }
    }

    /** Runs a script in the page and returns the text it produced; blank when the page gave none. */
    internal fun evaluate(script: String): String {
        val latch = CountDownLatch(1)
        var raw: String? = null
        onMain {
            val view = webView ?: error("No page is open")
            view.evaluateJavascript(script) { value ->
                raw = value
                latch.countDown()
            }
        }
        check(latch.await(MAIN_THREAD_WAIT_MS, TimeUnit.MILLISECONDS)) { "The page did not answer in time" }
        return runCatching { JSONTokener(raw.orEmpty()).nextValue() as? String }.getOrNull().orEmpty()
    }

    internal fun takeDialog(): String? = lastDialog.also { lastDialog = null }

    // ------------------------------------------------------------------ the view itself

    private fun finishedLoading() {
        synchronized(lock) {
            loading = false
            lock.notifyAll()
        }
    }

    private fun publish(view: WebView, url: String? = view.url) = change {
        it.copy(
            url = url.orEmpty().takeIf { address -> address.startsWith("http") }.orEmpty(),
            title = view.title.orEmpty(),
            canGoBack = view.canGoBack(),
            canGoForward = view.canGoForward(),
        )
    }

    /** Off screen a page still needs a size, or it lays out to nothing and no element counts as visible. */
    private fun layOutOffScreen(view: WebView) {
        val metrics = view.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = (metrics.heightPixels * 0.8f).toInt().coerceAtLeast(1)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
    }

    private fun view(context: Context): WebView {
        webView?.let { return it }
        val app = context.applicationContext
        val holder = MutableContextWrapper(app)
        val view = WebView(holder)
        view.setUpAsBrowser()
        view.webChromeClient = Chrome()
        view.webViewClient = Client(app)
        layOutOffScreen(view)
        wrapper = holder
        webView = view
        // The screens watch the state, so they learn there is a view to show.
        change { it.copy(progress = 0, page = it.page + 1) }
        return view
    }

    private class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = change { it.copy(progress = newProgress) }

        override fun onReceivedTitle(view: WebView, title: String?) = publish(view)

        // While the agent works nobody is there to answer a dialog: it is closed and reported to the agent.
        override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean =
            forAgent(message) { result.confirm() }

        override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean =
            forAgent(message) { result.cancel() }

        override fun onJsPrompt(view: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean =
            forAgent(message) { result.cancel() }

        override fun onJsBeforeUnload(view: WebView, url: String?, message: String?, result: JsResult): Boolean =
            forAgent(message) { result.confirm() }

        private fun forAgent(message: String?, close: () -> Unit): Boolean {
            if (_state.value.control == BrowserControl.Person) return false
            lastDialog = message
            close()
            return true
        }
    }

    private class Client(private val app: Context) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            return browserKeepsOut(app, request.url.toString())
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            loading = true
            publish(view, url)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            publish(view)
            finishedLoading()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) = publish(view)

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // The page crashed or the system took its memory back; the app must not go down with it.
            closePage()
            finishedLoading()
            return true
        }
    }
}

/**
 * One way of showing pages for every browser in the app, so what the person records in one looks the same to
 * the agent in the other. They share their cookies too: a sign-in made in one holds in both.
 */
@SuppressLint("SetJavaScriptEnabled")
internal fun WebView.setUpAsBrowser() {
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        loadWithOverviewMode = true
        useWideViewPort = true
        builtInZoomControls = true
        displayZoomControls = false
        allowFileAccess = false
        allowContentAccess = false
        // A link that asks for a new window opens here, in the one page there is.
        setSupportMultipleWindows(false)
    }
    // Sign-ins and cookie choices that sit in a frame of another site are kept, as in any browser.
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
}

/** Links to other apps (intent:, tel:, market:) are not followed: a page must not leave the browser. Nor anything while offline. */
internal fun browserKeepsOut(context: Context, url: String): Boolean =
    (!url.startsWith("http://") && !url.startsWith("https://")) || HermesNetworkPolicy.isExternalNetworkBlocked(context, url)

internal const val GOOGLE_HOME = "https://www.google.com/"
internal const val GOOGLE_SEARCH = "https://www.google.com/search?q="
private const val DUCK_SEARCH = "https://duckduckgo.com/?q="

/** What was typed in an address field as a page to open: an address as it is, anything else a [search]. */
internal fun browserAddressToUrl(raw: String, search: String = DUCK_SEARCH): String? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    if (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)) return text
    val looksLikeAddress = !text.contains(' ') && !text.contains("://") && text.contains('.') && !text.endsWith('.')
    return if (looksLikeAddress) "https://$text" else search + java.net.URLEncoder.encode(text, "UTF-8")
}
