package com.mobilefork.hermesagent.ui.agents

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.browser.AgentBrowser
import com.mobilefork.hermesagent.browser.AgentBrowserState
import com.mobilefork.hermesagent.browser.BrowserControl
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.shell.shellBottomClearance
import com.mobilefork.hermesagent.ui.theme.AlertDialog
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.HermesBackdrop
import com.mobilefork.hermesagent.ui.theme.LinearProgressIndicator
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import kotlinx.coroutines.delay

private val BrowserPageShape = RoundedCornerShape(22.dp)

/** The browser as the agent's page shows it: a live look at what the agent has open, and the way to take over. */
@Composable
internal fun AgentBrowserTab(agent: AgentProfile, onTakeControl: () -> Unit) {
    val words = LocalAgentHubStrings.current
    val glass = LocalHermesGlassTokens.current
    val browser by AgentBrowser.state.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = ShellPageMargin)
            .padding(top = 2.dp, bottom = shellBottomClearance() + 4.dp)
            .testTag("HermesAgentBrowserTab"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(if (browser.agentBusy) glass.success else glass.mutedText.copy(alpha = 0.5f), CircleShape))
            Text(
                text = when {
                    browser.agentBusy -> words.browserWorking(agent.name)
                    browser.url.isNotBlank() -> browser.title.ifBlank { shortAddress(browser.url) }
                    else -> words.browserIdle(agent.name)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = glass.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(BrowserPageShape)
                .background(Color.White),
        ) {
            // The page has one view: while the person has it on the full screen, it is not here.
            if (browser.url.isNotBlank() && browser.control == BrowserControl.Agent) {
                BrowserPageView(browser, Modifier.fillMaxSize())
            } else {
                BrowserStartPage(agent)
            }
            // Watching only: a touch does not reach the agent's page, it takes control of it.
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = words.browserTakeControl,
                        onClick = onTakeControl,
                    ),
            )
        }
        Button(
            onClick = onTakeControl,
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("HermesBrowserTakeControl"),
            shape = RoundedCornerShape(50),
        ) { Text(words.browserTakeControl) }
    }
}

/**
 * The browser in the person's hands, over the whole app. [onHandBack] returns to where it was opened from
 * and lets the agent go on; [onClose] does the same and leaves the agent's page as well.
 */
