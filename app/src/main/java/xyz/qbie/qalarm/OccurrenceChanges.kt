package xyz.qbie.qalarm

import java.time.ZoneId
import java.time.ZonedDateTime

internal fun Rules.offset(day: Long): Int? = if (day == moveDay && day != 0L) minutes else moves[day]

internal fun Rules.reschedule(day: Long, delta: Int): Rules {
    val cutoff = minOf(day - 10, java.time.LocalDate.now().toEpochDay() - 2)
    val other = (shifts() - day).filterKeys { it >= cutoff }
    return copy(moveDay = day, minutes = delta, moves = other)
}

internal fun Rules.shifts(): Map<Long, Int> =
    if (moveDay > 0) moves + (moveDay to minutes) else moves

internal fun Rules.changedTime(target: Adjustment, minutes: Int, zone: ZoneId = ZoneId.systemDefault()): Rules =
    if (target.preview(minutes, zone) == target.at) this else reschedule(target.target, minutes)

// A delayed occurrence is still due even if its usual time passed during editing.
// A removed override must not silently cancel it, including a group's overnight tail.
internal fun ClockData.canClearMoves(next: Book, wall: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
    for (a in book.alarms) {
        val revised = next.alarm(a.id) ?: continue
        val g = book.group(a.group)
        val after = next.group(revised.group)
        if (a.rules == revised.rules && g?.rules == after?.rules) continue
        val removed = (a.rules.shifts().keys - revised.rules.shifts().keys) +
            (g?.rules?.shifts().orEmpty().keys - after?.rules?.shifts().orEmpty().keys).map { it + a.carry }
        if (removed.any { day -> slotOn(a, g, day, wall, zone) != null &&
            slotOn(revised, after, day, wall, zone) == null }) return false
    }
    return true
}

internal fun Rules.cancelShift(day: Long) =
    if (day == moveDay) copy(moveDay = 0, minutes = 0, moves = moves - day)
    else copy(moves = moves - day)

// All pending changes retain the original schedule date. A Friday batch may ring on Saturday.
internal enum class Kind { SINGLE, BATCH, SKIP, MOVE, PAUSE, MUTE }
internal data class OccurrenceChange(val kind: Kind, val id: String, val group: Boolean, val day: Long,
    val entries: List<Slot>, val end: Long = day) {
    val skipping get() = kind == Kind.SINGLE || kind == Kind.BATCH || kind == Kind.SKIP
    fun appliesTo(a: Alarm) = if (group) a.group == id else a.id == id
}

internal fun ClockData.nextBatch(id: String, wall: Long, zone: ZoneId = ZoneId.systemDefault()): List<Slot> {
    val g = book.group(id) ?: return emptyList()
    val members = book.alarms.filter { it.group == id }
    val first = slots.firstOrNull { book.alarm(it.alarm)?.group == id } ?: return emptyList()
    if (first.at <= wall) return emptyList()
    val source = first.day - requireNotNull(book.alarm(first.alarm)).carry
    return members.mapNotNull { a ->
        slotOn(a, g, source + a.carry, wall, zone)?.takeUnless { s ->
            skipped.any { it.alarm == s.alarm && it.day == s.day }
        }
    }.sortedBy { it.at }
}

internal fun ClockData.skipBatch(id: String, preview: List<Slot>, wall: Long,
    zone: ZoneId = ZoneId.systemDefault()): ClockData? {
    if (preview.isEmpty() || nextBatch(id, wall, zone) != preview) return null
    val removed = preview.map { it.copy(manual = true, batch = true) }
    return copy(skipped = skipped + removed,
        restored = restored.filterNot { s -> removed.any { it.alarm == s.alarm && it.day == s.day } }).plan(wall, zone)
}

internal fun ClockData.skipDate(slot: Slot, wall: Long, zone: ZoneId = ZoneId.systemDefault()): ClockData? {
    val a = book.alarm(slot.alarm) ?: return null
    if (slotOn(a, book.group(a.group), slot.day, wall, zone) != slot ||
        skipped.any { it.alarm == a.id && it.day == slot.day }) return null
    return copy(skipped = skipped + slot.copy(manual = true),
        restored = restored.filterNot { it.alarm == a.id && it.day == slot.day }).plan(wall, zone)
}

