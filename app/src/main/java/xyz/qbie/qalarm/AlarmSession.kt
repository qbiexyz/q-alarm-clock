package xyz.qbie.qalarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.core.net.toUri
import androidx.core.content.edit
import android.provider.Settings

internal const val CHANNEL = "probe"
internal const val STOP = "xyz.qbie.qalarm.STOP"
internal const val RUN_ID = "due"

// Activity and service share the same main thread. Only the one-shot schedule and last
// observation survive process death. Never recreate a ringing state from disk.
internal object Live {
    var id = 0L
    var sampled = false
    var route = ""
    var detail = ""
}

internal class AlarmSession(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("probe", Context.MODE_PRIVATE)
    private val alarms = requireNotNull(app.getSystemService(AlarmManager::class.java))
    private val notifications = requireNotNull(app.getSystemService(NotificationManager::class.java))
    val audio = requireNotNull(app.getSystemService(AudioManager::class.java))

    val due get() = prefs.getLong(RUN_ID, 0L)
    val level get() = prefs.getInt("level", 25).coerceIn(10, 100)
    val canSchedule get() = alarms.canScheduleExactAlarms()
    val canNotify get() = notifications.areNotificationsEnabled() &&
        notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    private val boot get() = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)

    fun createChannel() {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, tr(R.string.speaker_test), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                description = tr(R.string.probe_channel_info)
            }
        )
    }

    fun openApp(): PendingIntent = PendingIntent.getActivity(
        app, 0, Intent(app, ProbeActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    fun command(id: Long, stop: Boolean = false) = Intent(app, RingService::class.java).apply {
        action = if (stop) STOP else "xyz.qbie.qalarm.PLAY"
        data = "qalarm://probe/$id".toUri()
        putExtra(RUN_ID, id)
    }

    private fun operation(id: Long) = PendingIntent.getForegroundService(
        app, 0, command(id), PendingIntent.FLAG_IMMUTABLE
    )

    fun begin(delayed: Boolean, requestedLevel: Int) {
        if (due != 0L || Live.id != 0L) return
        val id = System.currentTimeMillis() + if (delayed) WINDOW_MS else 0L
        prefs.edit {
            putLong(RUN_ID, id)
            putInt("boot", boot)
            putInt("level", requestedLevel.coerceIn(10, 100))
        }
        try {
            if (delayed) {
                if (!alarms.userAlarm(id, openApp(), operation(id))) {
                    finish(tr(R.string.cannot_schedule), tr(R.string.check_exact))
                    return
                }
            } else {
                app.startForegroundService(command(id))
            }
        } catch (_: RuntimeException) {
            finish(tr(R.string.not_started), tr(R.string.failed_test))
        }
    }

    fun stop() {
        val id = due
        if (id != 0L) {
            prefs.edit { remove(RUN_ID) }
            val pending = operation(id)
            alarms.cancel(pending)
            pending.cancel()
        }
        // An unclaimed start might still be in transit. Invalidate its ID and
        // let the service acknowledge the foreground start before stopping.
        if (Live.id != 0L) app.stopService(Intent(app, RingService::class.java))
    }

    fun claim(id: Long): Boolean {
        if (id == 0L || due != id || Live.id != 0L) return false
        if (!valid(id)) {
            finish(tr(R.string.test_missed), tr(R.string.test_timed_out))
            return false
        }
        if (app.clock.state.queue.isNotEmpty()) {
            finish(tr(R.string.test_skipped), tr(R.string.already_ringing))
            return false
        }
        Live.id = id
        Live.sampled = false
        Live.route = tr(R.string.detecting)
        Live.detail = tr(R.string.test_max)
        prefs.edit {
            remove(RUN_ID)
            putBoolean("english", englishUi)
            putString("route", tr(R.string.test_interrupted))
            putString("detail", tr(R.string.test_retry))
        }
        return true
    }

    fun finish(route: String, detail: String) {
        val time = java.time.LocalTime.now().format(hm)
        prefs.edit {
            remove(RUN_ID)
            putBoolean("english", englishUi)
            putString("route", route)
            putString("detail", "$time　$detail")
        }
        Live.id = 0L
    }

    private fun valid(id: Long) = withinWindow(id, System.currentTimeMillis()) &&
        prefs.getInt("boot", -1) == boot

    fun reconcile() {
        val id = due
        // Force-stop can invalidate the OS alarm without removing app preferences.
        if (id <= System.currentTimeMillis() || Live.id != 0L) return
        val pending = PendingIntent.getForegroundService(
            app, 0, command(id), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending == null) finish(tr(R.string.test_invalid), tr(R.string.test_removed))
    }

    fun outputs(): List<AudioDeviceInfo> = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .filterNot {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE ||
                it.type == AudioDeviceInfo.TYPE_TELEPHONY
        }

    fun snapshot(): TestState {
        val running = Live.id != 0L
        if (!running && due != 0L && !valid(due)) {
            stop()
            finish(tr(R.string.test_expired), tr(R.string.test_expired_hint))
        }
        val volume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val issue = when {
            volume == 0 -> tr(R.string.alarm_muted)
            !canSchedule -> tr(R.string.allow_alarms)
            !canNotify -> tr(R.string.allow_notices)
            else -> ""
        }
        val sameLanguage = prefs.getBoolean("english", false) == englishUi
        val previous = prefs.getString("route", null)
        return TestState(
            running, secondsLeft(due, System.currentTimeMillis()),
            routes(outputs().map { it.type }),
            if (running) Live.route else previous?.let { if (sameLanguage) it else localizedRoute(it) } ?: tr(R.string.untested),
            if (running) Live.detail else if (sameLanguage) prefs.getString("detail", null).orEmpty() else "",
            issue, volume, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), level
        )
    }
}
