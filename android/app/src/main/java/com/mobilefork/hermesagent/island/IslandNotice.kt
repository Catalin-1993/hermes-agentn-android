package com.mobilefork.hermesagent.island

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.MainActivity
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.ui.i18n.IslandWords
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/**
 * The island while another app is open: one ongoing notification, which Android 16 also shows as a chip in the
 * status bar, and one with Accept and Reject for a question. Both go away when the app comes back.
 */
object IslandNotice {
    internal const val WORK_CHANNEL = "hermes_island_work"
    internal const val ASK_CHANNEL = "hermes_island_asks"
    internal const val WORK_ID = 7_131
    internal const val ASK_ID = 7_132
    internal const val DONE_ID = 7_133
    const val ACTION_OPEN_CHAT = "com.mobilefork.hermesagent.OPEN_CHAT"
    const val EXTRA_CONVERSATION = "conversation"

    /** Long enough for a turn of the phone, short enough for Android to still let the service start. */
    private const val SETTLE_MS = 700L

    private val visible = MutableStateFlow(0)
    /** The browser is in front for a sign-in whose answer comes back to this app, so Android must not put it to sleep. */
    val holding = MutableStateFlow(false)
    internal val appOnScreen: Boolean get() = visible.value > 0
    private var watching = false

    /** The person swiped the sign away: it stays away until everything in hand is over. */
    @Volatile
    internal var waved = false

    fun watch(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { if (activity is MainActivity) visible.value += 1 }
            override fun onActivityStopped(activity: Activity) { if (activity is MainActivity) visible.value = (visible.value - 1).coerceAtLeast(0) }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    @Synchronized
    fun start(context: Context) {
        val app = context.applicationContext
        Island.start(app)
        // The Play edition neither notifies nor works in the background.
        if (watching || BuildConfig.HERMES_PLAY_EDITION) return
        watching = true
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            var before = emptySet<String>()
            combine(Island.cards, visible, Island.enabled, holding) { cards, shown, on, hold -> Triple(cards, shown > 0, on || hold) }.conflate().collect { (cards, shown, on) ->
                if (shown || !on) {
                    clear(app)
                    before = cards.filter { !it.live }.map { it.id }.toSet()
                    waved = false
                } else {
                    delay(SETTLE_MS)
                    if (visible.value == 0) {
                        show(app, Island.cards.value, before)
                        before = Island.cards.value.filter { !it.live }.map { it.id }.toSet()
                    }
                }
            }
        }
    }

    private fun manager(context: Context) = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun clear(context: Context) {
        IslandService.letGo(context)
        manager(context).run { cancel(WORK_ID); cancel(ASK_ID); cancel(DONE_ID) }
    }

    internal fun allowed(context: Context) = BuildConfig.HERMES_PLAY_EDITION || Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** [told] are the endings already shown, here or in the app. */
    internal fun show(context: Context, cards: List<IslandCard>, told: Set<String>) {
        val words = Island.words(context)
        val manager = manager(context)
        ensureChannels(manager, words)
        val live = cards.filter { it.live }
        if (live.isEmpty() && holding.value) {
            IslandService.keepAlive(context)
        } else if (live.isEmpty()) {
            waved = false
            IslandService.letGo(context)
            manager.cancel(WORK_ID)
        } else {
            // The chat and its questions live in this process, which Android would otherwise put to sleep.
            if (live.any { it.handle is IslandHandle.ChatTurn || it.handle is IslandHandle.Change }) IslandService.keepAlive(context)
            if (allowed(context) && !waved) manager.notify(WORK_ID, workNotice(context, cards, words))
        }
        if (!allowed(context)) return
        val asking = cards.firstOrNull { it.mood == IslandMood.NeedsYou }
        if (asking == null) manager.cancel(ASK_ID) else manager.notify(ASK_ID, askNotice(context, asking, words))
        // A routine's result has its own notification; a chat's ending is told here.
        cards.firstOrNull { !it.live && it.target is IslandTarget.Chat && it.id !in told }?.let { manager.notify(DONE_ID, doneNotice(context, it)) }
    }

