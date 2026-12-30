package xyz.qbie.qalarm

import kotlinx.serialization.Serializable
import java.util.UUID

internal const val MAX_TIMERS = 24
internal const val MAX_PRESETS = 24
internal const val MAX_TIMER_NAME = 40
internal const val MAX_LAPS = 1_000
internal const val MAX_TIMER_MS = 359_999_000L // 99:59:59

// All timestamps in these tools share SystemClock.elapsedRealtime()'s time base.
@Serializable
internal data class Watch(
    val start: Long = 0,
    val elapsed: Long = 0,
    val laps: List<Long> = emptyList(),
) {
    fun elapsedAt(now: Long): Long =
        elapsed + if (start > 0) (now - start).coerceAtLeast(0) else 0

    fun toggle(now: Long): Watch =
        if (start > 0) copy(start = 0, elapsed = elapsedAt(now)) else copy(start = now)

    fun lap(now: Long): Watch {
        val stamp = elapsedAt(now)
        if (start == 0L || laps.size >= MAX_LAPS || stamp <= (laps.lastOrNull() ?: 0L)) return this
        return copy(laps = laps + stamp)
    }

    fun splits(): List<Long> = laps.mapIndexed { index, stamp ->
        stamp - if (index > 0) laps[index - 1] else 0L
    }
}

internal enum class LapRank { FASTEST, SLOWEST, NORMAL }

// Keep the ranking and the copied results on the same snapshot, even as the
// clock keeps running. The active, incomplete lap is not a result.
internal class LapResults(watch: Watch) {
    private val totals = watch.laps
    val splits = watch.splits()
    private val fastest = splits.minOrNull()
    private val slowest = splits.maxOrNull()

    fun rank(index: Int): LapRank = when {
        fastest == slowest -> LapRank.NORMAL
        splits[index] == fastest -> LapRank.FASTEST
        splits[index] == slowest -> LapRank.SLOWEST
        else -> LapRank.NORMAL
    }

    fun report(lap: String, time: String, total: String, rankLabel: (LapRank) -> String): String {
        if (totals.isEmpty()) return ""
        return buildString {
            append("$lap\t$time\t$total")
            splits.forEachIndexed { i, split ->
                append("\n${i + 1}\t${stopwatchDigits(split)}\t${stopwatchDigits(totals[i])}")
                val label = rankLabel(rank(i))
                if (label.isNotEmpty()) append("\t$label")
            }
        }
    }
}

@Serializable
internal data class TimerPreset(val seconds: Int, val label: String = "")

// Preserve the integer array of unnamed presets from earlier settings files.
// The same duration can be used for different tasks, including a blank name.
internal fun Book.timerPresets(): List<TimerPreset> =
    (presets.map { TimerPreset(it) } + namedPresets).sortedBy { it.seconds }

internal fun Book.withTimerPresets(items: List<TimerPreset>): Book {
    val (unnamed, named) = items.partition { it.label.isEmpty() }
    val durations = unnamed.map { it.seconds }
    require(validTimerPresets(durations, named))
    return copy(presets = durations, namedPresets = named)
}

internal fun validTimerPresets(unnamed: List<Int>, named: List<TimerPreset>): Boolean {
    fun validSeconds(seconds: Int) = seconds * 1_000L in 1..MAX_TIMER_MS
    return unnamed.size + named.size <= MAX_PRESETS &&
        unnamed.all(::validSeconds) && unnamed.distinct().size == unnamed.size &&
        named.distinct().size == named.size && named.all {
            validSeconds(it.seconds) && it.label.length in 1..MAX_TIMER_NAME &&
                it.label == it.label.trim() && it.label.none(Char::isISOControl)
        }
}

