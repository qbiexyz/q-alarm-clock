package xyz.qbie.qalarm

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class AlarmBoundaryTest {
    private val taipei = ZoneId.of("Asia/Taipei")
    private val monday = LocalDate.of(2026, 12, 28)
    private fun at(date: LocalDate, h: Int = 7, m: Int = 0) =
        date.atTime(h, m).atZone(taipei).toInstant().toEpochMilli()

    @Test fun everyNonemptyWeekSelectionIsStrictlyFutureAtTheMinuteBoundary() {
        for (mask in 1..127) {
            val a = Alarm(id = "weekly", minute = 420, days = mask)
            for (i in 0L..6L) {
                val day = monday.plusDays(i)
                for (offset in listOf(-1L, 0L, 1L)) {
                    val now = at(day) + offset
                    val expected = (0L..7L).map { day.plusDays(it) }.first {
                        at(it) > now && mask and (1 shl (it.dayOfWeek.value - 1)) != 0
                    }
                    val slot = requireNotNull(nextSlot(a, null, now, taipei))
                    assertEquals(expected.toEpochDay(), slot.day)
                    assertEquals(at(expected), slot.at)
                }
            }
        }
    }

    @Test fun maximumSimultaneousBatchSurvivesPersistenceAndIgnoresRepeatedStop() {
        val time = at(monday)
        val alarms = List(ALARM_LIMIT) {
            Alarm(id = "alarm-$it", minute = 420, days = ALL_DAYS)
        }
        val due = ClockData(book = Book(alarms = alarms))
            .plan(time - 1, taipei).collectDue(time, 1_000, taipei)
        val restored = clockJson.decodeFromString<ClockData>(clockJson.encodeToString(due))
        assertEquals(ALARM_LIMIT, restored.queue.map { it.key }.distinct().size)
        assertEquals(alarms.map { it.id }, restored.queue.map { it.alarm })
        assertEquals(at(monday.plusDays(1)), restored.nextWall())
        var data = restored
        for (signal in restored.queue) {
            val after = data.answer(signal.key, Answer.STOP, time, taipei)
            assertEquals(data.queue.size - 1, after.queue.size)
            assertEquals(after, after.answer(signal.key, Answer.STOP, time, taipei))
            data = after
        }
        assertTrue(data.queue.isEmpty())
        assertEquals(ALARM_LIMIT, data.slots.size)
    }

    @Test fun dismissingTodayKeepsTomorrowsSnoozeAndRepetition() {
        val date = monday.plusDays(1)
        val group = Group(id = "work", name = "Work")
        val alarms = listOf(
            Alarm(id = "a", minute = 1437, days = ALL_DAYS, group = group.id),
            Alarm(id = "b", minute = 1439, days = ALL_DAYS, group = group.id)
        )
        val first = at(monday, 23, 57)
        val second = at(monday, 23, 59)
        val start = ClockData(book = Book(groups = listOf(group), alarms = alarms))
            .plan(first - 1, taipei).collectDue(first, 1, taipei)
        val snoozed = start.answer(start.queue.single().key, Answer.NAP, first, taipei)
        val simultaneous = snoozed.collectDue(second, 2, taipei)
        val quiet = simultaneous.answer(simultaneous.queue.single().key, Answer.GROUP, second, taipei)
        assertTrue(quiet.queue.isEmpty())
        assertEquals(at(date, 0, 2), quiet.nextWall())
        val afterMidnight = quiet.collectDue(at(date, 0, 2), 3, taipei)
        assertTrue(afterMidnight.queue.single().snoozed)
        assertEquals(at(date, 23, 57), afterMidnight.nextWall())
    }

    @Test fun disabledOrDeletedAlarmsDoNotLeaveOrphanedSnoozes() {
        val a = Alarm(id = "a", minute = 420, days = ALL_DAYS, group = "g")
        val group = Group(id = "g", name = "Group")
        val now = at(monday)
        val due = ClockData(Book(groups = listOf(group), alarms = listOf(a)))
            .plan(now - 1, taipei).collectDue(now, 1, taipei)
        val napping = due.answer(due.queue.single().key, Answer.NAP, now, taipei)
        assertTrue(napping.updated(Book(), now).naps.isEmpty())
        val disabled = napping.book.copy(groups = listOf(group.copy(enabled = false)))
        assertTrue(napping.updated(disabled, now).naps.isEmpty())
        val individual = napping.book.copy(alarms = listOf(a.copy(enabled = false)))
        assertTrue(napping.updated(individual, now, setOf(a.id)).naps.isEmpty())
    }
}
