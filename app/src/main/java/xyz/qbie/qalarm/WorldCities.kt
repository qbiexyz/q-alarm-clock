package xyz.qbie.qalarm

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// Search aliases supplement the device's localized exemplar city names. Keep distinct
// locations even if they have the same offset or share today's daylight rules.
private val familiar = mapOf(
    "Asia/Taipei" to "台北 臺北 Taiwan 台灣",
    "Asia/Tokyo" to "東京 日本 Japan",
    "Asia/Seoul" to "首爾 韓國 Korea Seoul 漢城",
    "Asia/Hong_Kong" to "香港 Hong Kong",
    "Asia/Shanghai" to "上海 中國 China 北京 Beijing",
    "Asia/Singapore" to "新加坡",
    "Asia/Bangkok" to "曼谷 泰國 Thailand",
    "Asia/Kuala_Lumpur" to "吉隆坡 馬來西亞 Malaysia",
    "Asia/Manila" to "馬尼拉 菲律賓 Philippines",
    "Asia/Ho_Chi_Minh" to "胡志明市 越南 Vietnam Saigon 河內 Hanoi",
    "Asia/Jakarta" to "雅加達 印尼 Indonesia",
    "Asia/Kolkata" to "加爾各答 印度 India Mumbai 孟買 新德里 New Delhi",
    "Asia/Kathmandu" to "加德滿都 尼泊爾 Nepal",
    "Asia/Dubai" to "杜拜 迪拜",
    "Australia/Sydney" to "雪梨 悉尼 澳洲 Australia",
    "Australia/Melbourne" to "墨爾本",
    "Pacific/Auckland" to "奧克蘭 紐西蘭 New Zealand",
    "Europe/London" to "倫敦 英國 Britain UK",
    "Europe/Paris" to "巴黎 法國 France",
    "Europe/Berlin" to "柏林 德國 Germany",
    "Europe/Rome" to "羅馬 義大利 Italy",
    "Europe/Amsterdam" to "阿姆斯特丹 荷蘭 Netherlands",
    "America/New_York" to "紐約 美國 US USA Boston 波士頓 華盛頓 Washington",
    "America/Chicago" to "芝加哥 美國 US USA",
    "America/Denver" to "丹佛 美國 US USA",
    "America/Los_Angeles" to "洛杉磯 美國 US USA LA 舊金山 San Francisco 西雅圖 Seattle",
    "Pacific/Honolulu" to "檀香山 夏威夷 Hawaii",
    "America/Toronto" to "多倫多 加拿大 Canada",
    "America/Vancouver" to "溫哥華 加拿大 Canada",
    "UTC" to "UTC 世界協調時間 GMT",
)
private val continents = setOf(
    "Africa", "America", "Antarctica", "Arctic", "Asia", "Atlantic",
    "Australia", "Europe", "Indian", "Pacific",
)

private fun searchKey(s: String) = s.lowercase(Locale.ROOT).replace('臺', '台').filter { it.isLetterOrDigit() }

internal data class WorldCity(val id: String, val chinese: String, val english: String) {
    private val keys = listOf(chinese, english, id, familiar[id].orEmpty()).map(::searchKey)

    val name: String get() = if (englishUi) english else chinese
    fun matches(query: String) = searchKey(query).let { key -> keys.any { key in it } }
}

internal fun worldCity(id: String, localizedName: String?, englishName: String? = null): WorldCity {
    val english = englishName?.takeIf { it.isNotBlank() }
        ?: id.substringAfterLast('/').replace('_', ' ')
    val chinese = familiar[id]?.substringBefore(' ')
        ?: localizedName?.takeIf { it.isNotBlank() }
        ?: english
    return WorldCity(id, chinese, english)
}

internal fun worldCatalog(ids: Set<String>, englishName: (String) -> String? = { null },
    localize: (String) -> String?): List<WorldCity> {
    val available = ids.filter { it.substringBefore('/') in continents }
    return (familiar.keys.filter { it in ids || it == "UTC" } + available.sortedBy { it.substringAfterLast('/') })
        .distinct().map { worldCity(it, localize(it), englishName(it)) }
}

internal fun addWorldCity(ids: List<String>, newId: String, canonical: (String) -> String): List<String> {
    val key = canonical(newId)
    return if (ids.any { canonical(it) == key }) ids else ids + newId
}

internal fun moveWorldCity(ids: List<String>, index: Int, step: Int): List<String> {
    val target = index + step
    if (step == 0 || index !in ids.indices || target !in ids.indices) return ids
    return ids.toMutableList().apply { add(target, removeAt(index)) }
}

internal fun worldTime(time: ZonedDateTime, format: DateTimeFormatter = hm): String = time.format(format)

private val shortEnglishDate = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)
private val fullEnglishDate = DateTimeFormatter.ofPattern("EEE, MMM d, uuuu", Locale.ENGLISH)
private val shortTaiwanDate = DateTimeFormatter.ofPattern("M/d EEE", Locale.TAIWAN)
private val fullTaiwanDate = DateTimeFormatter.ofPattern("uuuu/M/d EEE", Locale.TAIWAN)

internal fun worldDate(time: ZonedDateTime, english: Boolean = englishUi, includeYear: Boolean = false): String {
    val format = when {
        english -> if (includeYear) fullEnglishDate else shortEnglishDate
        else -> if (includeYear) fullTaiwanDate else shortTaiwanDate
    }
    return time.format(format)
}

internal fun worldDay(time: ZonedDateTime, local: ZonedDateTime): Long =
    time.toLocalDate().toEpochDay() - local.toLocalDate().toEpochDay()

internal fun worldDifference(time: ZonedDateTime, local: ZonedDateTime): Int =
    time.offset.totalSeconds - local.offset.totalSeconds

internal fun worldOffset(offset: ZoneOffset): String =
    if (offset == ZoneOffset.UTC) "UTC" else "UTC${offset.id}"

// Start with the chosen reference, then local time and the saved order.
// Keep the offset to distinguish two occurrences of a repeated wall time.
internal fun worldReport(
    instant: Instant, source: String, localId: String, cities: List<String>,
    canonical: (String) -> String, name: (String) -> String,
    english: Boolean = englishUi, format: DateTimeFormatter = hm,
): String = (listOf(source, localId) + cities).distinctBy(canonical).joinToString("\n") { id ->
    val time = instant.atZone(ZoneId.of(id))
    "${name(id)} · ${worldDate(time, english, includeYear = true)}  ${worldTime(time, format)} (${worldOffset(time.offset)})"
}

internal fun isSummerTime(time: ZonedDateTime) = time.zone.rules.isDaylightSavings(time.toInstant())

// An empty result is a skipped wall time. Two results are the two occurrences
// of a repeated wall time, in chronological order. Never shift a gap silently.
internal fun worldInstants(wall: LocalDateTime, zone: ZoneId): List<Instant> =
    zone.rules.getValidOffsets(wall).map { wall.toInstant(it) }
