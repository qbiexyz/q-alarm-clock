package xyz.qbie.qalarm

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

internal fun ClockData.linkedBackups(head: Signal, wall: Long, zone: ZoneId = ZoneId.systemDefault()): List<Slot> {
    if (head.timer || head.groupDay == 0L) return emptyList()
    val group = book.group(head.group) ?: return emptyList()
    return book.alarms.mapNotNull { a ->
        if (a.group != group.id || a.id == head.alarm || !a.skipIfStopped) null
        else slotOn(a, group, head.groupDay + a.carry, wall, zone)
    }.filterNot { slot -> slot in restored || skipped.any { it.alarm == slot.alarm && it.day == slot.day } }
        .sortedBy { it.at }
}

internal fun ClockData.signalFor(slot: Slot): Signal? =
    book.alarm(slot.alarm)?.let { book.signal(it, slot, "preview-" + it.id) }

internal fun ClockData.keepAfter(head: Signal, skippedNow: List<Slot>): Signal? {
    if (head.group.isEmpty()) return null
    val regular = slots.asSequence().filter { it.at >= head.at && it !in skippedNow && it.alarm != head.alarm }
        .mapNotNull(::signalFor).firstOrNull { it.group == head.group && it.groupDay == head.groupDay }
    return (listOfNotNull(regular) + naps + queue).filter {
        it.key != head.key && it.group == head.group && it.groupDay == head.groupDay
    }.minByOrNull { it.at }
}

// Revalidate the displayed occurrence at the moment of confirmation. A reminder
// that fired while a dialog was open must never turn into a skip for tomorrow.
internal fun ClockData.skipUpcoming(target: Signal, backups: List<Slot>, wall: Long,
    zone: ZoneId = ZoneId.systemDefault()): ClockData? {
    if (target.at <= wall || target.timer) return null
    val primary = if (target.snoozed) {
        if (target !in naps) return null
        emptyList()
    } else {
        val slot = slots.firstOrNull { it.alarm == target.alarm && it.at == target.at } ?: return null
        if (signalFor(slot) != target) return null
        listOf(slot.copy(manual = true))
    }
    if (backups.isNotEmpty() && linkedBackups(target, target.at, zone) != backups) return null
    val removed = primary + backups
    return copy(naps = naps.filterNot { it.key == target.key }, skipped = skipped + removed,
        restored = restored.filterNot { a -> removed.any { it.day == a.day && it.alarm == a.alarm } }).plan(wall, zone)
}

internal fun ClockData.withNap(minutes: Int, wall: Long, title: String): ClockData {
    require(minutes in listOf(15, 20, 30, 60))
    val nap = Signal(title = title, at = wall + minutes * MINUTE, tone = book.tone, snoozed = true)
    return copy(naps = naps + nap)
}

// Enumerate civil dates, including the adjacent dates whose overrides can
// cross midnight. Use the same eligibility, holidays and DST as real delivery.
internal fun ClockData.agenda(wall: Long, zone: ZoneId = ZoneId.systemDefault()): List<Signal> {
    val today = wall.atZoneOf(zone).toLocalDate()
    val start = today.toEpochDay()
    val end = today.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
    val result = mutableListOf<Signal>()
    for (a in book.alarms) {
        if (!a.enabled) continue
        val g = book.group(a.group)
        for (day in start - 1..start + 7) {
            val slot = slotOn(a, g, day, wall, zone) ?: continue
            if (slot.at >= end || skipped.any { it.day == day && it.alarm == a.id }) continue
            result += book.signal(a, slot, "agenda-" + a.id + "-" + day)
        }
    }
    return (result + naps.filter { it.at > wall && it.at < end }).sortedBy { it.at }
}

internal fun Alarm.duplicate(now: ZonedDateTime): Alarm =
    copy(id = uid(), enabled = true, lastDay = 0, rules = Rules(),
        date = if (days == 0) maxOf(date, nextDate(minute, now)) else 0)

// Editing a disabled alarm must be identical in the dial and full editor.
internal fun Alarm.edited(minute: Int, date: Long, enable: Boolean, old: Alarm?): Alarm {
    val changed = old == null || minute != old.minute || date != old.date || days != old.days
    return copy(name = name.trim(), note = note.trim(), minute = minute, date = date,
        enabled = old == null || old.enabled || enable, lastDay = if (changed || enable) 0 else old.lastDay,
        carry = if (old != null && old.group != group) 0 else carry)
}

internal fun Alarm.moveOnce(slot: Slot, value: Int, now: ZonedDateTime): Alarm? {
    if (!enabled || days == 0 || slot.alarm != id || slot.at <= now.toInstant().toEpochMilli()) return null
    val occurrence = slot.at.atZoneOf(now.zone)
    val target = maxOf(occurrence.toLocalDate().toEpochDay(), nextDate(value, now))
    val delta = (target - slot.day) * 1440 + value - minute
    if (delta !in -1439L..1439L) return null
    return copy(rules = rules.reschedule(slot.day, delta.toInt()))
}

