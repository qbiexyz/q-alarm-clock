package xyz.qbie.qalarm

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class AlarmActionsTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private val now = LocalDate.of(2026, 12, 29).atTime(6, 0).atZone(zone)
    private val wall = now.toInstant().toEpochMilli()
    private val date = now.toLocalDate().toEpochDay()
    private val group = Group(name = "Morning")
    private val wake = Alarm(minute = 420, group = group.id, days = ALL_DAYS, name = "Wake")
    private val first = Alarm(minute = 425, group = group.id, days = ALL_DAYS, skipIfStopped = true)
    private val second = first.copy(id = uid(), minute = 430)
    private val leave = wake.copy(id = uid(), minute = 450, name = "Leave")
    private fun start(vararg alarms: Alarm) =
        ClockData(Book(listOf(group), alarms.toList())).plan(wall, zone)
    private val data = start(wake, first, second, leave)
    private val target = requireNotNull(data.nextAlarm())
    private val links = data.linkedBackups(target, target.at, zone)
    private fun at(minute: Int) = wall + (minute - 360) * MINUTE

    @Test fun skipCurrentBatchMatchesRealDismissAndKeepsReminder() {
        assertEquals(listOf(first.id, second.id), links.map { it.alarm })
        assertEquals(leave.id, data.keepAfter(target, links)?.alarm)
        val awake = requireNotNull(data.skipUpcoming(target, links, wall, zone))
        val ringing = data.collectDue(at(420), 0, zone)
        val done = ringing.answer(ringing.queue.first().key, Answer.STOP, at(420), zone)
        assertEquals(done.slots, awake.slots)
        assertEquals(leave.id, awake.nextAlarm()?.alarm)
        assertEquals(at(420 + 1440), awake.slots.first { it.alarm == wake.id }.at)
    }

    @Test fun skipJustOnePreservesItsBackupsAndCanBeRestored() {
        val result = requireNotNull(data.skipUpcoming(target, emptyList(), wall, zone))
        assertEquals(first.id, result.nextAlarm()?.alarm)
        assertEquals(data.slots, result.restoreSkipped(result.skipped.single(), wall, zone).slots)
        assertEquals(first.id, result.plan(wall + 1, zone).nextAlarm()?.alarm)
        val off = result.updated(result.book.copy(alarms = listOf(wake.copy(enabled = false))), wall, zone = zone)
        assertTrue(off.skipped.isEmpty())
    }

    @Test fun alreadyAwakeAtNightHonorsOvernightGroupAndRestoredBackup() {
        val list = batch(wake.copy(minute = 1435), 3, 10, now).mapIndexed { i, a ->
            a.copy(skipIfStopped = i > 0)
        }
        val d = start(*list.toTypedArray())
        val t = requireNotNull(d.slots.find { it.alarm == wake.id }?.let(d::signalFor))
        val linked = d.linkedBackups(t, t.at, zone)
        assertEquals(listOf(at(1445), at(1455)), linked.map { it.at })
        val skipped = requireNotNull(d.skipUpcoming(t, linked, wall, zone))
        assertEquals(at(1435 + 1440), skipped.nextWall())
        val restored = skipped.restoreSkipped(linked.first(), wall, zone)
        assertEquals(at(1445), restored.nextWall())
        assertEquals(listOf(list.last().id), d.copy(restored = restored.restored)
            .linkedBackups(t, t.at, zone).map { it.alarm })
    }

    @Test fun previewBecomesInvalidAfterTimePassesOrBatchChanges() {
        assertNull(data.skipUpcoming(target, links, at(420), zone))
        assertNull(start(wake, first, leave).skipUpcoming(target, links, wall, zone))
        assertNull(data.skipUpcoming(target.copy(at = target.at + MINUTE), links, wall, zone))
    }

    @Test fun pendingSnoozeAndSimultaneousSlotAreNeverSilencedAsBackups() {
        val same = first.copy(id = uid(), minute = 420)
        val single = start(wake, same, first, leave)
        val snooze = target.copy(key = uid(), snoozed = true, at = at(425))
        val d = single.copy(naps = listOf(snooze))
        val result = requireNotNull(d.skipUpcoming(target, d.linkedBackups(target, target.at, zone), wall, zone))
        assertEquals(same.id, result.nextAlarm()?.alarm)
        assertEquals(listOf(snooze), result.naps)
        val skipSnooze = requireNotNull(d.skipUpcoming(snooze, emptyList(), wall, zone))
        assertTrue(skipSnooze.naps.isEmpty())
        assertEquals(d.slots, skipSnooze.slots)
    }

    @Test fun nextOnlyMovesTheRightDayAndNeverChangesTheFollowingDay() {
        val changed = requireNotNull(wake.moveOnce(data.slots.first(), 440, now))
        val change = data.timeChange(changed, true, now)
        val d = data.updated(change.applyTo(data.book, true), wall, zone = zone)
        assertEquals(listOf(at(440), at(445), at(450), at(450)), d.slots.map { it.at })
        assertEquals(data.book.alarms.map { it.minute }, d.book.alarms.map { it.minute })
        assertEquals(listOf(at(1860), at(1865), at(1870), at(1890)), d.plan(at(460), zone).slots.map { it.at })
        assertNull(wake.moveOnce(data.slots.last(), 445, now))
        assertNull(wake.moveOnce(data.slots.first(), 450, now.plusHours(1)))
    }

    @Test fun fixedTimeWarnsBeforeBackupsAndOffersOptionalShiftWithCollision() {
        val change = data.timeChange(wake.withTime(440, now), false, now)
        assertEquals(links, change.early)
        assertEquals(listOf(445, 450), change.moved.map { it.first.minute })
        assertEquals(leave.id, change.collisions.single().alarm)
        assertEquals(listOf(440, 425, 430, 450), change.applyTo(data.book, false).alarms.map { it.minute })
        assertEquals(listOf(440, 445, 450, 450), change.applyTo(data.book, true).alarms.map { it.minute })
        assertTrue(data.timeChange(wake.withTime(413, now), false, now).early.isEmpty())
    }

    @Test fun disabledEditedAlarmsStayOffInBothPaths() {
        val off = wake.copy(enabled = false)
        assertEquals(off.withTime(490, now), off.edited(490, 0, false, off))
        assertTrue(off.edited(480, 0, true, off).enabled)
        assertFalse(off.copy(name = "New").edited(420, 0, false, off).enabled)
        assertTrue(off.edited(420, 0, false, null).enabled)
        val used = off.copy(lastDay = date)
        assertEquals(0L, used.edited(420, 0, true, used).lastDay)
    }

    @Test fun movingOnceAcrossMidnightKeepsTheBackupsInTheSameBatch() {
        val late = now.withHour(23).withMinute(35)
        val lateWall = late.toInstant().toEpochMilli()
        val list = batch(wake.copy(minute = 1435), 3, 10, late).mapIndexed { i, a ->
            a.copy(skipIfStopped = i > 0)
        }
        val d = start(*list.toTypedArray()).plan(lateWall, zone)
        val moved = requireNotNull(list.first().moveOnce(d.slots.first(), 15, late))
        val change = d.timeChange(moved, true, late)
        assertEquals(2, change.early.size)
        assertEquals(2, change.moved.size)
        val result = d.updated(change.applyTo(d.book, true), lateWall, zone = zone)
        assertEquals(listOf(at(1455), at(1465), at(1475)), result.slots.map { it.at })
        val head = requireNotNull(result.nextAlarm())
        assertEquals(date, head.groupDay)
        assertEquals(result.slots.drop(1), result.linkedBackups(head, head.at, zone))
    }

    @Test fun skippedOrRestoredBackupsAreNotMovedAndManualSkipsSurviveRecovery() {
        val muted = data.copy(skipped = links).plan(wall, zone)
        val restored = muted.restoreSkipped(links.first(), wall, zone)
        val change = restored.timeChange(wake.withTime(440, now), false, now)
        assertTrue(change.moved.isEmpty())
        val skip = requireNotNull(data.skipUpcoming(target, emptyList(), wall, zone))
        val loaded = clockJson.decodeFromString<ClockData>(clockJson.encodeToString(skip)).plan(wall, zone)
        assertEquals(skip, loaded)
        val undone = loaded.restoreSkipped(loaded.skipped.single(), wall, zone)
        assertTrue(undone.skipped.isEmpty())
        assertEquals(target, undone.nextAlarm())
    }

    @Test fun duplicatePreservesUserFieldsButNotDeliveryOrVacationState() {
        val original = first.copy(note = "Badge", vibrate = false, tone = Tone("local", "My tone"),
            lastDay = date, rules = Rules(skips = setOf(date + 1)))
        val copy = original.duplicate(now)
        assertNotEquals(original.id, copy.id)
        assertEquals(original.copy(id = copy.id, lastDay = 0, rules = Rules()), copy)
        assertEquals(date + 1, original.copy(days = 0, date = date - 1, minute = 240).duplicate(now).date)
    }

    @Test fun quickNapSurvivesBookEditsUsesAlarmChannelAndLeavesNoPermanentRecord() {
        val d = data.withNap(15, wall, "Nap").updated(data.book, wall, zone = zone)
        assertEquals(at(375), d.nextWall())
        val due = d.collectDue(at(375), 10, zone)
        val head = due.queue.single()
        assertFalse(head.timer)
        assertEquals(data.book.tone, head.tone)
        val done = due.answer(head.key, Answer.STOP, at(375), zone)
        assertEquals(data, done)
        assertThrows(IllegalArgumentException::class.java) { data.withNap(14, wall, "Nap") }
    }

    @Test fun sevenLocalDaysIncludeNapsAndExcludeSkippedAndPausedDays() {
        val d = requireNotNull(data.skipUpcoming(target, links, wall, zone)).withNap(15, wall, "Nap")
        val paused = group.copy(rules = Rules(pauseFrom = date + 1, pauseTo = date + 2))
        val agenda = d.updated(d.book.copy(groups = listOf(paused)), wall, zone = zone).agenda(wall, zone)
        assertEquals(18, agenda.size)
        assertEquals(at(375), agenda.first().at)
        assertEquals(leave.id, agenda[1].alarm)
        assertEquals(at(420 + 3 * 1440), agenda[2].at)
        assertEquals(at(450 + 6 * 1440), agenda.last().at)
    }

    @Test fun sevenDayWindowUsesCivilDatesAcrossSpringDst() {
        val ny = ZoneId.of("America/New_York")
        val spring = LocalDate.of(2027, 3, 11).atStartOfDay(ny).toInstant().toEpochMilli()
        val d = start(wake.copy(minute = 0), first.copy(minute = 150)).plan(spring, ny)
        val agenda = d.agenda(spring, ny)
        assertEquals(13, agenda.size)
        assertEquals(spring, agenda.first().at - 150 * MINUTE)
        assertEquals(LocalDate.of(2027, 3, 17), agenda.last().at.atZoneOf(ny).toLocalDate())
    }

    @Test fun undoCannotRewindDeliveryOrASecondAlarmEdit() {
        val skipped = requireNotNull(data.skipUpcoming(target, links, wall, zone))
        val undo = AlarmUndo(data, skipped)
        val warning = skipped.copy(warning = "unrelated")
        assertEquals(data.copy(warning = "unrelated"), undo.restore(warning, wall + 1, zone))
        assertNull(undo.restore(skipped, at(420), zone))
        assertNull(undo.restore(skipped.withNap(30, wall, "Nap"), wall, zone))
        assertNull(undo.restore(skipped.copy(book = Book()), wall, zone))
    }
}
