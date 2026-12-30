package xyz.qbie.qalarm

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class OccurrenceChangesTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private val date = LocalDate.of(2027, 1, 4).toEpochDay()
    private fun at(minutes: Int, day: Long = date) = shiftedTime(day, minutes, 0, zone).toInstant().toEpochMilli()
    private val wall = at(370)
    private val g = Group(name = "Morning", tone = Tone(name = "Group"))
    private val a = Alarm(minute = 420, group = g.id, days = ALL_DAYS)
    private val b = a.copy(id = uid(), minute = 425, skipIfStopped = true)
    private val c = a.copy(id = uid(), minute = 450, name = "Leave")
    private fun data(vararg alarms: Alarm, group: Group = g) =
        ClockData(book = Book(listOf(group), alarms.toList())).plan(wall, zone)
    private fun ClockData.changes() = adjustments(wall, zone)
    private fun ClockData.cancel(kind: Kind) = requireNotNull(revert(changes().first { it.kind == kind }, wall, zone))

    @Test fun shiftedThenSkippedRestoresToShiftBeforeUsualTime() {
        val moved = a.copy(rules = Rules(moveDay = date, minutes = 20))
        val d = data(moved)
        val skip = requireNotNull(d.skipDate(d.slots.single(), wall, zone))
        assertEquals(at(420, date + 1), skip.nextWall())
        val persisted = clockJson.decodeFromString<ClockData>(clockJson.encodeToString(skip)).plan(wall, zone)
        val resumed = persisted.cancel(Kind.SINGLE)
        assertEquals(at(440), resumed.nextWall())
        assertEquals(at(420), resumed.cancel(Kind.MOVE).nextWall())
        assertNull(resumed.revert(resumed.changes().single(), at(421), zone))
    }

    @Test fun editorSkipIsRecoverableFromSameOverviewAndPreservesOtherExceptions() {
        val d = data(a.copy(rules = Rules(skips = setOf(date, date + 2), moveDay = date, minutes = 20)))
        assertEquals(2, d.changes().size)
        val resumed = d.cancel(Kind.SKIP)
        assertEquals(at(440), resumed.nextWall())
        assertEquals(setOf(date + 2), resumed.book.alarms.single().rules.skips)
        assertEquals(at(420), resumed.cancel(Kind.MOVE).nextWall())
    }

    @Test fun groupSkipIncludesLeaveRestoresPriorShiftAndDoesNotConsumeTomorrow() {
        val moved = g.copy(rules = Rules(moveDay = date, minutes = 20))
        val d = data(a, b, c, group = moved)
        val preview = d.nextBatch(g.id, wall, zone)
        assertEquals(listOf(at(440), at(445), at(470)), preview.map { it.at })
        val skipped = requireNotNull(d.skipBatch(g.id, preview, wall, zone))
        assertEquals(at(420, date + 1), skipped.nextWall())
        val resumed = skipped.cancel(Kind.BATCH)
        assertEquals(d.slots, resumed.slots)
        assertEquals(at(420), resumed.cancel(Kind.MOVE).nextWall())
        assertNull(d.skipBatch(g.id, preview, at(440), zone))
        assertNull(data(a, b, group = moved).skipBatch(g.id, preview, wall, zone))
    }

    @Test fun restoreOnlyUnexpiredPartOfABatch() {
        val d = data(a, b, c)
        val s = requireNotNull(d.skipBatch(g.id, d.nextBatch(g.id, wall, zone), wall, zone))
        val later = s.plan(at(426), zone)
        val pending = later.adjustments(at(426), zone).single()
        assertEquals(listOf(c.id), pending.entries.map { it.alarm })
        val restored = requireNotNull(later.revert(pending, at(426), zone))
        assertEquals(at(450), restored.nextWall())
    }

    @Test fun overnightBatchIsNotBrokenAtMidnight() {
        val both = batch(a.copy(minute = 1435), 2, 10, wall.atZoneOf(zone))
        val d = data(*both.toTypedArray())
        val preview = d.nextBatch(g.id, at(1430), zone)
        assertEquals(listOf(at(1435), at(1445)), preview.map { it.at })
        val skip = requireNotNull(d.skipBatch(g.id, preview, at(1430), zone))
        assertEquals(at(1435, date + 1), skip.nextWall())
        assertEquals(at(1435), skip.cancel(Kind.BATCH).nextWall())
    }

    @Test fun restoredBatchDoesNotRestorePreviouslySkippedReminderOrAnOffAlarm() {
        val d = data(a, b.copy(enabled = false), c)
        val once = requireNotNull(d.skipDate(d.slots.last(), wall, zone))
        val preview = once.nextBatch(g.id, wall, zone)
        assertEquals(listOf(a.id), preview.map { it.alarm })
        val s = requireNotNull(once.skipBatch(g.id, preview, wall, zone))
        assertEquals(once.slots, s.cancel(Kind.BATCH).slots)
    }

    @Test fun weeklyEditsAreIndependentAndSurviveExport() {
        val r = Rules().reschedule(date, 20).reschedule(date + 2, -5)
        val d = data(a.copy(rules = r))
        val restored = ClockData(book = importSettings(d.book.exportSettings())).plan(wall, zone)
        assertEquals(listOf(at(440), at(420, date + 1), at(415, date + 2)),
            restored.agenda(wall, zone).take(3).map { it.at })
        val first = restored.cancel(Kind.MOVE)
        assertEquals(at(420), first.nextWall())
        assertEquals(at(415, date + 2), first.changes().single().entries.single().at)
    }

    @Test fun futureSkipCannotBeAppliedToAnotherOccurrence() {
        val d = data(a)
        val friday = Slot(a.id, date + 4, at(420, date + 4))
        val s = requireNotNull(d.skipDate(friday, wall, zone))
        assertEquals(at(420), s.nextWall())
        assertNull(s.skipDate(friday, wall, zone))
        assertNull(s.skipDate(friday.copy(day = date + 3), wall, zone))
        val today = requireNotNull(s.skipDate(s.slots.single(), wall, zone))
        assertEquals(2, today.changes().size)
        assertEquals(s.slots, today.cancel(Kind.SINGLE).slots)
    }

    @Test fun vacationAndGroupExceptionBothAppear() {
        val d = data(a.copy(rules = Rules(pauseFrom = date + 2, pauseTo = date + 6)),
            group = g.copy(rules = Rules(skips = setOf(date))))
        val both = d.changes()
        assertTrue(both.any { it.group && it.kind == Kind.SKIP })
        assertTrue(both.any { !it.group && it.kind == Kind.PAUSE })
        assertEquals(at(420), d.cancel(Kind.SKIP).nextWall())
        assertEquals(at(420, date + 1), d.cancel(Kind.PAUSE).nextWall())
    }

    @Test fun cancelAfterOriginalTimeAndNoOpMoveCannotLoseARing() {
        val altered = data(a.copy(rules = Rules(moveDay = date, minutes = 20)))
        assertFalse(altered.canClearMoves(data(a).book, at(430), zone))
        assertTrue(altered.canClearMoves(data(a).book, at(410), zone))
        val later = g.copy(rules = Rules(moveDay = date, minutes = 25))
        assertFalse(data(a, group = later).canClearMoves(data(a).book, at(430), zone))
        val occurrence = requireNotNull(adjustment(a, later, false, wall, zone))
        assertEquals(a.rules, a.rules.changedTime(occurrence, 25, zone))
    }

    @Test fun skipAnExplicitWorkdayAndKeepItsForceRule() {
        val sunday = date + 6
        val special = a.copy(days = MON_FRI, rules = Rules(forces = setOf(sunday)))
        val d = data(special)
        val skipped = requireNotNull(d.skipDate(Slot(special.id, sunday, at(420, sunday)), wall, zone))
        val restored = skipped.cancel(Kind.SINGLE)
        assertTrue(sunday in restored.book.alarms.single().rules.forces)
        assertTrue(restored.agenda(wall, zone).any { it.at == at(420, sunday) })
    }

    @Test fun repeatedChangesStillMakeAnImportableBackup() {
        val today = LocalDate.now().toEpochDay()
        val rules = (today - 170..today).fold(Rules()) { rules, day -> rules.reschedule(day, 10) }
        val book = data(a.copy(rules = rules)).book
        assertEquals(book, importSettings(book.exportSettings()))
    }

    @Test fun cloneKeepsRulesAndSoundWithoutSchedulingTwoRings() {
        val d = data(a, b, c, group = g.copy(rules = Rules(moveDay = date, minutes = 10)))
        val book = requireNotNull(d.book.cloneGroup(g.id, "Morning 2", wall.atZoneOf(zone)))
        assertFalse(book.groups.last().enabled)
        assertEquals(Rules(), book.groups.last().rules)
        assertEquals(6, book.alarms.distinctBy { it.id }.size)
        assertEquals(g.tone, book.toneFor(book.alarms.last()))
        assertTrue(book.alarms[4].skipIfStopped)
        assertNull(book.cloneGroup(g.id, "Morning 2", wall.atZoneOf(zone)))
        assertEquals(d.slots, ClockData(book).plan(wall, zone).slots)
        val sorted = book.reorder(g.id, 1)
        assertEquals(g.id, sorted.groups.last().id)
        assertEquals(sorted, sorted.reorder(g.id, 1))
    }
}
