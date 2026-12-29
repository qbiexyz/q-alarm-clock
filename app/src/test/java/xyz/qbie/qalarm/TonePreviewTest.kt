package xyz.qbie.qalarm

import org.junit.Assert.*
import org.junit.Test

class TonePreviewTest {
    private val wall = 1_800_000_000_000L
    private val elapsed = 35_000L
    private val alert = Signal(at = wall, title = "Wake up")

    private fun allowed(state: ClockData) =
        state.canPreviewTone(wall, elapsed, audible = false, testing = false)

    @Test fun draftUsesTheSameSoundPriorityAsRingingWithoutChangingTheBook() {
        val group = Group(name = "Work", tone = Tone("content://test/group", "Group"))
        val stored = Alarm(minute = 420, group = group.id)
        val book = Book(groups = listOf(group), alarms = listOf(stored),
            tone = Tone("content://test/default", "Default"))
        val draft = stored.copy(tone = Tone("content://test/draft", "Draft"))
        assertEquals(draft.tone, book.toneFor(draft))
        assertEquals(Tone(), book.toneFor(draft.copy(tone = Tone())))
        assertEquals(group.tone, book.toneFor(draft.copy(tone = null)))
        assertEquals(book.tone, book.toneFor(draft.copy(group = "", tone = null)))
        val state = ClockData(book = book, slots = listOf(Slot(stored.id, 1, wall + MINUTE)))
        assertEquals(group.tone, state.nextAlarm()?.tone)
        assertNull(book.alarms.single().tone)
    }

    @Test fun previewYieldsToQueuedOrAudibleAlertsAndSpeakerTests() {
        val idle = ClockData()
        assertTrue(allowed(idle))
        assertFalse(allowed(idle.copy(queue = listOf(alert))))
        assertFalse(allowed(idle.copy(queue = listOf(alert.copy(timer = true)))))
        assertFalse(idle.canPreviewTone(wall, elapsed, audible = true, testing = false))
        assertFalse(idle.canPreviewTone(wall, elapsed, audible = false, testing = true))
    }

    @Test fun alarmsAndSnoozesBlockFromTheirExactWallDeadline() {
        val slot = Slot("alarm", 1, wall)
        assertTrue(allowed(ClockData(slots = listOf(slot.copy(at = wall + 1)))))
        assertFalse(allowed(ClockData(slots = listOf(slot))))
        assertFalse(allowed(ClockData(naps = listOf(alert.copy(snoozed = true)))))
    }

    @Test fun countdownUsesElapsedTimeAndPausedTimersDoNotBlock() {
        val timer = TimerItem.start("Tea", 1, elapsed - 1_000)
        assertFalse(allowed(ClockData(timers = listOf(timer))))
        assertTrue(allowed(ClockData(timers = listOf(timer.copy(end = elapsed + 1)))))
        assertTrue(allowed(ClockData(timers = listOf(timer.toggle(elapsed - 100)))))
    }
}