@Serializable
internal data class TimerItem(
    val id: String,
    val label: String,
    val duration: Long,
    val end: Long,
    val remaining: Long,
    // An action belongs to one rendered state. Two quick taps on the same
    // notification must not toggle back or extend twice.
    val revision: Long = 0,
    // A reset timer is idle. Already-saved 1.4 timers need no migration.
    val idle: Boolean = end == 0L && remaining == duration,
) {
    fun leftAt(now: Long): Long =
        (if (end > 0) end - now else remaining).coerceAtLeast(0)

    // Expiration belongs to the alarm service. A stale button tap must not restart it.
    fun toggle(now: Long): TimerItem {
        val left = leftAt(now)
        if (left == 0L) return this
        return copy(end = if (end > 0) 0L else now + left, remaining = left,
            revision = revision + 1, idle = false)
    }

    fun addMinute(now: Long): TimerItem {
        val left = leftAt(now)
        if (left !in 1L..(MAX_TIMER_MS - 60_000L)) return this
        return copy(end = if (end > 0) end + 60_000L else 0, remaining = left + 60_000L,
            revision = revision + 1)
    }

    fun reset(now: Long): TimerItem =
        if (leftAt(now) == 0L || (idle && remaining == duration)) this
        else copy(end = 0, remaining = duration, revision = revision + 1, idle = true)

    companion object {
        fun start(label: String, seconds: Int, now: Long): TimerItem {
            val duration = seconds * 1_000L
            require(duration in 1..MAX_TIMER_MS)
            return TimerItem(
                // Resolve unnamed timers when displayed so a language switch can
                // never overwrite a user-supplied label, including "Timer".
                UUID.randomUUID().toString(), label.trim(),
                duration, now + duration, duration,
            )
        }
    }
}

internal enum class TimerAction { PAUSE, RESUME, ADD_MINUTE }

// These commands never create a timer or mutate the alarm/ringing queue.
// The exact deadline is checked again in ClockStore just before committing.
internal data class TimerCommand(
    val id: String, val revision: Long, val boot: Int, val action: TimerAction,
) {
    fun applyTo(timers: List<TimerItem>, currentBoot: Int, now: Long, canSchedule: Boolean): List<TimerItem> {
        if (boot != currentBoot) return timers
        val target = timers.find { it.id == id } ?: return timers
        if (target.revision != revision || target.idle) return timers
        val running = target.end > 0
        val updated = when (action) {
            TimerAction.PAUSE -> if (running) target.toggle(now) else target
            TimerAction.RESUME -> if (!running && canSchedule) target.toggle(now) else target
            TimerAction.ADD_MINUTE -> if (!running || canSchedule) target.addMinute(now) else target
        }
        if (updated == target) return timers
        return timers.map { if (it.id == id) updated else it }
    }
}

// An older Compose callback may arrive after a notification action, or an
// expiration may win the race. Only change timers that still match that caller's
// snapshot, including for deletion. Newly started timers stay at the front.
internal fun mergeTimers(
    current: List<TimerItem>, original: List<TimerItem>, revised: List<TimerItem>,
): List<TimerItem> {
    if (current == original) return revised
    val before = original.associateBy { it.id }
    val after = revised.associateBy { it.id }
    val retained = current.mapNotNull { timer ->
        if (before[timer.id] == timer) after[timer.id] else timer
    }
    val added = revised.filter { item -> item.id !in before && current.none { it.id == item.id } }
    return added.take((MAX_TIMERS - retained.size).coerceAtLeast(0)) + retained
}

internal fun inputSeconds(hours: String, minutes: String, seconds: String): Int? {
    fun part(value: String, max: Int): Int? {
        if (value.isEmpty()) return 0
        if (value.length > 2 || value.any { !it.isDigit() }) return null
        return value.toIntOrNull()?.takeIf { it in 0..max }
    }
    val h = part(hours, 99) ?: return null
    val m = part(minutes, 59) ?: return null
    val s = part(seconds, 59) ?: return null
    return (h * 3600 + m * 60 + s).takeIf { it > 0 }
}

private fun Long.pair() = toString().padStart(2, '0')

private fun clockDigits(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val prefix = if (hours > 0) "${hours.pair()}:" else ""
    return "${prefix}${(totalSeconds / 60 % 60).pair()}:${(totalSeconds % 60).pair()}"
}

// Round down on the stopwatch and up on the countdown. Never show 00:00 early.
internal fun stopwatchDigits(ms: Long) = clockDigits(ms / 1000) + "." + (ms % 1000 / 10).pair()
internal fun countdownDigits(ms: Long) = clockDigits((ms.coerceAtLeast(0) + 999) / 1000)

internal fun durationText(seconds: Int, hour: String, minute: String, second: String): String = buildList {
    if (seconds >= 3600) add("${seconds / 3600} $hour")
    if (seconds / 60 % 60 != 0) add("${seconds / 60 % 60} $minute")
    if (seconds % 60 != 0) add("${seconds % 60} $second")
}.joinToString(" ")

internal fun presetText(seconds: Int, short: Boolean = false) = durationText(seconds,
    tr(R.string.tools14_hour_unit),
    tr(if (short) R.string.tools14_short_minute else R.string.tools14_minute_unit),
    tr(R.string.tools14_second_unit))
