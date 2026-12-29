package xyz.qbie.qalarm

import org.junit.Assert.*
import org.junit.Test

class TimingTest {
    @Test fun stopwatchExcludesPausedTimeAndTracksCumulativeLaps() {
        val paused = Watch().toggle(1_000).lap(2_100).toggle(3_000)
        assertEquals(2_000L, paused.elapsedAt(100_000))
        assertEquals(paused, paused.lap(4_000))
        val running = paused.toggle(100_000).lap(100_400).lap(100_900)
        assertEquals(listOf(1_100L, 2_400L, 2_900L), running.laps)
        assertEquals(listOf(1_100L, 1_300L, 500L), running.splits())
        assertEquals(3_500L, running.elapsedAt(101_500))
    }

    @Test fun duplicateOrExcessLapsDoNotStopTheWatch() {
        val running = Watch().toggle(1).lap(2)
        assertEquals(running, running.lap(2))
        val full = running.copy(laps = (1L..MAX_LAPS.toLong()).toList())
        assertEquals(full, full.lap(5_000))
        assertEquals(4_999L, full.elapsedAt(5_000))
    }

    @Test fun parallelTimersKeepIndependentIdsAndFractionalTime() {
        val first = TimerItem.start(" 茶 ", 60, 1_000)
        val other = TimerItem.start("", 60, 1_000)
        assertNotEquals(first.id, other.id)
        assertEquals("茶", first.label)
        assertEquals("", other.label)
        val paused = first.toggle(1_125)
        assertEquals(59_875L, paused.leftAt(100_000))
        assertEquals(0L, other.leftAt(100_000))
        val resumed = paused.toggle(100_000)
        assertEquals(159_875L, resumed.end)
        assertEquals(1L, resumed.leftAt(159_874))
        assertEquals(first.id, resumed.id)
    }

    @Test fun extraMinutePreservesRunningStateAndOriginalDuration() {
        val initial = TimerItem.start("烤箱", 90, 2_000)
        val extended = initial.addMinute(2_500)
        assertEquals(152_000L, extended.end)
        assertEquals(149_500L, extended.leftAt(2_500))
        val paused = extended.toggle(3_000).addMinute(3_500)
        assertEquals(0L, paused.end)
        assertEquals(209_000L, paused.remaining)
        assertEquals(initial.copy(end = 0), paused.reset(8_000))
        assertEquals(initial.copy(end = 0), extended.reset(8_000))
    }

    @Test fun limitsAndExpiryWinOverStaleControls() {
        val timer = TimerItem.start("", 1, 1_000)
        assertEquals(timer, timer.toggle(2_000))
        assertEquals(timer, timer.addMinute(2_001))
        assertEquals(timer, timer.reset(2_002))
        val longest = TimerItem.start("", 359_999, 1)
        assertEquals(longest, longest.addMinute(1))
        assertEquals(MAX_TIMER_MS, longest.addMinute(60_001).leftAt(60_001))
    }

    @Test fun validateClockPartsAndRejectZero() {
        assertEquals(1, inputSeconds("", "", "1"))
        assertEquals(3_602, inputSeconds("1", "00", "02"))
        assertEquals(359_999, inputSeconds("99", "59", "59"))
        assertNull(inputSeconds("", "00", "0"))
        assertNull(inputSeconds("100", "1", "1"))
        assertNull(inputSeconds("", "60", "0"))
        assertNull(inputSeconds("", "01", "60"))
        assertNull(inputSeconds("-1", "", ""))
        assertNull(inputSeconds("x", "1", "0"))
    }

    @Test fun elapsedAndRemainingUseDifferentRounding() {
        assertEquals("00:00.99", stopwatchDigits(999))
        assertEquals("01:00:00.00", stopwatchDigits(3_600_000))
        assertEquals("100:00:00.01", stopwatchDigits(360_000_010))
        assertEquals("00:00", countdownDigits(0))
        assertEquals("00:01", countdownDigits(1))
        assertEquals("01:00", countdownDigits(60_000))
        assertEquals("01:01", countdownDigits(60_001))
        assertEquals("01:00:00", countdownDigits(3_599_999))
        assertEquals("1 小時 2 秒", durationText(3_602, "小時", "分鐘", "秒"))
        assertEquals("5 分鐘", durationText(300, "小時", "分鐘", "秒"))
    }

    @Test fun unnamedTimersRemainLocalizableAndUserLabelsArePreserved() {
        assertTrue(TimerItem.start("  ", 60, 1_000).label.isEmpty())
        for (name in listOf("計時器", "Timer", "Tea 10%", "煮麵 3 min")) {
            val timer = TimerItem.start(name, 60, 1_000)
            assertEquals(name, timer.label)
            assertEquals(name, clockJson.decodeFromString<TimerItem>(clockJson.encodeToString(timer)).label)
        }
    }

    @Test fun durationsAreIndependentOfWallClockConventions() {
        assertEquals("25 h 15 min 3 s", durationText(90_903, "h", "min", "s"))
        assertEquals("1 min", durationText(60, "h", "min", "s"))
        assertEquals("99:59:59", countdownDigits(MAX_TIMER_MS))
        assertEquals("25:15:03.00", stopwatchDigits(90_903_000))
    }
}
