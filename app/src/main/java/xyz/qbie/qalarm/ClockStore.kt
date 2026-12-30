package xyz.qbie.qalarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.net.toUri

class ClockApp : Application() {
    internal val store by lazy { ClockStore(this) }
    internal val weather by lazy { Weather(this) }

    override fun onCreate() {
        super.onCreate()
        initDisplay(this)
        pruneAlarmHistory(this)
        // Time-format changes do not always send ACTION_TIME_CHANGED (e.g. multi-window).
        contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.TIME_12_24),
            false, object : android.database.ContentObserver(android.os.Handler(mainLooper)) {
                override fun onChange(selfChange: Boolean) = syncDisplay()
            })
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        syncDisplay()
    }

    // Formatting must not move an alarm, restart playback, or reset an elapsed timer.
    internal fun syncDisplay(force: Boolean = false) {
        if (updateDisplay(this) || force) {
            val data = store.state
            runCatching {
                store.notices.channels()
                store.notices.refresh(data, data, true)
                store.notices.updateRinging(data)
            }
            runCatching { MorningWidget.render(this, data) }
        }
    }
}

internal val Context.clock: ClockStore get() = (applicationContext as ClockApp).store

// On minSdk 33 this alarm app uses USE_EXACT_ALARM. Lint 32.5.3's generic
// PermissionDetector only recognizes SCHEDULE_EXACT_ALARM here. Keep the
// runtime gate, SecurityException handling and ManifestTest together.
@SuppressLint("MissingPermission")
internal fun AlarmManager.userAlarm(at: Long?, show: PendingIntent, operation: PendingIntent): Boolean {
    if (at == null || !canScheduleExactAlarms()) {
        cancel(operation)
        return at == null
    }
    return try {
        setAlarmClock(AlarmManager.AlarmClockInfo(at, show), operation)
        true
    } catch (_: SecurityException) {
        cancel(operation)
        false
    }
}

internal data class UndoNotice(val text: String, val change: AlarmUndo, val until: Long)

