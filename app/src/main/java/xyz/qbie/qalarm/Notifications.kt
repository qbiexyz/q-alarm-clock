package xyz.qbie.qalarm

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

internal const val RING_CHANNEL = "alarms"
internal const val LIVE_CHANNEL = "live"
internal const val PAGE = "page"
internal const val SIGNAL_KEY = "key"
internal const val RING_ID = 2
internal const val PROBE_ID = 1
internal const val DUE = "xyz.qbie.qalarm.DUE"
private const val IMMUTABLE = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
private const val WATCH_ID = 4
private const val TIMER_ID = 5

// AlarmManager can deliver a getForegroundService() command after cancellation
// or just as another reminder takes priority. Even an immediate stopSelf()
// without promotion can terminate the entire process, including its real alarm.
internal fun Service.discardForegroundRequest(channel: String, id: Int, startId: Int) {
    val notice = NotificationCompat.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_alarm)
        .setContentTitle(tr(R.string.app_name))
        .setSilent(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
        .build()
    startForeground(id, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    stopForeground(Service.STOP_FOREGROUND_REMOVE)
    stopSelf(startId)
}

internal fun Context.openClock(page: Int): PendingIntent = PendingIntent.getActivity(this, page + 10,
    Intent(this, MainActivity::class.java).putExtra(PAGE, page)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), IMMUTABLE)

internal fun Context.ringScreen() = Intent(this, RingingActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

internal fun Context.reply(key: String, answer: Answer) = Intent(this, RingingService::class.java)
    .setAction(answer.name).setData("qalarm://answer/$key".toUri()).putExtra(SIGNAL_KEY, key)

internal fun ringInApp(resumed: Int, interactive: Boolean, locked: Boolean): Boolean =
    resumed > 0 && interactive && !locked

internal class ClockNotices(private val app: Context) {
    private val manager = requireNotNull(app.getSystemService(NotificationManager::class.java))
    private var resumed = 0

    // Each resumed screen either displays the queue or opens RingingActivity.
    // Count instead of holding references, including during multi-window use.
    fun track(owner: LifecycleOwner) {
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) { resumed++ }
            override fun onPause(owner: LifecycleOwner) { resumed-- }
        })
    }

    val enabled get() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(RING_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    val highPriority get() = (manager.getNotificationChannel(RING_CHANNEL)?.importance
        ?: NotificationManager.IMPORTANCE_HIGH) >= NotificationManager.IMPORTANCE_HIGH
    val liveEnabled get() = manager.getNotificationChannel(LIVE_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    val fullScreen get() = Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()

    init { channels() }

    fun channels() {
        manager.createNotificationChannels(listOf(
            NotificationChannel(RING_CHANNEL, tr(R.string.ring_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(LIVE_CHANNEL, tr(R.string.live_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            }
        ))
    }

    fun ringing(head: Signal, size: Int, snooze: Int): Notification {
        val show = PendingIntent.getActivity(app, 40, app.ringScreen(), IMMUTABLE)
        fun action(answer: Answer) = PendingIntent.getService(app, 0, app.reply(head.key, answer), IMMUTABLE)
        val inApp = ringInApp(resumed,
            app.getSystemService(PowerManager::class.java)?.isInteractive == true,
            app.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false)
        val prefix = if (head.timer) tr(R.string.timer_done)
            else if (head.snoozed && !head.quickNap) tr(R.string.snooze) else tr(R.string.alarm)
        val summary = queueLabel("$prefix  ${head.at.atZoneOf().format(hm)}", size)
        return NotificationCompat.Builder(app, RING_CHANNEL)
            .setSmallIcon(R.drawable.ic_alarm)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentTitle(head.displayTitle)
            .setContentText(head.note.ifBlank { summary })
            .apply {
                if (head.note.isNotBlank()) {
                    setSubText(summary)
                    setStyle(NotificationCompat.BigTextStyle().bigText(head.note))
                }
            }
            .setWhen(head.at)
            .setContentIntent(show)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .apply {
                // Avoid a persistent heads-up panel over our own controls. This
                // affects notification presentation only, never AlarmSound.
                if (inApp) setSilent(true) else setFullScreenIntent(show, true)
                if (!head.timer) addAction(0, tr(R.string.snooze_for, snooze), action(Answer.NAP))
                if (head.timer) addAction(0, tr(R.string.stop), action(Answer.STOP))
                else addAction(0, tr(R.string.tools15_open_alarm), show)
            }.build()
    }

    fun updateRinging(data: ClockData) {
        val head = data.queue.firstOrNull() ?: return
        if (app.clock.audible != head.key || !enabled ||
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        manager.notify(RING_ID, ringing(head, data.queue.size, data.book.snooze))
    }

    private fun live(title: String, stamp: Long, timer: TimerItem? = null, boot: Int = -1): Notification {
        val running = timer == null || timer.end > 0
        val elapsed = SystemClock.elapsedRealtime()
        return Notification.Builder(app, LIVE_CHANNEL)
            .setSmallIcon(R.drawable.ic_alarm)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setContentTitle(title)
            .setContentIntent(app.openClock(if (timer == null) 1 else 2))
            .setShowWhen(running)
            .setOngoing(running)
            .setOnlyAlertOnce(true)
            .apply {
                if (running) {
                    setWhen(System.currentTimeMillis() + stamp - elapsed)
                    setUsesChronometer(true)
                    setChronometerCountDown(timer != null)
                }
                if (timer != null) {
                    fun control(action: TimerAction, label: Int, icon: Int) {
                        addAction(Notification.Action.Builder(Icon.createWithResource(app, icon),
                            tr(label), app.timerAction(timer, boot, action)).build())
                    }
                    if (running) {
                        control(TimerAction.PAUSE, R.string.tools14_pause, android.R.drawable.ic_media_pause)
                    } else {
                        setContentText(tr(R.string.tools15_paused_time, countdownDigits(timer.remaining)))
                        control(TimerAction.RESUME, R.string.tools14_resume, android.R.drawable.ic_media_play)
                    }
                    if (timer.leftAt(elapsed) in 1L..(MAX_TIMER_MS - 60_000L)) {
                        control(TimerAction.ADD_MINUTE, R.string.tools14_plus_minute, android.R.drawable.ic_input_add)
                    }
                }
                if (running && Build.VERSION.SDK_INT >= 36 &&
                    Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
                    setRequestPromotedOngoing(true)
                }
            }
            .build()
    }

    fun refresh(old: ClockData, data: ClockData, force: Boolean) {
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ||
            !manager.areNotificationsEnabled()) {
            manager.cancel(WATCH_ID)
            old.timers.forEach { manager.cancel(it.id, TIMER_ID) }
            return
        }
        if (force || old.watch != data.watch) {
            val watch = data.watch
            if (watch.start == 0L) manager.cancel(WATCH_ID)
            else {
                val label = if (watch.laps.isEmpty()) tr(R.string.watch_tab) else tr(R.string.watch_laps, watch.laps.size + 1)
                manager.notify(WATCH_ID, live(label, watch.start - watch.elapsed))
            }
        }
        val now = SystemClock.elapsedRealtime()
        val started = data.timers.filter { !it.idle && it.leftAt(now) > 0 }
        for (timer in old.timers) {
            if (started.none { it.id == timer.id }) manager.cancel(timer.id, TIMER_ID)
        }
        for (timer in started) {
            if (force || timer !in old.timers) {
                manager.notify(timer.id, TIMER_ID, live(timer.label.ifBlank { tr(R.string.timer_tab) },
                    timer.end, timer, data.boot))
            }
        }
    }
}