internal data class TimeChange(
    val edited: Alarm,
    val newSlot: Slot?,
    val early: List<Slot> = emptyList(),
    val moved: List<Pair<Alarm, Slot>> = emptyList(),
    val collisions: List<Slot> = emptyList(),
) {
    fun applyTo(book: Book, together: Boolean): Book {
        val replacements = (if (together) moved.map { it.first } else emptyList()) + edited
        val changes = replacements.associateBy { it.id }
        return book.copy(alarms = book.alarms.map { changes[it.id] ?: it })
    }
}

private fun Alarm.follow(slot: Slot, minutes: Int, once: Boolean, zone: ZoneId): Alarm? {
    val target = slot.at.atZoneOf(zone).toLocalDateTime().plusMinutes(minutes.toLong())
    val dayShift = target.toLocalDate().toEpochDay() - slot.day
    val value = target.hour * 60 + target.minute
    if (once) {
        val delta = dayShift * 1440 + value - minute
        if (delta !in -1439L..1439L) return null
        return copy(rules = rules.reschedule(slot.day, delta.toInt()))
    }
    val total = minute + minutes
    val rollover = Math.floorDiv(total, 1440)
    if (carry + rollover !in 0..1 || (rollover != 0 && rules != Rules())) return null
    val mask = when (rollover) {
        1 -> ((days shl 1) and ALL_DAYS) or (days shr 6)
        -1 -> (days shr 1) or ((days and 1) shl 6)
        else -> days
    }
    return copy(minute = Math.floorMod(total, 1440), days = mask, carry = carry + rollover,
        lastDay = 0, date = if (days == 0) date + rollover else 0)
}

internal fun ClockData.timeChange(edited: Alarm, once: Boolean, now: ZonedDateTime, selected: Slot? = null): TimeChange {
    val zone = now.zone
    val wall = now.toInstant().toEpochMilli()
    val group = book.group(edited.group)
    val after = if (selected == null) nextSlot(edited, group, wall, zone, skipped)
        else slotOn(edited, group, selected.day, wall, zone)
    val old = book.alarm(edited.id)
    val base = selected ?: slots.firstOrNull { it.alarm == edited.id }
    val simple = TimeChange(edited, after)
    if (group == null || old == null || base == null || after == null || old.group != edited.group ||
        old.days != edited.days || after.at <= base.at || old.skipIfStopped) return simple
    val anchor = signalFor(base) ?: return simple
    val links = linkedBackups(anchor, base.at, zone)
    val early = links.filter { it.at <= after.at }
    if (early.isEmpty()) return simple
    val warning = simple.copy(early = early)
    val delta = ChronoUnit.MINUTES.between(base.at.atZoneOf(zone).toLocalDateTime(),
        after.at.atZoneOf(zone).toLocalDateTime()).toInt()
    if (delta !in 1..1439 || base.day != after.day) return warning
    val moved = links.map { slot ->
        val alarm = book.alarm(slot.alarm)?.follow(slot, delta, once, zone) ?: return warning
        val day = slot.day + alarm.carry - (book.alarm(slot.alarm)?.carry ?: 0)
        val next = slotOn(alarm, group, day, wall, zone) ?: return warning
        if (next.at <= after.at || next.at.atZoneOf(zone).toLocalDateTime() !=
            slot.at.atZoneOf(zone).toLocalDateTime().plusMinutes(delta.toLong())) return warning
        alarm to next
    }
    val times = moved.map { it.second.at }.toSet()
    val others = book.alarms.filterNot { a -> a.id == edited.id || links.any { it.alarm == a.id } }
    val collisions = others.flatMap { a ->
        (base.day - 1..base.day + 3).mapNotNull { day ->
            slotOn(a, book.group(a.group), day, wall, zone)?.takeIf { s ->
                s.at in times && skipped.none { it.day == s.day && it.alarm == s.alarm }
            }
        }
    } + naps.filter { it.at in times }.map { Slot(it.alarm, 0L, it.at) } +
        moved.map { it.second }.groupBy { it.at }.values.filter { it.size > 1 }.map { it.first() }
    return warning.copy(moved = moved, collisions = collisions.distinctBy { it.at })
}

// Only restore the most recent alarm edit. A timer tick or an unrelated warning
// is harmless, but never roll back a delivered alarm, snooze or subsequent edit.
internal class AlarmUndo(private val before: ClockData, private val after: ClockData) {
    fun restore(current: ClockData, wall: Long, zone: ZoneId = ZoneId.systemDefault()): ClockData? {
        if (current.book != after.book || current.queue != after.queue || current.naps != after.naps ||
            current.skipped != after.skipped || current.restored != after.restored ||
            before.queue != after.queue || before.slots.any { it.at <= wall } || before.naps.any { it.at <= wall }) return null
        return current.copy(book = before.book, naps = before.naps, skipped = before.skipped,
            restored = before.restored).plan(wall, zone)
    }
}
