package xyz.qbie.qalarm

import java.net.URI
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val clockJson = Json { encodeDefaults = true }
internal const val MAX_BACKUP = 2 * 1024 * 1024
internal const val GROUP_LIMIT = 64

@Serializable
private data class Backup(val version: Int, val settings: Book)

internal fun Book.exportSettings(): String = clockJson.encodeToString(Backup(2, this))

// A backup is a configuration snapshot. Never accept executable actions, routes,
// running timers, live notifications, an alarm queue or persisted URI grants.
internal fun importSettings(raw: String): Book {
    require(raw.length <= MAX_BACKUP)
    val backup = clockJson.decodeFromString<Backup>(raw)
    require(backup.version in 1..2)
    val data = backup.settings
    val id = Regex("[a-zA-Z0-9_-]{1,64}")
    fun tone(t: Tone?) {
        if (t == null) return
        require(t.name.length in 1..160 && t.uri.length <= 4096)
        if (t.uri.isNotEmpty()) {
            val uri = URI(t.uri)
            require(uri.scheme == "content" && !uri.authority.isNullOrBlank() && uri.userInfo == null)
        }
    }
    // The last date offered in the picker may have a batch tail after midnight.
    val last = LocalDate.of(2101, 1, 1).toEpochDay()
    fun rules(r: Rules) {
        require(r.pauseFrom in 0..r.pauseTo && r.pauseTo <= last)
        require((r.pauseFrom == 0L) == (r.pauseTo == 0L))
        require(r.moveDay in 0..last && r.minutes in -1439..1439)
        require(r.moves.size <= 128 && r.moves.all { (day, delta) -> day in 1..last && delta in -1439..1439 })
        require(r.skips.size <= 128 && r.forces.size <= 128)
        require(r.skips.all { it in 1..last } && r.forces.all { it in 1..last && it !in r.skips })
    }
    require(data.snooze in 1..60 && data.fade in listOf(0, 10, 30, 60))
    require(validTimerPresets(data.presets, data.namedPresets))
    require(data.cities.distinct() == data.cities)
    val zones = ZoneId.getAvailableZoneIds()
    require(data.cities.size <= zones.size && data.cities.all { it in zones })
    require(data.groups.size <= GROUP_LIMIT && data.alarms.size <= ALARM_LIMIT)
    require(data.groups.map { it.id }.distinct().size == data.groups.size)
    require(data.alarms.map { it.id }.distinct().size == data.alarms.size)
    tone(data.tone)
    for (g in data.groups) {
        require(g.name.isNotBlank() && g.name.length <= 40 && id.matches(g.id))
        require(g.mutedDay in 0..last)
        rules(g.rules)
        tone(g.tone)
    }
    for (a in data.alarms) {
        require(id.matches(a.id) && a.name.length <= 64 && a.note.length <= 200)
        require(!a.skipIfStopped || a.group.isNotBlank())
        require(a.carry in 0..1)
        require(a.group.isEmpty() || data.group(a.group) != null)
        require(a.minute in 0..1439 && a.days in 0..ALL_DAYS && a.lastDay in 0..last)
        require(a.date in 0..last && (a.days != 0 || a.date != 0L))
        rules(a.rules)
        tone(a.tone)
    }
    return data
}

// elapsedRealtime survives deep sleep, but restarts on boot. Only reconstruct
// from the wall clock across a reboot, never for a user clock or zone change.
internal fun ClockData.rebase(bootNow: Int, wall: Long, elapsed: Long): ClockData {
    if (boot == -1 || (boot == bootNow && savedElapsed <= elapsed)) return this
    val delta = (wall - savedWall).coerceAtLeast(0)
    val revised = timers.map { timer ->
        if (timer.end == 0L) timer else {
            val left = timer.end - savedElapsed - delta
            timer.copy(end = (elapsed + left).coerceAtLeast(1))
        }
    }
    val running = if (watch.start == 0L) watch
        else watch.copy(start = elapsed.coerceAtLeast(1), elapsed = watch.elapsedAt(savedElapsed) + delta)
    return copy(timers = revised.filterIndexed { i, t ->
        t.end == 0L || timers[i].end - savedElapsed - delta > -10 * MINUTE
    }, watch = running)
}