    internal fun workNotice(context: Context, cards: List<IslandCard>, words: IslandWords): Notification {
        val card = cards.firstOrNull { it.mood == IslandMood.Working } ?: cards.firstOrNull { it.live }
        val others = cards.count { it.live } - 1
        val asked = cards.any { it.mood == IslandMood.NeedsYou }
        return NotificationCompat.Builder(context, WORK_CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_agent)
            .setContentTitle(card?.title?.ifBlank { null } ?: words.running)
            .setContentText(listOfNotNull(card?.line, words.more(others).takeIf { others > 0 }).joinToString(" · "))
            .setStyle(NotificationCompat.ProgressStyle().setProgressIndeterminate(true))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            // One chip at a time: a question takes it.
            .setRequestPromotedOngoing(!asked)
            .setWhen(card?.sinceMs ?: System.currentTimeMillis())
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openIntent(context, card?.target, WORK_ID))
            .setDeleteIntent(signal(context, IslandReceiver.WAVED, 1))
            .build()
    }

    internal fun askNotice(context: Context, card: IslandCard, words: IslandWords): Notification {
        val text = listOf(card.subject, card.detail).filter { it.isNotBlank() }.joinToString("\n").ifBlank { card.line }
        val builder = NotificationCompat.Builder(context, ASK_CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_agent)
            .setContentTitle(card.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText("OK?")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openIntent(context, card.target, ASK_ID))
        if (card.answerable) {
            // Never from a locked phone: whoever holds it would decide for the person.
            fun action(name: String, label: String, code: Int) = NotificationCompat.Action.Builder(0, label, signal(context, name, code, card.handle))
                .setAuthenticationRequired(true).build()
            builder.addAction(action(IslandReceiver.REJECT, words.reject, 2)).addAction(action(IslandReceiver.ACCEPT, words.accept, 3))
        }
        return builder.build()
    }

    private fun doneNotice(context: Context, card: IslandCard) = NotificationCompat.Builder(context, WORK_CHANNEL)
        .setSmallIcon(R.drawable.ic_nav_agent)
        .setContentTitle("${card.line} · ${card.title}")
        .setContentText(card.detail)
        .setStyle(NotificationCompat.BigTextStyle().bigText(card.detail))
        .setAutoCancel(true)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setContentIntent(openIntent(context, card.target, DONE_ID))
        .build()

    private fun openIntent(context: Context, target: IslandTarget?, code: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        when (target) {
            is IslandTarget.Chat -> intent.setAction(ACTION_OPEN_CHAT).putExtra(EXTRA_CONVERSATION, target.conversationId)
            is IslandTarget.Automation -> intent.setAction(Automations.ACTION_OPEN)
                .putExtra(Automations.EXTRA_OWNER, target.ownerId).putExtra(Automations.EXTRA_ROUTINE, target.routine)
            else -> Unit
        }
        return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun signal(context: Context, name: String, code: Int, handle: IslandHandle? = null): PendingIntent {
        val intent = Intent(context, IslandReceiver::class.java).setAction(name)
        when (handle) {
            is IslandHandle.Change -> intent.putExtra(IslandReceiver.CHANGE, handle.changeId)
            is IslandHandle.RunStep -> intent.putExtra(IslandReceiver.RUN, handle.runId).putExtra(IslandReceiver.NODE, handle.nodeId)
            else -> Unit
        }
        return PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun ensureChannels(manager: NotificationManager, words: IslandWords) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        manager.createNotificationChannel(NotificationChannel(WORK_CHANNEL, words.channelWork, NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(ASK_CHANNEL, words.channelAsks, NotificationManager.IMPORTANCE_HIGH))
    }
}

/** The answers given on the notification, and its being swiped away. */
class IslandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == WAVED) {
            IslandNotice.waved = true
            return
        }
        val yes = when (intent.action) {
            ACCEPT -> true
            REJECT -> false
            else -> return
        }
        val handle = intent.getStringExtra(CHANGE)?.let { IslandHandle.Change(it) }
            ?: IslandHandle.RunStep(intent.getStringExtra(RUN) ?: return, intent.getStringExtra(NODE) ?: return, yesOrNo = true)
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Island.answer(app, handle, yes)
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        const val ACCEPT = "com.mobilefork.hermesagent.ISLAND_ACCEPT"
        const val REJECT = "com.mobilefork.hermesagent.ISLAND_REJECT"
        const val WAVED = "com.mobilefork.hermesagent.ISLAND_WAVED"
        const val CHANGE = "change"
        const val RUN = "run"
        const val NODE = "node"
    }
}

/** Keeps the chat's turn going while another app is open; its notification is the island's own. */
class IslandService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val words = Island.words(this)
        IslandNotice.ensureChannels(getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager, words)
        val cards = Island.cards.value
        val notice = IslandNotice.workNotice(this, cards, words)
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(IslandNotice.WORK_ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(IslandNotice.WORK_ID, notice)
        }.isSuccess
        active = started
        // The work ended, or the person came back, in the moment between asking for the service and its start.
        if (!started || (cards.none { it.live } && !IslandNotice.holding.value) || IslandNotice.appOnScreen) stopSelf()
        return START_NOT_STICKY
    }

    /** Android's daily limit for this kind of service was reached. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        active = false
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var active = false

        fun keepAlive(context: Context) {
            if (!active) runCatching { ContextCompat.startForegroundService(context, Intent(context, IslandService::class.java)) }
        }

        /** One asked for but not yet started ends itself: Android punishes stopping it before it has shown its notification. */
        fun letGo(context: Context) {
            if (active) context.stopService(Intent(context, IslandService::class.java))
        }
    }
}
