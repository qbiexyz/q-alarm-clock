package xyz.qbie.qalarm

import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.serialization.Serializable

internal fun uid() = UUID.randomUUID().toString()
internal const val ALL_DAYS = 127
internal const val MON_FRI = 31
internal const val MINUTE = 60_000L
internal const val ALARM_LIMIT = 256
internal val hm: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
internal fun Long.atZoneOf(zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime =
    Instant.ofEpochMilli(this).atZone(zone)
internal fun clockText(minute: Int): String = LocalTime.of(minute / 60, minute % 60).format(hm)

@Serializable
internal data class Tone(val uri: String = "", val name: String = "晨響提示音")

@Serializable
internal data class Rules(
    val pauseFrom: Long = 0,
    val pauseTo: Long = 0,
    val skips: Set<Long> = emptySet(),
    val forces: Set<Long> = emptySet(),
    val moveDay: Long = 0,
    val minutes: Int = 0,
) {
    fun paused(day: Long) = day in skips || day in pauseFrom..pauseTo
}

@Serializable
internal data class Group(
    val id: String = uid(),
    val name: String,
    val enabled: Boolean = true,
    val taiwan: Boolean = false,
    val rules: Rules = Rules(),
    val tone: Tone? = null,
    val mutedDay: Long = 0,
)

@Serializable
internal data class Alarm(
    val id: String = uid(),
    val minute: Int,
    val name: String = "",
    val group: String = "",
    val enabled: Boolean = true,
    // Monday is bit 0. Zero means one occurrence on the explicit local date.
    val days: Int = 0,
    val date: Long = 0,
    val tone: Tone? = null,
    val vibrate: Boolean = true,
    val rules: Rules = Rules(),
    val lastDay: Long = 0,
    // The after-midnight part of a batch belongs to the previous group date.
    val carry: Int = 0,
    val skipIfStopped: Boolean = false,
    val note: String = "",
)

@Serializable
internal data class Book(
    val groups: List<Group> = emptyList(),
    val alarms: List<Alarm> = emptyList(),
    val cities: List<String> = listOf("Asia/Tokyo", "Europe/London", "America/New_York"),
    val presets: List<Int> = listOf(60, 300, 600, 900),
    val tone: Tone = Tone(),
    val snooze: Int = 5,
    val fade: Int = 0,
) {
    fun group(id: String) = groups.find { it.id == id }
    fun alarm(id: String) = alarms.find { it.id == id }
    fun toneFor(alarm: Alarm) = alarm.tone ?: group(alarm.group)?.tone ?: tone
}

@Serializable
internal data class Slot(val alarm: String, val day: Long, val at: Long)

@Serializable
internal data class Signal(
    val key: String = uid(),
    val at: Long,
    val alarm: String = "",
    val group: String = "",
    val title: String,
    val tone: Tone = Tone(),
    val vibrate: Boolean = true,
    val snoozed: Boolean = false,
    val timer: Boolean = false,
    val note: String = "",
    // Snoozing and moving a ring across midnight must preserve its original group occurrence.
    val groupDay: Long = 0,
)

private fun Book.signal(a: Alarm, slot: Slot, key: String) = Signal(
    key = key, at = slot.at, alarm = a.id, group = a.group, groupDay = slot.day - a.carry,
    title = a.name.ifBlank { group(a.group)?.name ?: "鬧鐘" }, note = a.note,
    tone = toneFor(a), vibrate = a.vibrate,
)

@Serializable
internal data class ClockData(
    val book: Book = Book(),
    val slots: List<Slot> = emptyList(),
    val naps: List<Signal> = emptyList(),
    val queue: List<Signal> = emptyList(),
    val timers: List<TimerItem> = emptyList(),
    val watch: Watch = Watch(),
    val boot: Int = -1,
    val savedWall: Long = 0,
    val savedElapsed: Long = 0,
    val warning: String = "",
    // Runtime decisions belong to an occurrence, not the exported alarm configuration.
    val skipped: List<Slot> = emptyList(),
    val restored: List<Slot> = emptyList(),
) {
    fun nextWall() = listOfNotNull(slots.minOfOrNull { it.at }, naps.minOfOrNull { it.at }).minOrNull()
    fun nextTimer() = timers.filter { it.end > 0 }.minOfOrNull { it.end }
    fun nextAlarm(): Signal? {
        val slot = slots.minByOrNull { it.at }
        val nap = naps.minByOrNull { it.at }
        // Tied regular alarms are queued before snoozes in collectDue.
        if (slot == null || (nap != null && nap.at < slot.at)) return nap
        val alarm = book.alarm(slot.alarm) ?: return nap
        return book.signal(alarm, slot, key = "preview-" + slot.alarm)
    }

    fun plan(now: Long, zone: ZoneId = ZoneId.systemDefault()): ClockData {
        // A one-shot can expire while its group is off, on vacation, or after a
        // clock change. Do not leave an enabled switch for a past occurrence.
        val alarms = book.alarms.map { a ->
            if (a.enabled && a.days == 0 && occurrence(a, book.group(a.group), a.date, zone)
                    .toInstant().toEpochMilli() <= now) a.copy(enabled = false) else a
        }
        fun active(slot: Slot): Slot? {
            val a = book.alarm(slot.alarm) ?: return null
            return backupSlot(a, book.group(a.group), slot.day, now, zone)
        }
        val pending = skipped.mapNotNull(::active).sortedBy { it.at }
        val next = alarms.mapNotNull { nextSlot(it, book.group(it.group), now, zone, pending) }
        return copy(book = book.copy(alarms = alarms), slots = next.sortedBy { it.at },
            skipped = pending, restored = restored.mapNotNull(::active))
    }
}

internal fun nextDate(minute: Int, now: ZonedDateTime = ZonedDateTime.now()): Long {
    val date = now.toLocalDate()
    val today = date.atTime(minute / 60, minute % 60).atZone(now.zone)
    return (if (today.isAfter(now)) date else date.plusDays(1)).toEpochDay()
}

internal fun Alarm.rearmed(now: ZonedDateTime = ZonedDateTime.now()): Alarm =
    copy(enabled = true, lastDay = 0, date = if (days == 0) maxOf(date, nextDate(minute, now)) else 0)

internal fun batch(base: Alarm, count: Int, interval: Int, now: ZonedDateTime): List<Alarm> {
    require(count in 1..48 && interval in 1..720 && (count - 1) * interval < 1440)
    val firstDay = if (base.date != 0L) base.date else nextDate(base.minute, now)
    return List(count) { i ->
        val absolute = base.minute + interval * i
        val rolled = absolute / 1440
        // A series beginning Sunday at 23:55 continues on Monday after midnight.
        val mask = if (rolled == 0) base.days else ((base.days shl 1) and ALL_DAYS) or (base.days shr 6)
        base.copy(id = if (i == 0) base.id else uid(), minute = absolute % 1440,
            days = mask, date = if (mask == 0) firstDay + rolled else 0, carry = rolled)
    }
}

private fun eligible(a: Alarm, g: Group?, day: Long): Boolean {
    if (a.lastDay == day) return false
    if (a.days == 0 && a.date != day) return false
    if (day in a.rules.forces) return true
    if (a.rules.paused(day)) return false
    val groupDay = day - a.carry
    if (g != null && groupDay in g.rules.forces) return true
    if (g?.rules?.paused(groupDay) == true) return false
    if (a.days == 0) return true
    if (g?.taiwan == true) {
        val source = LocalDate.ofEpochDay(groupDay)
        return TaiwanCalendar.workingDay(source) ?: (source.dayOfWeek.value <= 5)
    }
    val date = LocalDate.ofEpochDay(day)
    return a.days and (1 shl (date.dayOfWeek.value - 1)) != 0
}

private fun occurrence(a: Alarm, g: Group?, day: Long, zone: ZoneId): ZonedDateTime {
    val delta = when {
        day == a.rules.moveDay -> a.rules.minutes
        g != null && day - a.carry == g.rules.moveDay -> g.rules.minutes
        else -> 0
    }
    return shiftedTime(day, a.minute, delta, zone)
}

// Evaluate the actual occurrence on this batch date. A move can place another
// date's regular occurrence ahead of it in the next-alarm list.
private fun backupSlot(a: Alarm, g: Group?, day: Long, now: Long, zone: ZoneId): Slot? {
    if (!a.skipIfStopped || !a.enabled || g?.enabled != true || !eligible(a, g, day)) return null
    val time = occurrence(a, g, day, zone)
    val at = time.toInstant().toEpochMilli()
    if (at <= now || g.mutedDay == time.toLocalDate().toEpochDay()) return null
    return Slot(a.id, day, at)
}

internal fun shiftedTime(day: Long, minute: Int, delta: Int, zone: ZoneId): ZonedDateTime =
    LocalDate.ofEpochDay(day).atStartOfDay().plusMinutes(minute + delta.toLong()).atZone(zone)

internal data class Adjustment(val target: Long, val day: Long, val minute: Int, val at: Long) {
    fun preview(minutes: Int, zone: ZoneId = ZoneId.systemDefault()) =
        shiftedTime(day, minute, minutes, zone).toInstant().toEpochMilli()
}

// Keep the actual next occurrence as the anchor. A previous adjustment must not
// move tomorrow's preview back to a date that has already been consumed.
internal fun adjustment(a: Alarm, group: Group?, byGroup: Boolean, now: Long,
    zone: ZoneId = ZoneId.systemDefault(), skipped: List<Slot> = emptyList()): Adjustment? {
    val slot = nextSlot(a, group, now, zone, skipped) ?: return null
    if (byGroup && slot.day == a.rules.moveDay) return null
    val source = if (byGroup) slot.day - a.carry else slot.day
    return Adjustment(source, slot.day, a.minute, slot.at)
}

internal fun editDate(old: Alarm?, minute: Int, repeat: Int, explicit: Long, now: ZonedDateTime): Long {
    if (repeat != 0) return 0L
    if (explicit != 0L) return explicit
    return if (old != null && old.days == 0 && old.date > 0) old.date else nextDate(minute, now)
}

// A shift changes only one source date. Local civil time handles DST gaps and overlaps.
// Search from yesterday to include a late alarm moved across midnight.
internal fun nextSlot(a: Alarm, g: Group?, now: Long, zone: ZoneId, skipped: List<Slot> = emptyList()): Slot? {
    if (!a.enabled || g?.enabled == false) return null
    val today = now.atZoneOf(zone).toLocalDate().toEpochDay()
    var day = if (a.days == 0) a.date else today - 1
    val last = if (a.days == 0) a.date else maxOf(
        today, a.rules.pauseTo, (g?.rules?.pauseTo ?: 0) + a.carry,
        a.rules.skips.maxOrNull() ?: 0, (g?.rules?.skips?.maxOrNull() ?: 0) + a.carry
    ) + 370
    var best: Slot? = null
    while (day <= last) {
        // Jump over a long break without walking years of dates on the UI thread.
        val r = g?.rules
        val end = when {
            day in a.rules.pauseFrom..a.rules.pauseTo && day !in a.rules.forces ->
                minOf(a.rules.pauseTo + 1, a.rules.forces.filter { it > day }.minOrNull() ?: Long.MAX_VALUE)
            r != null && day - a.carry in r.pauseFrom..r.pauseTo && day - a.carry !in r.forces &&
                day !in a.rules.forces -> minOf(
                r.pauseTo + a.carry + 1, a.rules.forces.filter { it > day }.minOrNull() ?: Long.MAX_VALUE,
                r.forces.filter { it + a.carry > day }.minOrNull()?.plus(a.carry) ?: Long.MAX_VALUE)
            else -> day
        }
        if (end > day) {
            day = end
            continue
        }
        if (eligible(a, g, day) && !(a.skipIfStopped && skipped.any { it.alarm == a.id && it.day == day })) {
            val time = occurrence(a, g, day, zone)
            val millis = time.toInstant().toEpochMilli()
            if (millis > now && time.toLocalDate().toEpochDay() != g?.mutedDay &&
                (best == null || millis < best.at)) {
                best = Slot(a.id, day, millis)
            }
        }
        if (best != null && day > best.day) break
        day++
    }
    return best
}

internal fun ClockData.updated(newBook: Book, now: Long, reset: Set<String> = emptySet(),
    zone: ZoneId = ZoneId.systemDefault()): ClockData {
    fun keep(signal: Signal): Boolean {
        if (signal.timer) return true
        val a = newBook.alarm(signal.alarm) ?: return false
        // A consumed one-shot is disabled but its snooze is still valid.
        return signal.alarm !in reset && newBook.group(a.group)?.enabled != false
    }
    fun sameGroup(slot: Slot): Boolean = slot.alarm !in reset &&
        book.alarm(slot.alarm)?.group == newBook.alarm(slot.alarm)?.group
    return copy(book = newBook, naps = naps.filter(::keep), queue = queue.filter(::keep),
        skipped = skipped.filter(::sameGroup), restored = restored.filter(::sameGroup)).plan(now, zone)
}

// Consume an entire delivery batch before computing tomorrow. Each signal keeps a
// distinct key, even when a snooze coincides with the very same alarm's regular slot.
internal fun ClockData.collectDue(wall: Long, elapsed: Long, zone: ZoneId = ZoneId.systemDefault()): ClockData {
    val due = slots.filter { it.at <= wall }.associateBy { it.alarm }
    val ready = mutableListOf<Signal>()
    val revised = book.alarms.map { a ->
        val slot = due[a.id] ?: return@map a
        val group = book.group(a.group)
        if (a.enabled && group?.enabled != false) {
            ready += book.signal(a, slot, uid())
        }
        a.copy(enabled = a.days != 0, lastDay = slot.day)
    }
    ready += naps.filter { it.at <= wall }
    val expired = timers.filter { it.end in 1..elapsed }
    ready += expired.map { Signal(at = wall - (elapsed - it.end), title = it.label.ifBlank { "計時器" }, timer = true) }
    if (due.isEmpty() && ready.isEmpty()) return this
    val current = ready.filter { wall - it.at < 10 * MINUTE }.sortedBy { it.at }
    val result = copy(book = book.copy(alarms = revised), naps = naps.filter { it.at > wall },
        // An outstanding system-routed timer must never delay a speaker alarm.
        queue = (queue + current).sortedBy { it.timer }, timers = timers - expired.toSet(),
        warning = if (current.size == ready.size) warning else "有逾時未響的提醒，請檢查排程")
    return if (due.isEmpty()) result else result.plan(wall, zone)
}

internal enum class Answer { STOP, NAP, GROUP, TIMEOUT }

internal fun ClockData.freshQueue(wall: Long, cold: Boolean): ClockData {
    if (!cold || queue.isEmpty()) return this
    val fresh = queue.filter { wall - it.at in 0 until 10 * MINUTE }
    return if (fresh.size == queue.size) this else
        copy(queue = fresh, warning = "有逾時未處理的提醒，請檢查排程")
}

// A wall-clock correction across an alarm should still deliver it. A zone
// change instead reinterprets future local times in the destination zone.
internal fun ClockData.restore(wall: Long, elapsed: Long, zoneChanged: Boolean, cold: Boolean,
    zone: ZoneId = ZoneId.systemDefault()): ClockData {
    val data = freshQueue(wall, cold)
    val current = if (zoneChanged) data.plan(wall, zone) else data
    return current.collectDue(wall, elapsed, zone).plan(wall, zone)
}

internal fun ClockData.restoreSkipped(slot: Slot, wall: Long, zone: ZoneId = ZoneId.systemDefault()): ClockData {
    if (slot !in skipped || slot.at <= wall) return this
    // Restoring this occurrence wins even if a second alarm is stopped before it rings.
    return copy(skipped = skipped - slot, restored = restored + slot).plan(wall, zone)
}

internal fun ClockData.answer(key: String, action: Answer, wall: Long, zone: ZoneId = ZoneId.systemDefault()): ClockData {
    val head = queue.firstOrNull() ?: return this
    if (key != head.key) return this
    val rest = queue.drop(1)
    if (action == Answer.NAP && !head.timer) {
        return copy(queue = rest, naps = naps + head.copy(key = uid(),
            at = wall + book.snooze * MINUTE, snoozed = true))
    }
    if (action == Answer.STOP && !head.timer && head.group.isNotBlank() && head.groupDay != 0L) {
        // Do not touch queued rings, simultaneous slots or independent snoozes.
        val group = book.group(head.group)
        val linked = book.alarms.mapNotNull { a ->
            if (a.group != head.group || a.id == head.alarm) null
            else backupSlot(a, group, head.groupDay + a.carry, wall, zone)
        }.filterNot { it in restored || it in skipped }
        if (linked.isNotEmpty()) return copy(queue = rest, skipped = skipped + linked).plan(wall, zone)
    }
    if (action != Answer.GROUP || head.group.isBlank()) return copy(queue = rest)
    val today = wall.atZoneOf(zone).toLocalDate().toEpochDay()
    fun skipped(s: Signal) = s.group == head.group && s.at.atZoneOf(zone).toLocalDate().toEpochDay() == today
    val muted = book.groups.map { if (it.id == head.group) it.copy(mutedDay = today) else it }
    val disabled = book.alarms.map {
        if (it.group == head.group && it.days == 0 &&
            occurrence(it, book.group(it.group), it.date, zone).toLocalDate().toEpochDay() == today) {
            it.copy(enabled = false)
        } else it
    }
    return copy(book = book.copy(groups = muted, alarms = disabled), queue = rest.filterNot(::skipped),
        naps = naps.filterNot(::skipped)).plan(wall, zone)
}
