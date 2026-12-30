package xyz.qbie.qalarm

import org.junit.Assert.*
import org.junit.Test

class TimingTest {
    @Test fun copyOnlyCompletedLapsInOrderWithEveryTiedFastestSplit() {
        val watch = Watch(start = 9_000L, elapsed = 5_000L, laps = listOf(1_250L, 3_750L, 5_000L))
        val results = LapResults(watch)
        assertEquals(
            "分圈\t單圈\t累計\n1\t00:01.25\t00:01.25\t最快\n2\t00:02.50\t00:03.75\t最慢\n3\t00:01.25\t00:05.00\t最快",
            results.report("分圈", "單圈", "累計") {
                when (it) {
                    LapRank.FASTEST -> "最快"
                    LapRank.SLOWEST -> "最慢"
                    LapRank.NORMAL -> ""
                }
            },
        )
        assertEquals(6_000L, watch.elapsedAt(10_000))
        assertEquals("", LapResults(Watch()).report("Lap", "Time", "Total") { "" })
        val tied = LapResults(Watch(laps = listOf(500L, 1_000L)))
        assertEquals(LapRank.NORMAL, tied.rank(0))
        assertEquals(LapRank.NORMAL, tied.rank(1))
        assertEquals(LapRank.NORMAL, LapResults(Watch(laps = listOf(500L))).rank(0))
    }

    @Test fun namedPresetsCoexistWithLegacyDurationsAndKeepTheirNamesThroughBackup() {
        val legacy = importSettings("""{"version":2,"settings":{"presets":[60,300,900]}}""")
        val tea = TimerPreset(300, "泡茶")
        val eggs = TimerPreset(300, "Eggs")
        val updated = legacy.withTimerPresets(legacy.timerPresets() + tea + eggs)
        assertEquals(legacy.presets, updated.presets)
        assertEquals(listOf(TimerPreset(60), TimerPreset(300), tea, eggs, TimerPreset(900)), updated.timerPresets())
        val restored = importSettings(updated.exportSettings())
        assertEquals(updated, restored)
        val reduced = restored.withTimerPresets(restored.timerPresets() - tea)
        assertEquals(listOf(eggs), reduced.namedPresets)
        assertEquals(legacy.presets, reduced.presets)
        assertTrue(reduced.withTimerPresets(emptyList()).timerPresets().isEmpty())
    }

    @Test fun presetLimitsApplyAcrossBothListsAndRejectAmbiguousOrInvalidNames() {
        val names = (1..MAX_PRESETS).map { TimerPreset(1, "Tea $it") }
        assertTrue(validTimerPresets(emptyList(), names))
        assertFalse(validTimerPresets(listOf(1), names))
        assertFalse(validTimerPresets(listOf(1, 1), emptyList()))
        assertFalse(validTimerPresets(emptyList(), listOf(names.first(), names.first())))
        assertTrue(validTimerPresets(listOf(1), listOf(TimerPreset(359_999, "a".repeat(40)))))
        for (bad in listOf("", " ", "Tea ", "a\nb", "a".repeat(41))) {
            val data = Book(namedPresets = listOf(TimerPreset(60, bad)))
            assertTrue(runCatching { importSettings(data.exportSettings()) }.isFailure)
        }
        for (bad in listOf(0, -1, 360_000, Int.MAX_VALUE)) {
            assertFalse(validTimerPresets(listOf(bad), emptyList()))
            assertFalse(validTimerPresets(emptyList(), listOf(TimerPreset(bad, "Tea"))))
        }
    }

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
        assertEquals(initial.copy(end = 0, revision = paused.revision + 1, idle = true), paused.reset(8_000))
        assertEquals(initial.copy(end = 0, revision = extended.revision + 1, idle = true), extended.reset(8_000))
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

    private fun TimerItem.command(action: TimerAction, boot: Int = 5) = TimerCommand(id, revision, boot, action)

    @Test fun notificationActionsTargetOneTimerAndNeverApplyTwice() {
        val first = TimerItem.start("Tea", 60, 1_000)
        val second = TimerItem.start("Tea", 60, 1_000)
        val original = listOf(first, second)
        val extend = second.command(TimerAction.ADD_MINUTE)
        val longer = extend.applyTo(original, 5, 1_345, true)
        assertSame(first, longer.first())
        assertEquals(121_000L, longer.last().end)
        assertEquals(119_655L, longer.last().remaining)
        assertSame(longer, extend.applyTo(longer, 5, 1_700, true))
        assertSame(longer, second.command(TimerAction.PAUSE).applyTo(longer, 5, 1_700, true))
        val pause = longer.last().command(TimerAction.PAUSE)
        val paused = pause.applyTo(longer, 5, 2_100, true)
        assertSame(first, paused.first())
        assertEquals(0L, paused.last().end)
        assertEquals(118_900L, paused.last().remaining)
        assertSame(paused, pause.applyTo(paused, 5, 2_100, true))
        val extra = paused.last().command(TimerAction.ADD_MINUTE).applyTo(paused, 5, 2_900, true)
        assertEquals(0L, extra.last().end)
        assertEquals(178_900L, extra.last().remaining)
        val resume = extra.last().command(TimerAction.RESUME)
        val running = resume.applyTo(extra, 5, 5_000, true)
        assertEquals(183_900L, running.last().end)
        assertSame(running, resume.applyTo(running, 5, 5_001, true))
        assertSame(first, running.first())
    }

