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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val CHANNEL = "probe"
internal const val STOP = "xyz.qbie.qalarm.STOP"
internal const val RUN_ID = "due"

// Activity and service share the same main thread. Only the one-shot schedule and last
// observation survive process death. Never recreate a ringing state from disk.
internal object Live {
    var id = 0L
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
            NotificationChannel(CHANNEL, "外放測試", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                description = "在鎖定畫面顯示停止響鈴按鈕"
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
                    finish("無法排程", "請檢查鬧鐘和提醒權限。")
                    return
                }
            } else {
                app.startForegroundService(command(id))
            }
        } catch (_: RuntimeException) {
            finish("未開始", "無法啟動測試，請檢查鬧鐘權限或背景限制。")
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
            finish("未啟動", "排程已逾時，請重新測試。")
            return false
        }
        if (app.clock.state.queue.isNotEmpty()) {
            finish("已略過測試", "鬧鐘或計時器正在響鈴。")
            return false
        }
        Live.id = id
        Live.route = "偵測中"
        Live.detail = "最多響鈴 15 秒"
        prefs.edit {
            remove(RUN_ID)
            putString("route", "測試中斷")
            putString("detail", "上次測試未正常結束，請再試一次。")
        }
        return true
    }

    fun finish(route: String, detail: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.TAIWAN).format(Date())
        prefs.edit {
            remove(RUN_ID)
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
        if (pending == null) finish("已失效", "系統已移除排程，請重新測試。")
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
            finish("已過期", "排程已失效，請重新測試。")
        }
        val volume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val issue = when {
            volume == 0 -> "系統鬧鐘已靜音"
            !canSchedule -> "請允許「鬧鐘和提醒」"
            !canNotify -> "排程需要通知權限"
            else -> ""
        }
        return TestState(
            running, secondsLeft(due, System.currentTimeMillis()),
            routes(outputs().map { it.type }),
            if (running) Live.route else prefs.getString("route", null) ?: "尚未測試",
            if (running) Live.detail else prefs.getString("detail", null) ?: "",
            issue, volume, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), level
        )
    }
}