@Composable
internal fun AgentBrowserControlPage(agent: AgentProfile, onHandBack: () -> Unit, onClose: () -> Unit) {
    val words = LocalAgentHubStrings.current
    val glass = LocalHermesGlassTokens.current
    val context = LocalContext.current
    val browser by AgentBrowser.state.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    BackHandler { if (browser.canGoBack) AgentBrowser.back() else onHandBack() }
    HermesBackdrop(modifier = Modifier.fillMaxSize().testTag("HermesBrowserControlPage")) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShellRoundButton(
                    iconRes = R.drawable.ic_action_close,
                    contentDescription = words.close,
                    onClick = onClose,
                    size = 46.dp,
                    testTag = "HermesBrowserClose",
                )
                Text(
                    text = words.browserInControl,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Button(
                    onClick = onHandBack,
                    modifier = Modifier.height(44.dp).testTag("HermesBrowserHandBack"),
                    shape = RoundedCornerShape(50),
                ) { Text(words.browserHandBack, maxLines = 1) }
                Box {
                    ShellRoundButton(
                        iconRes = R.drawable.ic_ui_more_horiz,
                        contentDescription = words.browserMore,
                        onClick = { menuOpen = true },
                        size = 46.dp,
                        testTag = "HermesBrowserMore",
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, shape = RoundedCornerShape(18.dp)) {
                        val hasPage = browser.url.isNotBlank()
                        BrowserMenuItem(words.browserOpenOutside, R.drawable.ic_action_external, hasPage) {
                            menuOpen = false
                            openOutside(context, browser.url)
                        }
                        BrowserMenuItem(words.browserCopy, R.drawable.ic_agent_copy, hasPage) {
                            menuOpen = false
                            copyAddress(context, browser.url)
                        }
                        BrowserMenuItem(words.browserClear, R.drawable.ic_action_close, hasPage) {
                            menuOpen = false
                            AgentBrowser.closePage()
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrowserBarButton(R.drawable.ic_ui_arrow_left, words.browserBack, browser.canGoBack, AgentBrowser::back)
                BrowserBarButton(R.drawable.ic_ui_arrow_right, words.browserForward, browser.canGoForward, AgentBrowser::forward)
                BrowserAddressField(
                    url = browser.url,
                    onOpen = { address ->
                        if (!AgentBrowser.open(context, address)) Toast.makeText(context, words.browserOffline, Toast.LENGTH_LONG).show()
                    },
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
                BrowserBarButton(R.drawable.ic_action_refresh, words.browserReload, browser.url.isNotBlank(), AgentBrowser::reload)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .padding(bottom = 8.dp)
                    .clip(BrowserPageShape)
                    .background(Color.White),
            ) {
                if (browser.url.isNotBlank()) BrowserPageView(browser, Modifier.fillMaxSize()) else BrowserStartPage(agent)
                if (browser.progress in 0..99) {
                    LinearProgressIndicator(
                        progress = { browser.progress / 100f },
                        modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = glass.accentContainer,
                    )
                }
            }
        }
    }
}

/** Asks the person to take over when the agent came to a step only they can do. */
@Composable
internal fun AgentBrowserRequestHost(agentName: String, onTakeControl: () -> Unit) {
    val words = LocalAgentHubStrings.current
    val browser by AgentBrowser.state.collectAsState()
    val reason = browser.request ?: return
    AlertDialog(
        // Only an answer closes it: the agent is waiting for one.
        onDismissRequest = {},
        icon = { Icon(painterResource(R.drawable.ic_agent_monitor), contentDescription = null) },
        title = { Text(words.browserNeedsTitle(agentName), textAlign = TextAlign.Center) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(reason, color = MaterialTheme.colorScheme.onSurface)
                Text(words.browserNeedsBody)
            }
        },
        confirmButton = {
            Button(onClick = onTakeControl, modifier = Modifier.testTag("HermesBrowserRequestTake")) { Text(words.browserTakeControl) }
        },
        dismissButton = {
            TextButton(onClick = AgentBrowser::declineRequest, modifier = Modifier.testTag("HermesBrowserRequestDecline")) { Text(words.browserDecline) }
        },
        modifier = Modifier.testTag("HermesBrowserRequest"),
    )
}

/** The agent's page itself, moved into this frame for as long as it is on screen. */
@Composable
private fun BrowserPageView(browser: AgentBrowserState, modifier: Modifier = Modifier) {
    key(browser.page) {
        AndroidView(
            modifier = modifier,
            factory = { context -> FrameLayout(context).also(AgentBrowser::attachTo) },
            onRelease = AgentBrowser::detachFrom,
        )
    }
}

/** What the browser shows before a page is open. It sits on the page's own white, in both themes. */
@Composable
private fun BrowserStartPage(agent: AgentProfile) {
    Column(
        modifier = Modifier.fillMaxSize().padding(bottom = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        AgentAvatar(agent = agent, size = 72.dp)
        Text(
            text = LocalAgentHubStrings.current.browserName(agent.name),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            color = Color(0xFF1C1C1E),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}

@Composable
private fun BrowserMenuItem(text: String, @DrawableRes iconRes: Int, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(painterResource(iconRes), contentDescription = null, modifier = Modifier.size(20.dp)) },
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
private fun BrowserBarButton(@DrawableRes iconRes: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Shows the site while the page is read, and the whole address, selected, once it is tapped. */
@Composable
private fun BrowserAddressField(url: String, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val words = LocalAgentHubStrings.current
    val glass = LocalHermesGlassTokens.current
    val focusManager = LocalFocusManager.current
    var editing by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue("")) }
    LaunchedEffect(url, editing) {
        if (!editing) {
            field = TextFieldValue(shortAddress(url))
        } else if (field.text == shortAddress(url)) {
            // The tap that gives focus also places the cursor; selecting a moment later wins over it.
            field = TextFieldValue(url)
            delay(60)
            if (field.text == url) field = TextFieldValue(url, TextRange(0, url.length))
        }
    }
    BasicTextField(
        value = field,
        onValueChange = { field = it },
        modifier = modifier
            .onFocusChanged { editing = it.isFocused }
            .testTag("HermesBrowserAddress"),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(
            onGo = {
                val typed = field.text
                focusManager.clearFocus()
                if (typed.isNotBlank()) onOpen(typed)
            },
        ),
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .height(44.dp)
                    .hermesGlassSurface(RoundedCornerShape(50), shadowRadius = 8.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (field.text.isEmpty()) {
                    Text(words.browserAddress, style = MaterialTheme.typography.bodyLarge, color = glass.mutedText, maxLines = 1)
                }
                inner()
            }
        },
    )
}

private fun shortAddress(url: String): String = url.substringAfter("://").removePrefix("www.").trimEnd('/')

private fun openOutside(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun copyAddress(context: Context, url: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("URL", url))
}
