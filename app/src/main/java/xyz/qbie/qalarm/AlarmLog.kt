package xyz.qbie.qalarm

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.snapshotFlow
import androidx.core.database.sqlite.transaction
import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

internal const val STOP_METHOD = "stop_method"
internal enum class StopMethod { SLIDE, VOLUME }

internal enum class AlarmEvent(val label: Int) {
    RING(R.string.check16_started),
    STOP(R.string.check16_stopped),
    SLIDE(R.string.check16_slide),
    VOLUME(R.string.check16_volume),
    SNOOZE(R.string.check16_snoozed),
    TIMEOUT(R.string.check16_timeout),
    GROUP(R.string.check16_group),
    SKIP(R.string.check16_skipped),
    BACKUP(R.string.check16_backup),
    GROUP_SKIP(R.string.check16_group_skip),
    RESTORE(R.string.q15_restored),
    MISSED(R.string.test_missed),
}

// Keep a narrow, separate record. Neither the Signal nor the Book is serialized here.
internal data class AlarmEntry(
    val event: AlarmEvent,
    val time: Long,
    val scheduled: Long,
    val title: String,
    val quickNap: Boolean,
    val route: String = "",
)

internal fun Signal.entry(event: AlarmEvent, time: Long) =
    AlarmEntry(event, time, at, if (quickNap) "" else title, quickNap)

internal fun Signal.answerEntry(key: String?, action: Answer?, method: String?, current: Signal?,
    now: Long): AlarmEntry? {
    // Ignore a repeated button press or an action for a previous queue head.
    if (timer || key != this.key || current?.key == key || action == null) return null
    return entry(when (action) {
        Answer.NAP -> AlarmEvent.SNOOZE
        Answer.GROUP -> AlarmEvent.GROUP
        Answer.TIMEOUT -> AlarmEvent.TIMEOUT
        Answer.STOP -> when (method) {
            StopMethod.SLIDE.name -> AlarmEvent.SLIDE
            StopMethod.VOLUME.name -> AlarmEvent.VOLUME
            else -> AlarmEvent.STOP
        }
    }, now)
}

private fun ClockData.activeSlot(s: Slot, now: Long, zone: ZoneId): Slot? {
    val alarm = book.alarm(s.alarm) ?: return null
    return slotOn(alarm, book.group(alarm.group), s.day, now, zone)
}

internal fun ClockData.pendingSkips(now: Long, zone: ZoneId): Map<Pair<String, Long>, Slot> = buildMap {
    for (s in skipped) if (s.at > now) put(s.alarm to s.day, s)
    if (book.alarms.none { it.rules.skips.isNotEmpty() } && book.groups.none { it.rules.skips.isNotEmpty() })
        return@buildMap
    for (change in adjustments(now, zone)) {
        if (change.kind != Kind.SKIP) continue
        for (s in change.entries) {
            // A per-alarm force can override a group exception on the same date.
            if (activeSlot(s, now, zone) == null)
                put(s.alarm to s.day, s.copy(manual = true, batch = change.group))
        }
    }
}

// Compare occurrence identities, never the projected wall time. A timezone change
// or a move of a skipped alarm must not look like a new skip.
internal fun historyChanges(old: ClockData, next: ClockData, now: Long,
    zone: ZoneId = ZoneId.systemDefault()): List<AlarmEntry> = buildList {
    fun log(signal: Signal?, event: AlarmEvent) {
        if (signal != null && !signal.timer) add(signal.entry(event, now))
    }
    if (old.skipped != next.skipped || old.book != next.book) {
        val before = old.pendingSkips(now, zone)
        val after = next.pendingSkips(now, zone)
        for ((key, s) in after) {
            if (key in before || old.activeSlot(s, now, zone) == null) continue
            log(next.signalFor(s), when {
                s.batch -> AlarmEvent.GROUP_SKIP
                s.manual -> AlarmEvent.SKIP
                else -> AlarmEvent.BACKUP
            })
        }
        for ((key, s) in before) {
            if (key in after) continue
            val restored = next.activeSlot(s, now, zone) ?: continue
            log(next.signalFor(restored), AlarmEvent.RESTORE)
        }
    }
    val head = old.queue.firstOrNull()
    val today = now.atZoneOf(zone).toLocalDate().toEpochDay()
    if (head != null && head.group.isNotEmpty() && next.queue.firstOrNull()?.key != head.key &&
        old.book.group(head.group)?.mutedDay != today && next.book.group(head.group)?.mutedDay == today) {
        // “Dismiss group today” also clears queued rings and independent snoozes.
        val others = old.slots.mapNotNull(old::signalFor) + old.naps + old.queue.drop(1)
        for (s in others) {
            if (s.group == head.group && s.at.atZoneOf(zone).toLocalDate().toEpochDay() == today)
                log(s, AlarmEvent.GROUP_SKIP)
        }
    } else if (old.book == next.book && old.queue == next.queue && old.naps != next.naps) {
        // Explicit skip/undo of a snooze or quick nap never creates a Slot.
        for (s in old.naps) {
            if (s.at > now && next.naps.none { it.key == s.key }) log(s, AlarmEvent.SKIP)
        }
    }
    if (next.warning == "missed_alarm" && old.nextWall() != next.nextWall()) {
        val expired = now - 10 * MINUTE
        for (s in old.slots) if (s.at <= expired) log(old.signalFor(s), AlarmEvent.MISSED)
        for (s in old.naps) if (s.at <= expired) log(s, AlarmEvent.MISSED)
    }
}

