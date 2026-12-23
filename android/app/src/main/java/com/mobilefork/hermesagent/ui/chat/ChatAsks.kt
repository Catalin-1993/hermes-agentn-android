package com.mobilefork.hermesagent.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.approval.AnsweredChange
import com.mobilefork.hermesagent.approval.AnsweredLine
import com.mobilefork.hermesagent.approval.ChangeApprovalCard
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.approval.ConfirmButton
import com.mobilefork.hermesagent.approval.ConfirmCard
import com.mobilefork.hermesagent.approval.ConfirmFrame
import com.mobilefork.hermesagent.approval.PendingChange
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.browser.AgentBrowser
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.island.Island
import com.mobilefork.hermesagent.island.IslandCard
import com.mobilefork.hermesagent.island.IslandHandle
import com.mobilefork.hermesagent.island.IslandMood
import com.mobilefork.hermesagent.ui.automations.AnswerReply
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Something the agent asks in the conversation, or what came of it. */
internal sealed interface ChatAsk {
    val id: String

    data class Change(val change: PendingChange) : ChatAsk { override val id get() = change.id }

    /** A step of an automation, or one in the browser that only the person can do. */
    data class Step(val card: IslandCard) : ChatAsk { override val id get() = card.id }
    data class Answered(val answer: AnsweredChange) : ChatAsk { override val id get() = answer.id }

    val waits: Boolean get() = this !is Answered
}

/**
 * What to show under each message, by its id: what waits stands under the last one, what was answered under
 * the message it was asked after. Under a blank id where the conversation has no message yet.
 */
internal fun placeChatAsks(messages: List<ChatUiMessage>, asks: List<ChatAsk>): Map<String, List<ChatAsk>> = asks.groupBy { ask ->
    val under = when (ask) {
        is ChatAsk.Answered -> messages.lastOrNull { it.createdAtEpochMs <= ask.answer.askedAtMs } ?: messages.firstOrNull()
        else -> messages.lastOrNull()
    }
    under?.id.orEmpty()
}

/** The questions of this conversation, oldest first. One that has no conversation yet is asked here, and stays here. */
@Composable
internal fun rememberChatAsks(conversationId: String): List<ChatAsk> {
    val pending by ChangeApprovalCenter.pending.collectAsState()
    val answered by ChangeApprovalCenter.answered.collectAsState()
    val cards by Island.cards.collectAsState()
    LaunchedEffect(pending, conversationId) {
        if (conversationId.isNotBlank()) pending.filter { it.conversationId.isBlank() }.forEach { ChangeApprovalCenter.claim(it.id, conversationId) }
    }
    return remember(pending, answered, cards, conversationId) {
        val done = answered.filter { it.conversationId == conversationId && conversationId.isNotBlank() }.sortedBy { it.atEpochMs }.map { ChatAsk.Answered(it) }
        val doneIds = done.map { it.id }.toSet()
        done + pending.filter { it.conversationId == conversationId && it.id !in doneIds }.map { ChatAsk.Change(it) } +
            cards.filter { it.mood == IslandMood.NeedsYou && (it.handle is IslandHandle.RunStep || it.handle is IslandHandle.Browser) }.map { ChatAsk.Step(it) }
    }
}

/** The questions under one message. Answered, the card closes into one line that stays there. */
@Composable
internal fun ChatAsks(asks: List<ChatAsk>, conversationId: String) {
    val still = rememberReducedMotion()
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        asks.forEach { ask ->
            key(ask.id) {
                AnimatedContent(
                    targetState = ask,
                    contentKey = { it.waits },
                    transitionSpec = {
                        fadeIn(tween(220, delayMillis = 90)) togetherWith fadeOut(tween(110)) using
                            SizeTransform(clip = false) { _, _ -> if (still) snap() else spring(dampingRatio = 0.9f, stiffness = 380f) }
                    },
                    label = "chatAsk",
                ) { shown ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        when (shown) {
                            is ChatAsk.Change -> ChangeApprovalCard(shown.change)
                            is ChatAsk.Step -> StepAsk(shown.card, conversationId)
                            is ChatAsk.Answered -> AnsweredLine(shown.answer)
                        }
                    }
                }
            }
        }
    }
}

/** A question of an automation or of the browser, on the same card as every other one. */
@Composable
private fun StepAsk(card: IslandCard, conversationId: String) {
    val hub = LocalAgentHubStrings.current
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val words = remember(hub) { Island.words(context) }
    val handle = card.handle
    fun said(yes: Boolean) {
        val now = System.currentTimeMillis()
        ChangeApprovalCenter.record(AnsweredChange("${card.id}-$now", card.title, card.detail.take(80), yes, now, conversationId, now, tool = "step"))
    }
    ConfirmCard {
        ConfirmFrame(
            label = card.line,
            title = card.title,
            destructive = false,
            leading = { ShellRowIcon(if (handle is IslandHandle.Browser) R.drawable.ic_set_globe else R.drawable.ic_agent_automation) },
            onLater = if (handle is IslandHandle.RunStep) ({ Island.putOff(card.id) }) else null,
            modifier = Modifier.testTag("HermesChatStepAsk"),
        ) {
            if (card.detail.isNotBlank()) Text(card.detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            when {
                handle is IslandHandle.RunStep && !handle.yesOrNo -> {
                    val node = remember(handle) { Automations.store(context).run(handle.runId)?.doc?.node(handle.nodeId) }
                    val automation = remember(hub) { AutomationWords(AppSettingsStore(context).load().languageTag) }
                    if (node != null) CompositionLocalProvider(LocalAutomationWords provides automation) { AnswerReply(handle.runId, node) { said(true) } }
                }
                handle is IslandHandle.Browser -> StepButtons(hub.browserDecline, hub.browserTakeControl, { said(false); AgentBrowser.declineRequest() }) { said(true); AgentBrowser.takeControl() }
                handle is IslandHandle.RunStep -> {
                    fun reply(yes: Boolean) {
                        said(yes)
                        scope.launch(Dispatchers.IO) { Island.answer(context, handle, yes) }
                    }
                    StepButtons(words.reject, words.accept, { reply(false) }) { reply(true) }
                }
            }
        }
    }
}

@Composable
private fun StepButtons(no: String, yes: String, onNo: () -> Unit, onYes: () -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    ConfirmButton(no, Modifier.weight(1f).testTag("HermesChatStepNo"), onClick = onNo)
    ConfirmButton(yes, Modifier.weight(1.25f).testTag("HermesChatStepYes"), main = true, onClick = onYes)
}