    @Test fun sameDeadlineAfterPauseResumeDoesNotReviveAnOldButton() {
        val timer = TimerItem.start("", 45, 1_000)
        val pause = timer.command(TimerAction.PAUSE)
        val stopped = pause.applyTo(listOf(timer), 5, 1_000, true)
        assertFalse(stopped.single().idle)
        val resumed = stopped.single().command(TimerAction.RESUME).applyTo(stopped, 5, 1_000, true)
        assertEquals(timer.end, resumed.single().end)
        assertSame(resumed, pause.applyTo(resumed, 5, 1_002, true))
        val reset = listOf(stopped.single().reset(1_010))
        assertTrue(reset.single().idle)
        for (action in TimerAction.entries) {
            assertSame(reset, reset.single().command(action).applyTo(reset, 5, 1_011, true))
        }
    }

    @Test fun invalidActionsAndSchedulingRestrictionsDoNotRestartOrOverflow() {
        val timer = TimerItem.start("", 359_999, 1)
        val running = listOf(timer)
        assertSame(running, timer.command(TimerAction.ADD_MINUTE).applyTo(running, 5, 2, true))
        assertSame(running, timer.command(TimerAction.RESUME).applyTo(running, 5, 2, true))
        val extend = timer.command(TimerAction.ADD_MINUTE)
        assertSame(running, extend.applyTo(running, 5, 70_000, false))
        val paused = timer.command(TimerAction.PAUSE).applyTo(running, 5, 70_000, false)
        assertEquals(0L, paused.single().end)
        val stopped = paused.single()
        assertSame(paused, stopped.command(TimerAction.RESUME).applyTo(paused, 5, 72_000, false))
        assertSame(paused, stopped.command(TimerAction.PAUSE).applyTo(paused, 5, 72_000, true))
        val deleted = emptyList<TimerItem>()
        assertSame(deleted, extend.applyTo(deleted, 5, 70_000, true))
    }

    @Test fun expirationWinsEvenBetweenActionAndCommitAndSpeakerAlarmStillComesFirst() {
        val timer = TimerItem.start("Tea", 1, 100)
        val others = TimerItem.start("Soup", 30, 100)
        val original = listOf(timer, others)
        val alarm = Alarm(minute = 420, days = ALL_DAYS)
        val wall = java.time.Instant.parse("2026-12-28T07:00:00Z").toEpochMilli()
        val plan = ClockData(book = Book(alarms = listOf(alarm)), timers = original)
            .plan(wall - 10, java.time.ZoneOffset.UTC)
        for (action in listOf(TimerAction.PAUSE, TimerAction.ADD_MINUTE)) {
            val control = timer.command(action)
            val justBefore = control.applyTo(original, 5, timer.end - 1, true)
            assertNotEquals(original, justBefore)
            assertSame(original, control.applyTo(original, 5, timer.end, true))
            val due = plan.collectDue(wall, timer.end, java.time.ZoneOffset.UTC)
            val result = due.copy(timers = mergeTimers(due.timers, original, justBefore))
            assertEquals(listOf(others), result.timers)
            assertEquals(others.end, result.nextTimer())
            assertEquals(listOf(false, true), result.queue.map { it.timer })
            assertEquals("Tea", result.queue.last().title)
            assertEquals(result, result.collectDue(wall, timer.end, java.time.ZoneOffset.UTC))
        }
    }

    @Test fun concurrentUiEditsDoNotUndoNotificationsOrResurrectDeletedTimers() {
        val a = TimerItem.start("A", 60, 100)
        val b = TimerItem.start("B", 30, 100)
        val c = TimerItem.start("C", 20, 100)
        val d = TimerItem.start("D", 10, 100)
        val snapshot = listOf(a, b, c)
        val paused = a.toggle(120)
        val current = listOf(d, paused, b)
        val edited = b.addMinute(150)
        assertEquals(listOf(d, paused, edited), mergeTimers(current, snapshot, listOf(a, edited, c)))
        assertEquals(listOf(d, paused), mergeTimers(current, snapshot, emptyList()))
        val incoming = TimerItem.start("E", 35, 1_000)
        assertEquals(listOf(incoming, d, paused, b), mergeTimers(current, snapshot, listOf(incoming) + snapshot))
        val full = List(MAX_TIMERS) { TimerItem.start("", 90, 0) }
        assertEquals(full, mergeTimers(full, emptyList(), listOf(incoming)))
    }

    @Test fun oldBootAndOldProcessButtonsCannotUndoStateRestoration() {
        val legacy = """{"id":"old","label":"計時器","duration":60000,"end":61000,"remaining":60000}"""
        val running = clockJson.decodeFromString<TimerItem>(legacy)
        assertFalse(running.idle)
        assertEquals(0L, running.revision)
        assertEquals("計時器", running.label)
        val paused = TimerItem.start("Paused", 20, 1_000).toggle(2_000)
        val saved = ClockData(timers = listOf(running, paused), boot = 5, savedWall = 10_000, savedElapsed = 2_000)
        val recovered = clockJson.decodeFromString<ClockData>(clockJson.encodeToString(saved))
            .rebase(6, wall = 20_000, elapsed = 500).timers
        assertEquals(49_500L, recovered.first().end)
        assertEquals(paused, recovered.last())
        assertSame(recovered, running.command(TimerAction.ADD_MINUTE).applyTo(recovered, 6, 501, true))
        assertSame(recovered, paused.command(TimerAction.RESUME).applyTo(recovered, 6, 501, true))
        val active = paused.command(TimerAction.RESUME, 6).applyTo(recovered, 6, 501, true)
        assertEquals(19_501L, active.last().end)
        assertEquals(19_501L, ClockData(timers = active).nextTimer())
    }
}
