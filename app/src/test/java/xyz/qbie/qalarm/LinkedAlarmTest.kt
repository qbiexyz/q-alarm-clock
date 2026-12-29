package xyz.qbie.qalarm

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class LinkedAlarmTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private val day = LocalDate.of(2026, 12, 28).toEpochDay()
    private fun at(minute: Int, date: Long = day) = shiftedTime(date, minute, 0, zone).toInstant().toEpochMilli()
    private val group = Group(id = "work", name = "上班")
    private val other = Group(id = "home", name = "家人")
    private val first = Alarm(id = "a", minute = 420, group = group.id, days = ALL_DAYS, note = "起床")
    private val second = first.copy(id = "b", minute = 425, skipIfStopped = true)
    private val third = first.copy(id = "c", minute = 430, name = "出門", note = "記得帶識別證")
    private fun start(vararg alarms: Alarm, g: Group = group, now: Long = at(420)) =
        ClockData(Book(listOf(g, other), alarms.toList())).plan(now - 1, zone).collectDue(now, 0, zone)
    private fun ClockData.answer(action: Answer, now: Long = at(420)) =
        answer(queue.first().key, action, now, zone)

    @Test fun stopSkipsOnlyLaterOptedInRingsFromSameGroup() {
        val outside = second.copy(id = "outside", group = other.id)
        val data = start(first, second, third, outside).answer(Answer.STOP)
        assertEquals(listOf(Slot(second.id, day, at(425))), data.skipped)
        assertEquals(at(425, day + 1), data.slots.single { it.alarm == second.id }.at)
        assertEquals(outside.id, data.nextAlarm()?.alarm)
        assertEquals(at(430), data.slots.single { it.alarm == third.id }.at)
        assertEquals(day + 1, adjustment(second, group, false, at(420), zone, data.skipped)?.day)
        assertNull(data.book.groups.find { it.mutedDay == day })
        assertTrue(data.book.alarms.all { it.enabled })
    }

    @Test fun stoppingAnyEarlierRingCanSkipBackupsButTimeoutAndSnoozeCannot() {
        val data = start(first, second, third.copy(skipIfStopped = true))
        assertTrue(data.answer(Answer.NAP).skipped.isEmpty())
        val missed = data.answer(Answer.TIMEOUT)
        assertTrue(missed.skipped.isEmpty())
        assertEquals(second.id, missed.nextAlarm()?.alarm)
        val afterSecond = missed.collectDue(at(425), 0, zone).answer(Answer.STOP, at(425))
        assertEquals(third.id, afterSecond.skipped.single().alarm)
        val off = data.updated(data.book.copy(alarms = listOf(first.copy(enabled = false), second)),
            at(420), reset = setOf(first.id), zone = zone)
        assertTrue(off.skipped.isEmpty())
        assertEquals(second.id, off.nextAlarm()?.alarm)
    }

    @Test fun stoppingOneOfTwoAlreadyDueRingsDoesNotSwallowTheOtherOrAPendingNap() {
        val pair = start(first, second.copy(minute = 420)).answer(Answer.STOP)
        assertEquals(second.id, pair.queue.single().alarm)
        val napping = start(first.copy(skipIfStopped = true), second.copy(minute = 422), third)
            .answer(Answer.NAP)
        val after = napping.collectDue(at(422), 0, zone).answer(Answer.STOP, at(422))
        assertEquals(napping.naps, after.naps)
        assertTrue(after.nextAlarm()?.snoozed == true)
        val collision = start(first, second).answer(Answer.NAP).collectDue(at(425), 0, zone)
        assertEquals(2, collision.queue.size)
        assertTrue(collision.answer(Answer.STOP, at(425)).queue.single().snoozed)
    }

    @Test fun restoredOccurrenceSurvivesAnotherDismissalAndAnAppRestart() {
        val backup = third.copy(skipIfStopped = true)
        val stopped = start(first, second.copy(skipIfStopped = false), backup).answer(Answer.STOP)
        val skip = stopped.skipped.single()
        assertSame(stopped, stopped.restoreSkipped(skip, skip.at, zone))
        val restored = stopped.restoreSkipped(skip, at(422), zone)
        assertTrue(restored.skipped.isEmpty())
        val restarted = clockJson.decodeFromString<ClockData>(clockJson.encodeToString(restored))
            .restore(at(424), 0, zoneChanged = false, cold = true, zone = zone)
        val after = restarted.collectDue(at(425), 0, zone).answer(Answer.STOP, at(425))
        assertEquals(third.id, after.nextAlarm()?.alarm)
        assertTrue(after.skipped.isEmpty())
        assertTrue(after.collectDue(at(430), 0, zone).restored.isEmpty())
    }

    @Test fun skippedOneShotCanBeRecoveredBeforeExpiryOnly() {
        val data = start(first, second.copy(days = 0, date = day)).answer(Answer.STOP)
        val slot = data.skipped.single()
        assertTrue(data.slots.none { it.alarm == second.id })
        val restored = data.restoreSkipped(slot, slot.at - 1, zone)
        assertEquals(slot.at, restored.nextWall())
        assertEquals(second.id, restored.collectDue(slot.at, 0, zone).queue.single().alarm)
        val expired = data.plan(slot.at, zone)
        assertFalse(requireNotNull(expired.book.alarm(second.id)).enabled)
        assertTrue(expired.skipped.isEmpty())
        assertSame(expired, expired.restoreSkipped(slot, slot.at + 1, zone))
    }

    @Test fun overnightBatchAndIndependentNextDayKeepTheirOwnGroupDates() {
        val now = at(1435)
        val series = batch(first.copy(minute = 1435), 2, 10, (now - 1).atZoneOf(zone))
        val tail = series.last().copy(skipIfStopped = true)
        val fresh = second.copy(minute = 5)
        val data = start(series.first(), tail, fresh, now = now).answer(Answer.STOP, now)
        assertEquals(Slot(tail.id, day + 1, at(5, day + 1)), data.skipped.single())
        assertEquals(fresh.id, data.nextAlarm()?.alarm)
        val restored = clockJson.decodeFromString<ClockData>(clockJson.encodeToString(data))
            .restore(at(1, day + 1), 0, zoneChanged = false, cold = true, zone = zone)
        assertEquals(data.skipped, restored.skipped)
        assertEquals(at(5, day + 2), restored.slots.single { it.alarm == tail.id }.at)
        assertEquals(fresh.id, restored.collectDue(at(5, day + 1), 0, zone).queue.single().alarm)
    }

    @Test fun snoozeThatCrossesMidnightStillBelongsToTheFirstBatch() {
        val now = at(1437)
        val tail = second.copy(minute = 8, carry = 1)
        val nextMorning = third.copy(skipIfStopped = true)
        val snoozed = start(first.copy(minute = 1437), tail, nextMorning, now = now).answer(Answer.NAP, now)
        val wake = at(2, day + 1)
        val data = snoozed.collectDue(wake, 0, zone).answer(Answer.STOP, wake)
        assertEquals(tail.id, data.skipped.single().alarm)
        assertEquals(nextMorning.id, data.nextAlarm()?.alarm)
    }

    @Test fun workdayAndOnceOnlyShiftRespectOriginalDateAndActualOrder() {
        val date = LocalDate.of(2026, 12, 31).toEpochDay()
        val work = group.copy(taiwan = true, rules = Rules(moveDay = date, minutes = 30))
        val now = at(20, date + 1)
        val original = first.copy(minute = 1430)
        val backup = second.copy(minute = 1435)
        val shifted = start(original, backup, g = work, now = now).answer(Answer.STOP, now)
        assertEquals(Slot(backup.id, date, at(25, date + 1)), shifted.skipped.single())
        assertEquals(at(1430, date + 4), shifted.nextWall())
        val earlier = second.copy(minute = 410, rules = Rules(moveDay = day, minutes = 25))
        assertEquals(at(435), start(first, earlier).answer(Answer.STOP).skipped.single().at)
    }

    @Test fun disabledRemovedOrReassignedAlarmsDoNotKeepAnOldSkip() {
        val data = start(first, second).answer(Answer.STOP)
        for (edited in listOf(second.copy(skipIfStopped = false), second.copy(group = other.id),
            second.copy(enabled = false))) {
            val changed = data.updated(data.book.copy(alarms = listOf(first, edited)), at(422), zone = zone)
            assertTrue(changed.skipped.isEmpty())
            if (edited.enabled) assertEquals(edited.id, changed.nextAlarm()?.alarm)
        }
        assertTrue(data.updated(Book(), at(422), zone = zone).skipped.isEmpty())
        assertTrue(data.updated(data.book, at(422), setOf(second.id), zone).skipped.isEmpty())
    }

    @Test fun signalPreviewQueueAndSnoozeKeepTheNoteAndTitle() {
        val data = start(first, second, third)
        assertEquals(group.name, data.queue.first().title)
        assertEquals("起床", data.queue.first().note)
        val after = data.answer(Answer.STOP)
        val next = requireNotNull(after.nextAlarm())
        assertEquals("出門", next.title)
        assertEquals("記得帶識別證", next.note)
        assertEquals(group.id, next.group)
        val due = after.collectDue(next.at, 0, zone)
        assertEquals(next.note, due.queue.single().note)
        assertEquals(next.note, due.answer(Answer.NAP, next.at).nextAlarm()?.note)
    }

    @Test fun oldBackupDefaultsAndNewBackupBoundaries() {
        val old = """{"version":1,"settings":{"alarms":[{"id":"legacy","minute":420,"days":127}]}}"""
        val legacy = importSettings(old).alarms.single()
        assertEquals("", legacy.note)
        assertFalse(legacy.skipIfStopped)
        val data = start(first, second.copy(note = "字".repeat(200))).answer(Answer.STOP)
        val saved = data.book.exportSettings()
        assertEquals(data.book, importSettings(saved))
        assertFalse(saved.contains("\"skipped\""))
        val bad = data.book.copy(alarms = listOf(first.copy(note = "字".repeat(201))))
        assertThrows(IllegalArgumentException::class.java) { importSettings(bad.exportSettings()) }
        val orphaned = data.book.copy(alarms = listOf(second.copy(group = "")))
        assertThrows(IllegalArgumentException::class.java) { importSettings(orphaned.exportSettings()) }
    }
}
