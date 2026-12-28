package xyz.qbie.qalarm

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class ScheduleTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private val monday = LocalDate.of(2026, 12, 28).toEpochDay()
    private fun time(day: Long, minute: Int) = LocalDate.ofEpochDay(day).atStartOfDay()
        .plusMinutes(minute.toLong()).atZone(zone).toInstant().toEpochMilli()
    private val morning = time(monday, 420)
    private val g = Group(name = "上班")
    private val a = Alarm(minute = 420, group = g.id, days = ALL_DAYS)
    private val b = Alarm(minute = 425, group = g.id, days = ALL_DAYS)
    private fun start(vararg alarms: Alarm) = ClockData(Book(listOf(g), alarms.toList())).plan(morning - 1, zone)

    @Test fun overnightBatchRotatesWeekMaskAndHandlesSingleDates() {
        val now = (morning - 1).atZoneOf(zone)
        val series = batch(Alarm(minute = 1435), 4, 5, now)
        assertEquals(listOf(1435, 0, 5, 10), series.map { it.minute })
        assertEquals(listOf(monday, monday + 1, monday + 1, monday + 1), series.map { it.date })
        assertEquals(4, series.distinctBy { it.id }.size)
        assertEquals(listOf(65, 3), batch(a.copy(minute = 1430, days = 65), 2, 10, now).map { it.days })
        assertThrows(IllegalArgumentException::class.java) { batch(a, 3, 720, now) }
        assertThrows(IllegalArgumentException::class.java) { batch(a, 49, 1, now) }
    }

    @Test fun enabledGroupPreservesIndividualSwitches() {
        val off = g.copy(enabled = false)
        assertNull(nextSlot(a, off, morning - 1, zone))
        assertNull(nextSlot(b.copy(enabled = false), g, morning - 1, zone))
        assertEquals(morning, nextSlot(a, g, morning - 1, zone)?.at)
    }

    @Test fun groupMoveUsesOneSourceDayAndResumesEvenAfterMidnight() {
        val moved = g.copy(rules = Rules(moveDay = monday, minutes = 30))
        for (item in listOf(a, b)) {
            val first = requireNotNull(nextSlot(item, moved, morning - 1, zone))
            assertEquals(time(monday, item.minute + 30), first.at)
            assertEquals(time(monday + 1, item.minute), nextSlot(item, moved, first.at, zone)?.at)
        }
        val late = a.copy(minute = 1435)
        val afterMidnight = time(monday + 1, 10)
        assertEquals(time(monday + 1, 25), nextSlot(late, moved, afterMidnight, zone)?.at)
    }

    @Test fun earlierTomorrowCanMoveIntoTodayWithoutRingingTwice() {
        val shifted = a.copy(minute = 5, rules = Rules(moveDay = monday + 1, minutes = -15))
        val slot = requireNotNull(nextSlot(shifted, null, morning, zone))
        assertEquals(monday + 1, slot.day)
        assertEquals(time(monday, 1430), slot.at)
        assertEquals(time(monday + 2, 5), nextSlot(shifted, null, slot.at, zone)?.at)
    }

    @Test fun pauseIsInclusiveWithExplicitExceptionsAndAutoResume() {
        val vacation = Rules(pauseFrom = monday, pauseTo = monday + 7)
        val paused = g.copy(rules = vacation)
        assertEquals(time(monday + 8, 420), nextSlot(a, paused, morning - 1, zone)?.at)
        val manual = g.copy(rules = vacation.copy(forces = setOf(monday + 2)))
        assertEquals(time(monday + 2, 420), nextSlot(a, manual, morning - 1, zone)?.at)
        val skip = a.copy(rules = Rules(skips = setOf(monday + 2)))
        assertEquals(time(monday + 8, 420), nextSlot(skip, manual, morning - 1, zone)?.at)
    }

    @Test fun officeCalendarOptInAndManualDatesDoNotRewriteOneShots() {
        val christmas = monday - 3
        assertFalse(g.taiwan)
        val work = g.copy(taiwan = true)
        val now = time(christmas, 360)
        assertEquals(christmas, nextSlot(a, g, now, zone)?.day)
        assertEquals(monday, nextSlot(a, work, now, zone)?.day)
        assertEquals(christmas, nextSlot(a.copy(days = 0, date = christmas), work, now, zone)?.day)
        val saturday = LocalDate.of(2025, 2, 8).toEpochDay()
        assertEquals(saturday, nextSlot(a.copy(days = MON_FRI), work, time(saturday, 0), zone)?.day)
        val unknown = LocalDate.of(2028, 1, 1).toEpochDay()
        assertEquals(unknown + 2, nextSlot(a, work, time(unknown, 0), zone)?.day)
    }

    @Test fun snoozeAndNextAlarmKeepDistinctKeysAndIgnoreStaleActions() {
        val first = start(a, b).collectDue(morning, 0, zone)
        val nap = first.answer(first.queue.single().key, Answer.NAP, morning, zone)
        assertTrue(nap.queue.isEmpty())
        val next = morning + 5 * MINUTE
        assertEquals(next, nap.nextWall())
        val pair = nap.collectDue(next, 0, zone)
        assertEquals(setOf(a.id, b.id), pair.queue.map { it.alarm }.toSet())
        assertEquals(1, pair.queue.count { it.snoozed })
        assertEquals(2, pair.queue.map { it.key }.distinct().size)
        val key = pair.queue.first().key
        val remaining = pair.answer(key, Answer.STOP, next, zone)
        assertEquals(1, remaining.queue.size)
        assertEquals(remaining, remaining.answer(key, Answer.STOP, next, zone))
        assertEquals(remaining, remaining.collectDue(next, 0, zone))
        assertEquals(time(monday + 1, 420), remaining.nextWall())
    }

    @Test fun groupDismissalLeavesOtherGroupAndTimerAlone() {
        val outside = Alarm(minute = a.minute, date = monday)
        val base = start(a, a.copy(id = uid()), outside, b, b.copy(id = uid(), days = 0, date = monday))
        val timer = TimerItem.start("提醒", 2, 1)
        val first = base.copy(timers = listOf(timer)).collectDue(morning, 2001, zone)
        val nap = first.answer(first.queue.first().key, Answer.NAP, morning, zone)
        val stopped = nap.answer(nap.queue.first().key, Answer.GROUP, morning, zone)
        assertTrue(stopped.naps.isEmpty())
        assertEquals(2, stopped.queue.size)
        assertTrue(stopped.queue.any { it.timer })
        assertTrue(stopped.queue.any { it.alarm == outside.id })
        assertEquals(monday, stopped.book.group(g.id)?.mutedDay)
        assertEquals(time(monday + 1, 420), stopped.nextWall())
        assertFalse(stopped.book.alarms.last().enabled)
    }

    @Test fun oneShotCanSnoozeButNeverRearmsByItself() {
        val fired = start(a.copy(days = 0, date = monday)).collectDue(morning, 0, zone)
        assertFalse(fired.book.alarms.single().enabled)
        val nap = fired.answer(fired.queue.single().key, Answer.NAP, morning, zone)
        assertNull(fired.nextWall())
        assertEquals(nap.naps, nap.updated(nap.book, morning).naps)
        assertTrue(nap.updated(nap.book, morning, setOf(a.id)).naps.isEmpty())
        assertTrue(nap.updated(Book(), morning).naps.isEmpty())
        assertEquals(monday + 1, fired.book.alarms.single().rearmed(morning.atZoneOf(zone)).date)
    }

    @Test fun aOneShotKeepsItsFutureDateButExpiresIfTheGroupWasDisabled() {
        val planned = a.copy(days = 0, date = monday + 20)
        assertEquals(planned.date, planned.rearmed(morning.atZoneOf(zone)).date)
        val data = ClockData(Book(listOf(g.copy(enabled = false)), listOf(planned)))
        assertTrue(data.plan(morning, zone).book.alarms.single().enabled)
        assertFalse(data.plan(time(monday + 20, 430), zone).book.alarms.single().enabled)
    }

    @Test fun groupStopUsesTheShiftedLocalDateForOneShots() {
        val later = a.copy(id = uid(), minute = 1430, days = 0, date = monday,
            rules = Rules(moveDay = monday, minutes = 30))
        val started = start(a, later).collectDue(morning, 0, zone)
        val dismissed = started.answer(started.queue.single().key, Answer.GROUP, morning, zone)
        assertTrue(dismissed.book.alarms.last().enabled)
        assertEquals(time(monday + 1, 20), dismissed.nextWall())
    }

    @Test fun lateDeliveryDoesNotRingStaleAlarm() {
        val result = start(a).collectDue(morning + 10 * MINUTE, 0, zone)
        assertTrue(result.queue.isEmpty())
        assertTrue(result.warning.isNotEmpty())
        assertEquals(monday + 1, result.slots.single().day)
    }

    @Test fun monotonicToolsRebaseOnceAfterReboot() {
        val timer = TimerItem.start("茶", 60, 1_000)
        val paused = TimerItem.start("湯", 30, 1_000).toggle(2_000)
        val data = ClockData(boot = 12, savedElapsed = 3_000, savedWall = morning,
            timers = listOf(timer, paused), watch = Watch(start = 1_000))
        assertEquals(data, data.rebase(12, morning + 3600_000, 4_000))
        val after = data.rebase(13, morning + 10_000, 500)
        assertEquals(48_000L, after.timers[0].leftAt(500))
        assertEquals(paused, after.timers[1])
        assertEquals(12_000L, after.watch.elapsedAt(500))
        assertEquals(1, data.rebase(13, morning + 11 * MINUTE, 2000).timers.size)
    }

    @Test fun missingAndRepeatedDstHoursAreResolvedOnce() {
        val ny = ZoneId.of("America/New_York")
        val spring = LocalDate.of(2026, 3, 8)
        val gap = requireNotNull(nextSlot(a.copy(minute = 150), null,
            spring.atStartOfDay(ny).toInstant().toEpochMilli(), ny))
        assertEquals("03:30", gap.at.atZoneOf(ny).format(hm))
        val fall = LocalDate.of(2026, 11, 1)
        val overlap = a.copy(minute = 90)
        val first = requireNotNull(nextSlot(overlap, null, fall.atStartOfDay(ny).toInstant().toEpochMilli(), ny))
        assertEquals(fall.plusDays(1).toEpochDay(), nextSlot(overlap, null, first.at, ny)?.day)
    }

    @Test fun zeroVolumeOrSystemMuteIsReportedWithoutChangingTheIndex() {
        assertTrue(alarmSilent(0, false))
        assertTrue(alarmSilent(6, true))
        assertFalse(alarmSilent(1, false))
        assertFalse(alarmSilent(6, false))
    }

    @Test fun selectedAlarmOverridesGroupAndDeviceDefaults() {
        val tone = Tone("content://local/file", "A.flac")
        val other = Tone("content://local/file2", "B.flac")
        val book = Book(groups = listOf(g.copy(tone = tone)), alarms = listOf(a), tone = other)
        assertEquals(other, book.toneFor(a.copy(group = "")))
        assertEquals(tone, book.toneFor(a))
        assertEquals(Tone(), book.toneFor(a.copy(tone = Tone())))
        assertEquals(1f, alarmGain(0, 0), 0f)
        assertEquals(0.1f, alarmGain(0, 10), .001f)
        assertEquals(1f, alarmGain(10_000, 10), 0f)
        assertEquals(1f, alarmGain(120_000, 60), 0f)
    }

    @Test fun backupRoundTripAndUntrustedInputs() {
        val book = Book(groups = listOf(g), alarms = listOf(a, b))
        val raw = book.exportSettings()
        assertEquals(book, importSettings(raw))
        assertEquals(ClockData(book), clockJson.decodeFromString<ClockData>(clockJson.encodeToString(ClockData(book))))
        for (bad in listOf(
            book.copy(snooze = 0),
            book.copy(alarms = listOf(a.copy(minute = 1440))),
            book.copy(alarms = listOf(a.copy(group = "missing"))),
            book.copy(alarms = listOf(a, a)),
            book.copy(cities = listOf("invalid/timezone")),
            book.copy(tone = Tone("file:///bad", "x")),
            book.copy(tone = Tone("https://example.org", "x")),
            book.copy(presets = listOf(-2)),
            book.copy(groups = listOf(g.copy(rules = Rules(pauseTo = Long.MAX_VALUE))))
        )) assertThrows(IllegalArgumentException::class.java) { importSettings(bad.exportSettings()) }
        assertThrows(IllegalArgumentException::class.java) { importSettings("not json") }
    }
}
