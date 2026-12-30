package xyz.qbie.qalarm

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class AlarmChecksTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private val today = LocalDate.of(2026, 12, 30)
    private val day = today.toEpochDay()
    private val now = today.atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
    private val group = Group(name = "Morning")
    private val wake = Alarm(minute = 420, group = group.id, days = ALL_DAYS, name = "Wake",
        note = "Private note", tone = Tone("content://audio/example", "Private file"))
    private val backup = wake.copy(id = uid(), minute = 425, name = "Backup", skipIfStopped = true)
    private val alarms = ClockData(Book(groups = listOf(group), alarms = listOf(wake, backup))).plan(now, zone)
    private val due = now + 60 * MINUTE
    private val ringing = alarms.collectDue(due, 0, zone)
    private val head = ringing.queue.single()

    @Test fun onlyTheCurrentPlayingAlarmGetsAnAnswer() {
        fun result(action: Answer, via: StopMethod? = null) =
            head.answerEntry(head.key, action, via?.name, null, due)?.event
        assertEquals(AlarmEvent.SLIDE, result(Answer.STOP, StopMethod.SLIDE))
        assertEquals(AlarmEvent.VOLUME, result(Answer.STOP, StopMethod.VOLUME))
        assertEquals(AlarmEvent.STOP, result(Answer.STOP))
        assertEquals(AlarmEvent.TIMEOUT, result(Answer.TIMEOUT))
        assertEquals(AlarmEvent.GROUP, result(Answer.GROUP))
        assertEquals(AlarmEvent.SNOOZE, result(Answer.NAP))
        assertNull(head.answerEntry("stale", Answer.STOP, null, null, due))
        assertNull(head.answerEntry(head.key, Answer.STOP, null, head, due))
        assertNull(head.copy(timer = true).answerEntry(head.key, Answer.STOP, null, null, due))
    }

    @Test fun historyIsSeparateFromSettingsAndDoesNotIncludeNotesOrSoundFiles() {
        val row = head.entry(AlarmEvent.RING, due + 500)
        assertEquals(AlarmEntry(AlarmEvent.RING, due + 500, due, "Wake", false), row)
        assertFalse(row.toString().contains("Private"))
        assertFalse(row.toString().contains("content://"))
        assertFalse(alarms.book.exportSettings().contains("route"))
        assertEquals(now - 30L * 86_400_000, historyCutoff(now))
    }

    @Test fun autoSkippedBackupIsIndependentOfLaterDismissals() {
        val done = ringing.answer(head.key, Answer.STOP, due, zone)
        val skipped = historyChanges(ringing, done, due, zone).single()
        assertEquals(AlarmEvent.BACKUP, skipped.event)
        assertEquals(due + 5 * MINUTE, skipped.scheduled)
        val restored = done.restoreSkipped(done.skipped.single(), due + 1, zone)
        assertEquals(AlarmEvent.RESTORE, historyChanges(done, restored, due + 1, zone).single().event)
        assertTrue(historyChanges(done, done.plan(due + 30_000, zone), due + 30_000, zone).isEmpty())
        for (answer in listOf(Answer.NAP, Answer.TIMEOUT)) {
            val independent = ringing.answer(head.key, answer, due, zone)
            assertTrue(historyChanges(ringing, independent, due, zone).isEmpty())
        }
    }

    @Test fun batchSkipAndUndoLogEachMemberOnce() {
        val batch = alarms.nextBatch(group.id, now, zone)
        val after = requireNotNull(alarms.skipBatch(group.id, batch, now, zone))
        assertEquals(List(2) { AlarmEvent.GROUP_SKIP }, historyChanges(alarms, after, now, zone).map { it.event })
        assertEquals(List(2) { AlarmEvent.RESTORE }, historyChanges(after, alarms, now, zone).map { it.event })
        assertTrue(after.overnight(now, zone).alarms.isEmpty())
        assertEquals(2, after.overnight(now, zone).skipped.size)
        val moved = after.plan(now, ZoneId.of("Asia/Tokyo"))
        assertTrue(historyChanges(after, moved, now, ZoneId.of("Asia/Tokyo")).isEmpty())
    }

    @Test fun dateExceptionsIncludeOnlyRealOccurrencesAndRespectIndividualForces() {
        val forced = wake.copy(rules = Rules(forces = setOf(day)))
        val before = alarms.updated(alarms.book.copy(alarms = listOf(forced, backup)), now, zone = zone)
        val skip = group.copy(rules = Rules(skips = setOf(day)))
        val after = before.updated(before.book.copy(groups = listOf(skip)), now, zone = zone)
        val result = historyChanges(before, after, now, zone).single()
        assertEquals("Backup", result.title)
        assertEquals(AlarmEvent.GROUP_SKIP, result.event)
        assertEquals(AlarmEvent.RESTORE, historyChanges(after, before, now, zone).single().event)
        assertEquals(listOf(wake.id), after.overnight(now, zone).alarms.map { it.alarm })
        assertEquals(listOf(backup.id), after.overnight(now, zone).skipped.map { it.alarm })
        val disabled = before.updated(before.book.copy(groups = listOf(skip.copy(enabled = false))), now, zone = zone)
        assertTrue(historyChanges(before, disabled, now, zone).isEmpty())
    }

    @Test fun previouslyScheduledDateAndQuickNapSkipsAreVisible() {
        val changed = wake.copy(rules = Rules(skips = setOf(day)))
        val after = alarms.updated(alarms.book.copy(alarms = listOf(changed, backup)), now, zone = zone)
        assertEquals(AlarmEvent.SKIP, historyChanges(alarms, after, now, zone).single().event)
        assertEquals(AlarmEvent.RESTORE, historyChanges(after, alarms, now, zone).single().event)
        val nap = alarms.withNap(15, now, "Nap")
        val skip = historyChanges(nap, alarms, now, zone).single()
        assertTrue(skip.quickNap)
        assertEquals(AlarmEvent.SKIP, skip.event)
        assertEquals("", skip.title)
    }

    @Test fun dismissGroupAlsoSkipsPendingMembersButNotOtherGroups() {
        val done = ringing.answer(head.key, Answer.GROUP, due, zone)
        val skipped = historyChanges(ringing, done, due, zone).single()
        assertEquals("Backup", skipped.title)
        assertEquals(AlarmEvent.GROUP_SKIP, skipped.event)
    }

    @Test fun lateDeadlineIsNotAPlaybackEvent() {
        val late = due + 10 * MINUTE
        val next = alarms.collectDue(late, 0, zone)
        val missed = historyChanges(alarms, next, late, zone).single()
        assertEquals(AlarmEvent.MISSED, missed.event)
        assertEquals(due, missed.scheduled)
    }

    @Test fun morningWindowIncludesSnoozesAndOvernightMovesButExcludesNoon() {
        val night = today.minusDays(1).atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
        val shifted = wake.copy(minute = 23 * 60 + 55, rules = Rules(moveDay = day - 1, minutes = 15))
        val noon = backup.copy(minute = 720)
        val schedule = ClockData(Book(listOf(group), listOf(shifted, noon))).withNap(20, night, "Nap").plan(night, zone)
        val check = schedule.overnight(night, zone)
        assertEquals(now + 6 * 60 * MINUTE, check.until)
        assertEquals(listOf(night + 20 * MINUTE, now - 350 * MINUTE), check.alarms.map { it.at })
        assertEquals(check.until, schedule.overnight(now, zone).until)
        assertTrue(schedule.overnight(now, zone).alarms.isEmpty())
    }

    @Test fun noonUsesLocalTimeAcrossDaylightSaving() {
        val newYork = ZoneId.of("America/New_York")
        val night = LocalDate.of(2027, 3, 13).atTime(22, 0).atZone(newYork).toInstant().toEpochMilli()
        assertEquals(night + 13 * 60 * MINUTE, ClockData().overnight(night, newYork).until)
    }
}