// Activities, receiver and service are in one process. All state transitions are
// serialized by the main looper. Store one snapshot before arming the next pair
// of PendingIntents, including queued and snoozed occurrences.
internal class ClockStore(private val app: Context) {
    private val prefs = app.createDeviceProtectedStorageContext()
        .getSharedPreferences("clock", Context.MODE_PRIVATE)
    private val manager = requireNotNull(app.getSystemService(AlarmManager::class.java))
    private val boot get() = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)
    val notices = ClockNotices(app)
    val exact get() = manager.canScheduleExactAlarms()
    var state by mutableStateOf(load())
        private set
    var audible by mutableStateOf("")
    var output by mutableStateOf("")
    var scheduleFailed by mutableStateOf(false)
        private set
    var pendingUndo by mutableStateOf<UndoNotice?>(null)
        private set
    var folded by mutableStateOf(prefs.getStringSet("folded", null).orEmpty().toSet())
        private set

    var offLast by mutableStateOf(prefs.getBoolean("offLast", false))
        private set

    fun sortOffLast(value: Boolean) {
        offLast = value
        prefs.edit { putBoolean("offLast", value) }
    }

    fun fold(id: String) {
        val ids = state.book.groups.map { it.id }.toSet()
        folded = (if (id in folded) folded - id else folded + id).intersect(ids)
        prefs.edit { putStringSet("folded", folded) }
    }

    private fun load(): ClockData = runCatching {
        prefs.getString("snapshot", null)?.let { clockJson.decodeFromString<ClockData>(it) } ?: ClockData()
    }.getOrElse { ClockData(warning = "read_error") }

    private fun event(timer: Boolean): PendingIntent {
        val route = if (timer) "timer" else "alarm"
        val command = Intent(app, RingingService::class.java).setAction(DUE)
            .setData("qalarm://due/$route".toUri())
        return PendingIntent.getForegroundService(app, 0, command, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun arm(data: ClockData, replay: Boolean) {
        val wallEvent = event(false)
        val timerEvent = event(true)
        val nextWall = if (replay) System.currentTimeMillis() + 500 else data.nextWall()
        // Keep countdowns monotonic. Convert only at the AlarmManager boundary
        // so two user-selected deadlines can both wake the device during Doze.
        val nextTimer = data.nextTimer()?.let {
            System.currentTimeMillis() + (it - SystemClock.elapsedRealtime()).coerceAtLeast(1)
        }
        val alarmOk = manager.userAlarm(nextWall, app.openClock(0), wallEvent)
        val timerOk = manager.userAlarm(nextTimer, app.openClock(2), timerEvent)
        check(alarmOk && timerOk)
    }

    private fun save(value: ClockData, force: Boolean = false, delivering: Boolean = false, logChanges: Boolean = true) {
        val old = state
        if (old.book != value.book || old.naps != value.naps || old.skipped != value.skipped ||
            old.queue != value.queue) pendingUndo = null
        val next = value.copy(boot = boot, savedWall = System.currentTimeMillis(),
            savedElapsed = SystemClock.elapsedRealtime())
        prefs.edit { putString("snapshot", clockJson.encodeToString(next)) }
        state = next
        if (logChanges) recordHistoryChanges(app, old, next)
        val replay = !delivering && next.queue.isNotEmpty() && audible.isEmpty()
        if (force || replay || scheduleFailed || old.nextWall() != next.nextWall() ||
            old.nextTimer() != next.nextTimer()) {
            scheduleFailed = runCatching { arm(next, replay) }.isFailure
        }
        runCatching { notices.refresh(old, next, force) }
        if (force || old.nextWall() != next.nextWall() ||
            (old.book != next.book || old.skipped != next.skipped) &&
            (old.nextAlarm()?.title != next.nextAlarm()?.title ||
                old.hasUpcomingChanges(old.savedWall) != next.hasUpcomingChanges(next.savedWall))) {
            runCatching { MorningWidget.render(app, next) }
        }
        if (!delivering && audible.isNotBlank() && next.queue.firstOrNull()?.key != audible) {
            if (next.queue.isEmpty()) app.stopService(Intent(app, RingingService::class.java))
            else app.startService(Intent(app, RingingService::class.java).setAction(DUE))
        }
    }

    fun recover(recalculate: Boolean = false) {
        val wall = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val data = state.rebase(boot, wall, elapsed).restore(wall, elapsed, recalculate, audible.isEmpty())
        save(data, force = true)
    }

    fun deliver(key: String?, answer: Answer?) {
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        var data = state.rebase(boot, now, elapsed)
            .freshQueue(now, audible.isEmpty()).collectDue(now, elapsed)
        if (key != null && answer != null) data = data.answer(key, answer, now)
        save(data, force = true, delivering = true)
    }

    fun changeBook(reset: Set<String> = emptySet(), logChanges: Boolean = true, change: (Book) -> Book) {
        val wall = System.currentTimeMillis()
        val current = state.collectDue(wall, SystemClock.elapsedRealtime())
        save(current.updated(change(current.book), wall, reset), logChanges = logChanges)
    }

    fun action(message: String, change: (ClockData, Long) -> ClockData?) {
        val wall = System.currentTimeMillis()
        val current = state.collectDue(wall, SystemClock.elapsedRealtime())
        val next = change(current, wall)
        if (next == null) app.message(tr(R.string.restore_error))
        if (next != null || current != state) save(next ?: current)
        if (next != null && next != current && current.queue == next.queue) {
            pendingUndo = UndoNotice(message, AlarmUndo(current, next), SystemClock.elapsedRealtime() + 6000)
        }
    }

    fun editBook(message: String, reset: Set<String> = emptySet(), change: (Book) -> Book) {
        action(message) { current, wall -> current.updated(change(current.book), wall, reset) }
    }

    fun finishUndo(notice: UndoNotice, restore: Boolean) {
        if (pendingUndo !== notice) return
        pendingUndo = null
        if (!restore || SystemClock.elapsedRealtime() > notice.until) return
        val now = System.currentTimeMillis()
        val current = state.collectDue(now, SystemClock.elapsedRealtime())
        val prior = notice.change.restore(current, now)
        if (prior == null) app.message(tr(R.string.restore_error))
        save(prior ?: current)
    }

    fun restoreSkipped(slot: Slot): Boolean {
        val now = System.currentTimeMillis()
        val current = state.collectDue(now, SystemClock.elapsedRealtime())
        val next = current.restoreSkipped(slot, now)
        save(next)
        // Only conditional backups need a persisted exemption after restoration.
        return slot in current.skipped && slot.at > now && slot !in next.skipped
    }

    fun changeWatch(watch: Watch) = save(state.copy(watch = watch))

    fun changeTimers(original: List<TimerItem>, revised: List<TimerItem>) {
        val current = state.collectDue(System.currentTimeMillis(), SystemClock.elapsedRealtime())
        val kept = mergeTimers(current.timers, original, revised)
        save(current.copy(timers = kept))
    }

    fun cancelNap(key: String) = action(tr(R.string.q15_canceled)) { data, _ ->
        data.copy(naps = data.naps.filterNot { it.key == key })
    }

    fun warn(text: String) {
        if (state.warning != text) save(state.copy(warning = text))
    }
}

class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // AlarmManager, not a media service, handles restoration at locked boot.
        if (intent.action == Intent.ACTION_LOCALE_CHANGED || intent.action == Intent.ACTION_TIME_CHANGED) {
            (context.applicationContext as ClockApp).syncDisplay(force = true)
            if (intent.action == Intent.ACTION_LOCALE_CHANGED) return
        }
        context.clock.recover(intent.action == Intent.ACTION_TIMEZONE_CHANGED)
    }
}