// Present saved date exceptions from older versions alongside live single and group skips.
internal fun ClockData.adjustments(wall: Long, zone: ZoneId = ZoneId.systemDefault()): List<OccurrenceChange> {
    val today = wall.atZoneOf(zone).toLocalDate().toEpochDay()
    val result = mutableListOf<OccurrenceChange>()
    val batches = mutableMapOf<Pair<String, Long>, MutableList<Slot>>()
    for (s in skipped) {
        if (s.at <= wall) continue
        val a = book.alarm(s.alarm) ?: continue
        if (s.batch) batches.getOrPut(a.group to (s.day - a.carry)) { mutableListOf() }.add(s)
        else result += OccurrenceChange(Kind.SINGLE, a.id, false, s.day, listOf(s))
    }
    batches.forEach { (key, members) -> result += OccurrenceChange(Kind.BATCH, key.first, true, key.second, members) }
    fun addRules(id: String, group: Boolean, rules: Rules, members: List<Alarm>) {
        if (rules.pauseTo >= today) result += OccurrenceChange(Kind.PAUSE, id, group, rules.pauseFrom, emptyList(), rules.pauseTo)
        fun slotsFor(day: Long, skip: Boolean) = members.mapNotNull { a ->
            val g = book.group(a.group)
            if (group && !skip && a.rules.offset(day + a.carry) != null) return@mapNotNull null
            val source = if (group) day + a.carry else day
            if (skip && group && source in a.rules.forces) return@mapNotNull null
            val applied = if (skip) rules.copy(skips = rules.skips - day) else rules
            slotOn(if (group) a else a.copy(rules = applied),
                if (group) g?.copy(rules = applied) else g, source, wall, zone)
        }.sortedBy { it.at }
        for (day in rules.skips.filter { it >= today - 2 }) {
            val entries = slotsFor(day, true)
            if (entries.isNotEmpty()) result += OccurrenceChange(Kind.SKIP, id, group, day, entries)
        }
        for (day in rules.shifts().keys.filter { it >= today - 2 }) {
            val entries = slotsFor(day, false)
            if (entries.isNotEmpty()) result += OccurrenceChange(Kind.MOVE, id, group, day, entries)
        }
    }
    val grouped = book.alarms.groupBy { it.group }
    for (g in book.groups) {
        addRules(g.id, true, g.rules, grouped[g.id].orEmpty())
        if (g.mutedDay == today) result += OccurrenceChange(Kind.MUTE, g.id, true, today, emptyList())
    }
    for (a in book.alarms) addRules(a.id, false, a.rules, listOf(a))
    return result.sortedBy { it.entries.firstOrNull()?.at ?: it.day * 86400000L }
}

internal fun ClockData.hasUpcomingChanges(wall: Long): Boolean {
    val next = nextAlarm() ?: return false
    if (next.snoozed) return false
    val a = book.alarm(next.alarm) ?: return false
    return a.rules.offset(next.groupDay + a.carry) != null || book.group(a.group)?.rules?.offset(next.groupDay) != null ||
        adjustments(wall).any { it.skipping && it.entries.any { s -> s.at <= next.at } }
}

internal fun ClockData.revert(change: OccurrenceChange, wall: Long, zone: ZoneId = ZoneId.systemDefault()): ClockData? {
    if (change !in adjustments(wall, zone)) return null
    if (change.kind == Kind.SINGLE) return restoreSkipped(change.entries.single(), wall, zone)
    if (change.kind == Kind.BATCH) return copy(skipped = skipped - change.entries.toSet()).plan(wall, zone)
    fun clear(rules: Rules) = when (change.kind) {
        Kind.SKIP -> rules.copy(skips = rules.skips - change.day)
        Kind.MOVE -> rules.cancelShift(change.day)
        Kind.PAUSE -> rules.copy(pauseFrom = 0, pauseTo = 0)
        else -> rules
    }
    val next = if (change.group) book.copy(groups = book.groups.map { g ->
        if (g.id == change.id) g.copy(rules = clear(g.rules),
            mutedDay = if (change.kind == Kind.MUTE) 0 else g.mutedDay) else g
    }) else book.copy(alarms = book.alarms.map { a ->
        if (a.id == change.id) a.copy(rules = clear(a.rules)) else a
    })
    if (change.kind == Kind.MOVE && change.entries.any { s ->
        val a = next.alarm(s.alarm) ?: return null
        slotOn(a, next.group(a.group), s.day, wall, zone) == null
    }) return null // never silently remove a moved alarm after its original time
    return updated(next, wall, zone = zone)
}

internal fun Book.cloneGroup(source: String, name: String, now: ZonedDateTime): Book? {
    val original = group(source) ?: return null
    val members = alarms.filter { it.group == source }
    val label = name.trim()
    if (label.isBlank() || label.length > 40 || groups.any { it.name == label } ||
        groups.size >= GROUP_LIMIT || alarms.size + members.size > ALARM_LIMIT) return null
    val clone = original.copy(id = uid(), name = label, enabled = false, rules = Rules(), mutedDay = 0)
    val copies = members.map { a -> a.duplicate(now).copy(group = clone.id, enabled = a.enabled) }
    return copy(groups = groups + clone, alarms = alarms + copies)
}

internal fun Book.reorder(id: String, step: Int): Book {
    val from = groups.indexOfFirst { it.id == id }
    if (from < 0) return this
    val to = (from + step).coerceIn(groups.indices)
    return copy(groups = groups.toMutableList().apply { add(to, removeAt(from)) })
}
