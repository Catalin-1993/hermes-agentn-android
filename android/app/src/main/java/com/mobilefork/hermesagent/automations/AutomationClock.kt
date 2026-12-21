package com.mobilefork.hermesagent.automations

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mobilefork.hermesagent.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** The one alarm Automations keeps: the earliest time anything is due. */
object AutomationAlarm {
    private const val ACTION_DUE = "com.mobilefork.hermesagent.AUTOMATIONS_DUE"

    private fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context.applicationContext, 7_120,
        Intent(context.applicationContext, AutomationReceiver::class.java).setAction(ACTION_DUE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun set(context: Context, at: Long?) {
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (at == null) {
            alarms.cancel(intent(context))
            return
        }
        // Runs also while the phone sleeps; Android may hold it back a few minutes to save battery.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context))
    }

    fun isDue(intent: Intent) = intent.action == ACTION_DUE
}

/** The alarm, a restart of the phone or a change of its clock: whatever is due starts, and the next alarm is set. */
class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val due = AutomationAlarm.isDue(intent)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (due) {
                    // The work goes on after this receiver's few seconds: in the service, else in a job.
                    if (!AutomationService.keepAlive(app)) AutomationJob.schedule(app)
                    Automations.runDue(app)
                } else {
                    Automations.reschedule(app)
                    Automations.runDue(app)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Keeps the app's process alive, with a quiet notification, while a run is working. */
class AutomationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var waiting: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A run may ask the person something while no page of the app is open.
        com.mobilefork.hermesagent.island.IslandNotice.start(this)
        val words = Automations.words(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL, words.notificationChannel, NotificationManager.IMPORTANCE_MIN))
            }
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_agent_automation)
            .setContentTitle(words.runningNotice)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NOTIFICATION_ID, notification)
        }
        if (waiting?.isActive != true) {
            waiting = scope.launch {
                Automations.awaitIdle()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "hermes_automations_running"
        private const val NOTIFICATION_ID = 7_121

        /** False when Android does not let the app start it now (from the background, without an exemption). */
        fun keepAlive(context: Context): Boolean = runCatching {
            ContextCompat.startForegroundService(context, Intent(context, AutomationService::class.java))
        }.isSuccess
    }
}

/** The way a due run keeps working when the service may not start: a job, which Android gives a few minutes. */
class AutomationJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            Automations.runDue(applicationContext)
            Automations.awaitIdle()
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID = 7_122

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            val builder = JobInfo.Builder(JOB_ID, ComponentName(context, AutomationJob::class.java))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setExpedited(true) else builder.setOverrideDeadline(0)
            runCatching { scheduler.schedule(builder.build()) }
        }
    }
}
