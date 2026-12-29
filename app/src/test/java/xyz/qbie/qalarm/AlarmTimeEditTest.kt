package xyz.qbie.qalarm

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class AlarmTimeEditTest {
    private val now = ZonedDateTime.parse("2026-12-29T08:00:10+08:00[Asia/Taipei]")
    private val today = now.toLocalDate().toEpochDay()

    @Test fun movingAnUpcomingOneShotEarlierRollsOnlyPastTimesToTomorrow() {
        val current = Alarm(minute = 540, date = today, name = "出門", note = "帶鑰匙")
        assertEquals(current.copy(minute = 480, date = today + 1), current.withTime(480, now))
        assertEquals(current.copy(minute = 481), current.withTime(481, now))
        val future = current.copy(date = today + 4)
        assertEquals(future.copy(minute = 483), future.withTime(483, now))
    }

    @Test fun changingOrConfirmingTimePreservesExplicitSwitchAndOtherFields() {
        val alarm = Alarm(minute = 540, days = ALL_DAYS, enabled = false, lastDay = today,
            note = "備註", name = "鬧鐘", group = "work", skipIfStopped = true)
        assertEquals(alarm, alarm.withTime(540, now))
        assertEquals(alarm.copy(minute = 7, lastDay = 0), alarm.withTime(7, now))
    }
}