internal fun historyCutoff(now: Long): Long = now - 30 * 24 * 60 * MINUTE

// Serialize the small local writes off the alarm and UI threads. Use direct-boot
// storage for pre-unlock rings and noBackupFilesDir to exclude device transfers.
private val historyIO = Dispatchers.IO.limitedParallelism(1)
private val writer = CoroutineScope(SupervisorJob() + historyIO)
internal val historyRevision = MutableStateFlow(0L)

private fun Context.historyFile() =
    File(createDeviceProtectedStorageContext().noBackupFilesDir, "alarm-history.db")

private fun <T> Context.historyDb(block: SQLiteDatabase.() -> T): T =
    SQLiteDatabase.openOrCreateDatabase(historyFile(), null).use { db ->
        db.execSQL("CREATE TABLE IF NOT EXISTS events " +
            "(time INTEGER, scheduled INTEGER, event TEXT, title TEXT, nap INTEGER, route TEXT, session TEXT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS by_time ON events(time)")
        db.delete("events", "time < ?", arrayOf(historyCutoff(System.currentTimeMillis()).toString()))
        db.block()
    }

private fun SQLiteDatabase.addEntry(row: AlarmEntry, session: String = "") {
    execSQL("INSERT INTO events(time,scheduled,event,title,nap,route,session) VALUES (?,?,?,?,?,?,?)",
        arrayOf<Any>(row.time, row.scheduled, row.event.name, row.title, if (row.quickNap) 1 else 0, row.route, session))
}

private fun Context.persistHistory(write: Context.() -> Unit) {
    val app = applicationContext
    writer.launch {
        // Storage faults must never interrupt audio, rescheduling, or dismissal.
        runCatching { app.write() }.onSuccess { historyRevision.value++ }
    }
}

internal fun pruneAlarmHistory(app: Context) {
    app.persistHistory { if (historyFile().exists()) historyDb {} }
}

internal fun recordHistoryChanges(app: Context, old: ClockData, next: ClockData) {
    if (old.skipped == next.skipped && old.naps == next.naps && old.queue == next.queue &&
        old.book == next.book && next.warning != "missed_alarm") return
    app.persistHistory {
        val entries = historyChanges(old, next, next.savedWall)
        if (entries.isNotEmpty()) historyDb { transaction { entries.forEach { addEntry(it) } } }
    }
}

internal fun Context.recordAnswer(entry: AlarmEntry) {
    persistHistory { historyDb { addEntry(entry) } }
}

// One row per playback. Update its last Android-reported route when it changes.
internal class RingHistory(private val app: Context, signal: Signal) {
    private val session = uid()
    private var last = ""

    init {
        val row = signal.entry(AlarmEvent.RING, System.currentTimeMillis())
        app.persistHistory { historyDb { addEntry(row, session) } }
    }

    private val observer = CoroutineScope(Dispatchers.Main.immediate).launch {
        snapshotFlow { app.clock.output }.collect { reported(it) }
    }

    private fun reported(route: String) {
        if (route.isBlank() || route == last) return
        last = route
        app.persistHistory {
            historyDb { execSQL("UPDATE events SET route=? WHERE session=?", arrayOf(route, session)) }
        }
    }

    fun close() {
        observer.cancel()
        // On a locked, cold start there may be no Compose frame before dismissal.
        reported(app.clock.output)
    }
}

internal suspend fun Context.clearAlarmHistory(): Boolean = withContext(historyIO) {
    runCatching {
        historyDb { delete("events", null, null) }
        historyRevision.value++
    }.isSuccess
}

internal suspend fun Context.readAlarmHistory(): List<AlarmEntry>? = withContext(historyIO) {
    runCatching {
        historyDb {
            rawQuery("SELECT time, scheduled, event, title, nap, route FROM events ORDER BY time DESC, rowid DESC",
                null).use { rows ->
                buildList {
                    while (rows.moveToNext()) {
                        val event = AlarmEvent.entries.find { it.name == rows.getString(2) } ?: continue
                        add(AlarmEntry(event, rows.getLong(0), rows.getLong(1), rows.getString(3),
                            rows.getInt(4) != 0, rows.getString(5)))
                    }
                }
            }
        }
    }.getOrNull()
}
