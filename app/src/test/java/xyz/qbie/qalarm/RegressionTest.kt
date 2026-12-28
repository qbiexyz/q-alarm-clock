package xyz.qbie.qalarm

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class RegressionTest {
    @Test fun onlyAnUnlockedInteractiveForegroundScreenReplacesTheFullScreenIntent() {
        for (screens in 0..2) for (interactive in listOf(false, true)) for (locked in listOf(false, true)) {
            val shouldInterrupt = screens == 0 || !interactive || locked
            assertEquals(!shouldInterrupt, ringInApp(screens, interactive, locked))
        }
    }

    private val zone = ZoneId.of("Asia/Taipei")
    private val day = LocalDate.of(2026, 12, 28).toEpochDay()
    private fun stamp(day: Long, time: Int) = shiftedTime(day, time, 0, zone).toInstant().toEpochMilli()
    private val morning = stamp(day, 420)
    private val alarm = Alarm(minute = 420, days = ALL_DAYS)
    private val planned = ClockData(book = Book(alarms = listOf(alarm))).plan(morning - 2_000, zone)

    @Test fun editingOnlyTheTimeKeepsAnExplicitSingleDate() {
        val later = LocalDate.of(2027, 1, 15).toEpochDay()
        val original = alarm.copy(days = 0, date = later)
        val now = stamp(day, 480).atZoneOf(zone)
        assertEquals(later, editDate(original, 425, 0, 0, now))
        assertEquals(day + 1, editDate(null, 425, 0, 0, now))
        assertEquals(day + 2, editDate(original, 425, 0, day + 2, now))
        assertEquals(0L, editDate(original, 425, ALL_DAYS, 0, now))
    }

    @Test fun delayedOneShotStillKeepsItsSourceDateAfterMidnight() {
        val original = alarm.copy(days = 0, minute = 1435, date = day, rules = Rules(moveDay = day, minutes = 30))
        val now = stamp(day + 1, 5)
        assertEquals(day, editDate(original, 1435, 0, 0, now.atZoneOf(zone)))
        val next = requireNotNull(adjustment(original, null, false, now, zone))
        assertEquals(day, next.target)
        assertEquals(stamp(day + 1, 25), next.at)
        assertEquals(stamp(day + 1, 35), next.preview(40, zone))
    }

    @Test fun nextAdjustmentDoesNotReuseLastOccurrence() {
        val changed = alarm.copy(rules = Rules(moveDay = day, minutes = 60))
        val stillWaiting = requireNotNull(adjustment(changed, null, false, stamp(day, 435), zone))
        assertEquals(day, stillWaiting.target)
        assertTrue(stillWaiting.preview(10, zone) < stamp(day, 435))
        val after = requireNotNull(adjustment(changed, null, false, stamp(day, 481), zone))
        assertEquals(day + 1, after.target)
        assertEquals(stamp(day + 1, 450), after.preview(30, zone))
    }

    @Test fun personalShiftPreviewReplacesGroupShiftExactly() {
        val g = Group(name = "工作", rules = Rules(moveDay = day, minutes = 30))
        val target = requireNotNull(adjustment(alarm, g, false, morning - 1, zone))
        val test = alarm.copy(rules = Rules(moveDay = target.target, minutes = 15))
        assertEquals(stamp(day, 435), target.preview(15, zone))
        assertEquals(target.preview(15, zone), nextSlot(test, g, morning - 1, zone)?.at)
    }

    @Test fun previewUsesLocalCivilTimeAcrossASpringGap() {
        val ny = ZoneId.of("America/New_York")
        val d = LocalDate.of(2027, 3, 14)
        val target = requireNotNull(adjustment(alarm.copy(minute = 90), null, false,
            d.atStartOfDay(ny).toInstant().toEpochMilli(), ny))
        assertEquals("03:30", target.preview(120, ny).atZoneOf(ny).format(hm))
    }

    @Test fun longVacationAndThreeSkippedMondaysDoNotLoseTheSchedule() {
        val end = LocalDate.of(2027, 12, 31).toEpochDay()
        val g = Group(name = "休假", rules = Rules(pauseFrom = day, pauseTo = end,
            skips = setOf(end + 3, end + 10, end + 17)))
        val next = requireNotNull(nextSlot(alarm.copy(days = 1), g, morning - 1, zone))
        assertEquals("2028-01-24", LocalDate.ofEpochDay(next.day).toString())
    }

    @Test fun workdayBatchCrossingNewYearKeepsItsSourceWorkday() {
        val d = LocalDate.of(2026, 12, 31).toEpochDay()
        val group = Group(name = "跨年", taiwan = true)
        val start = stamp(d, 1430)
        val tail = batch(alarm.copy(minute = 1435, days = MON_FRI), 2, 5, start.atZoneOf(zone)).last()
        assertEquals(stamp(d + 1, 0), nextSlot(tail, group, start, zone)?.at)
        val shifted = group.copy(rules = Rules(moveDay = d, minutes = 30))
        assertEquals(stamp(d + 1, 30), nextSlot(tail, shifted, start, zone)?.at)
        val paused = group.copy(rules = Rules(skips = setOf(d)))
        assertEquals(stamp(d + 5, 0), nextSlot(tail, paused, start, zone)?.at)
    }

    @Test fun timerAlreadyRingingDoesNotBlockTheAlarmSpeaker() {
        val timer = Signal(at = morning - 30_000L, timer = true, title = "茶")
        val due = planned.copy(queue = listOf(timer)).collectDue(morning, 1234, zone)
        assertFalse(due.queue.first().timer)
        assertEquals(timer, due.queue.last())
        assertEquals(due, due.answer(timer.key, Answer.STOP, morning, zone))
        assertEquals(timer, due.answer(due.queue.first().key, Answer.STOP, morning, zone).queue.single())
    }

    @Test fun changingOnlyALabelKeepsAnActiveSnooze() {
        val first = planned.collectDue(morning, 0, zone)
        val napping = first.answer(first.queue.single().key, Answer.NAP, morning, zone)
        val edited = napping.book.copy(alarms = listOf(napping.book.alarms.single().copy(name = "新名稱")))
        val result = napping.updated(edited, morning)
        assertEquals(napping.naps, result.naps)
        assertEquals(morning + 5 * MINUTE, result.naps.single().at)
    }

    @Test fun smallClockCorrectionConsumesDueSlotButTimezoneChangeReinterpretsIt() {
        val corrected = planned.restore(morning + 2_000, 0, false, true, zone)
        assertEquals(alarm.id, corrected.queue.single().alarm)
        assertEquals(stamp(day + 1, 420), corrected.nextWall())
        val late = planned.restore(morning + 15 * MINUTE, 0, false, true, zone)
        assertTrue(late.queue.isEmpty())
        assertTrue(late.warning.isNotEmpty())
        val changed = planned.restore(morning + 2_000, 0, true, true, ZoneId.of("Asia/Bangkok"))
        assertTrue(changed.queue.isEmpty())
        assertEquals(morning + 60 * MINUTE, changed.nextWall())
    }

    @Test fun coldRestartDoesNotReplayAnExpiredOrFutureSignal() {
        val old = Signal(at = morning - 10 * MINUTE, title = "過期")
        val recent = Signal(at = morning - 30_000, title = "近期")
        val future = Signal(at = morning + 1, title = "未來")
        val data = ClockData(queue = listOf(old, recent, future))
        assertEquals(listOf(recent), data.freshQueue(morning, true).queue)
        assertEquals(data, data.freshQueue(morning, false))
    }

    @Test fun lastPermittedNewYearBatchCanBeRestored() {
        val last = LocalDate.of(2100, 12, 31).toEpochDay()
        val alarms = batch(Alarm(minute = 1435, date = last), 2, 5, morning.atZoneOf(zone))
        val book = Book(alarms = alarms)
        assertEquals(book, importSettings(book.exportSettings()))
    }
}
