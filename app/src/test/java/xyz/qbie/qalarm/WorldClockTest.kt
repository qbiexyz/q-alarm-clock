package xyz.qbie.qalarm

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class WorldClockTest {
    @Test fun searchSupportsChineseEnglishIanaAndDeviceProvidedNames() {
        val ids = setOf("Asia/Taipei", "America/New_York", "Pacific/Apia", "Etc/GMT+1", "Australia/Lord_Howe")
        val choices = worldCatalog(ids) { if (it == "Pacific/Apia") "阿皮亞" else null }
        fun find(text: String) = choices.single { it.matches(text) }.id
        assertEquals("Asia/Taipei", find("臺北"))
        assertEquals("Asia/Taipei", find("台北"))
        assertEquals("Asia/Taipei", find("taiPEI"))
        assertEquals("America/New_York", find("New York"))
        assertEquals("America/New_York", find("America/New_York"))
        assertEquals("America/New_York", find("紐約"))
        assertEquals("Pacific/Apia", find("阿皮亞"))
        assertEquals("Australia/Lord_Howe", find("Lord Howe"))
        assertFalse(choices.any { it.id == "Etc/GMT+1" })
        assertEquals(choices.size, choices.distinctBy { it.id }.size)
    }

    @Test fun duplicateAliasesAreBlockedButDifferentCitiesSharingOffsetsAreAllowed() {
        fun key(id: String) = if (id == "Asia/Katmandu") "Asia/Kathmandu" else id
        val ids = listOf("Asia/Kathmandu", "Asia/Taipei")
        assertEquals(ids, addWorldCity(ids, "Asia/Taipei", ::key))
        assertEquals(ids, addWorldCity(ids, "Asia/Katmandu", ::key))
        assertEquals(ids + "Asia/Shanghai", addWorldCity(ids, "Asia/Shanghai", ::key))
    }

    @Test fun bothNamesStaySearchableIndependentlyOfTheDisplayLanguage() {
        val catalog = worldCatalog(setOf("Asia/Taipei", "America/St_Johns", "Asia/Tokyo"),
            englishName = { if (it == "America/St_Johns") "St. John’s" else null },
            localize = { if (it == "America/St_Johns") "聖約翰斯" else null })
        val city = catalog.single { it.matches("聖約翰斯") }
        assertTrue(city.matches("St Johns"))
        assertEquals("St. John’s", city.english)
        assertEquals("聖約翰斯", city.chinese)
        assertEquals("Tokyo", catalog.single { it.matches("東京") }.english)
        assertEquals("台北", catalog.single { it.matches("TAIPEI") }.chinese)
    }

    @Test fun hourCycleAndLocalizedDateDoNotAffectConversion() {
        val time = Instant.parse("2026-01-01T00:00:00Z").atZone(ZoneOffset.UTC)
        val twelve = timeFormat(full = false, english = true)
        val twentyFour = timeFormat(full = true, english = true)
        assertEquals("12:00 AM", worldTime(time, twelve))
        assertEquals("12:00 PM", worldTime(time.plusHours(12), twelve))
        assertEquals("00:00", worldTime(time, twentyFour))
        assertEquals("下午 1:00", worldTime(time.plusHours(13), timeFormat(full = false, english = false)))
        assertEquals("Thu, Jan 1", worldDate(time, english = true))
        assertEquals("Thu, Jan 1, 2026", worldDate(time, english = true, includeYear = true))
        assertEquals("2026/1/1 週四", worldDate(time, english = false, includeYear = true))
    }

    @Test fun reorderHonorsBoundariesAndOriginalList() {
        val cities = listOf("Europe/London", "Asia/Taipei", "Asia/Tokyo")
        val moved = moveWorldCity(cities, 0, 1)
        assertEquals(listOf("Asia/Taipei", "Europe/London", "Asia/Tokyo"), moved)
        assertEquals(cities, moveWorldCity(moved, 1, -1))
        assertEquals(cities, moveWorldCity(cities, 0, -1))
        assertEquals(cities, moveWorldCity(cities, 2, 1))
        val dragged = moveWorldCity(cities, 0, 2)
        assertEquals(listOf("Asia/Taipei", "Asia/Tokyo", "Europe/London"), dragged)
        assertEquals(cities, moveWorldCity(dragged, 2, -2))
        assertSame(cities, moveWorldCity(cities, 1, 0))
        assertSame(cities, moveWorldCity(cities, -1, 2))
        assertEquals(dragged, importSettings(Book(cities = dragged).exportSettings()).cities)
    }

    @Test fun copyConversionUsesSourceThenLocalThenSavedOrderWithNoDuplicateAliases() {
        val instant = Instant.parse("2026-01-01T00:00:00Z")
        val rows = worldReport(instant, "America/St_Johns", "Asia/Taipei",
            listOf("Asia/Kathmandu", "Asia/Taipei", "Asia/Katmandu", "America/St_Johns", "Asia/Shanghai"),
            canonical = { if (it == "Asia/Katmandu") "Asia/Kathmandu" else it },
            name = { it.substringAfter('/') }, english = true, format = timeFormat(full = false, english = true))
        assertEquals(listOf(
            "St_Johns · Wed, Dec 31, 2025  8:30 PM (UTC-03:30)",
            "Taipei · Thu, Jan 1, 2026  8:00 AM (UTC+08:00)",
            "Kathmandu · Thu, Jan 1, 2026  5:45 AM (UTC+05:45)",
            "Shanghai · Thu, Jan 1, 2026  8:00 AM (UTC+08:00)",
        ), rows.lines())
        assertEquals("台北 · 2026/1/1 週四  08:00 (UTC+08:00)",
            worldReport(instant, "Asia/Taipei", "Asia/Taipei", emptyList(), { it }, { "台北" }))
    }

    @Test fun arbitraryDateKeepsYearBoundaryAndDisplaysFractionalOffsets() {
        val taipei = ZoneId.of("Asia/Taipei")
        val instant = worldInstants(LocalDateTime.of(2026, 1, 1, 8, 0), taipei).single()
        assertEquals(Instant.parse("2026-01-01T00:00:00Z"), instant)
        val local = instant.atZone(taipei)
        val nepal = instant.atZone(ZoneId.of("Asia/Kathmandu"))
        val newfoundland = instant.atZone(ZoneId.of("America/St_Johns"))
        assertEquals("05:45", worldTime(nepal))
        assertEquals("UTC+05:45", worldOffset(nepal.offset))
        assertEquals(-(2 * 3600 + 15 * 60), worldDifference(nepal, local))
        assertEquals(0L, worldDay(nepal, local))
        assertEquals("20:30", worldTime(newfoundland))
        assertEquals("UTC-03:30", worldOffset(newfoundland.offset))
        assertEquals(-(11 * 3600 + 30 * 60), worldDifference(newfoundland, local))
        assertEquals("12/31 週三", worldDate(newfoundland))
        assertEquals(-1L, worldDay(newfoundland, local))
        assertEquals(1L, worldDay(local, newfoundland))
        assertEquals("UTC", worldOffset(ZoneOffset.UTC))
    }

    @Test fun extremeZonesCanDifferByTwoCalendarDays() {
        val instant = Instant.parse("2026-12-31T10:30:00Z")
        val west = instant.atZone(ZoneId.of("Pacific/Pago_Pago"))
        val east = instant.atZone(ZoneId.of("Pacific/Kiritimati"))
        assertEquals(25 * 3600, worldDifference(east, west))
        assertEquals(2L, worldDay(east, west))
        assertEquals(-2L, worldDay(west, east))
    }

    @Test fun dstGapIsRejectedAndBothOverlapChoicesArePreserved() {
        val ny = ZoneId.of("America/New_York")
        val gap = LocalDateTime.of(2026, 3, 8, 2, 30)
        assertTrue(worldInstants(gap, ny).isEmpty())
        val repeated = LocalDateTime.of(2026, 11, 1, 1, 30)
        val choices = worldInstants(repeated, ny)
        assertEquals(
            listOf(Instant.parse("2026-11-01T05:30:00Z"), Instant.parse("2026-11-01T06:30:00Z")),
            choices,
        )
        assertTrue(isSummerTime(choices.first().atZone(ny)))
        assertFalse(isSummerTime(choices.last().atZone(ny)))
        assertEquals("01:30", worldTime(choices.first().atZone(ny)))
        assertEquals("01:30", worldTime(choices.last().atZone(ny)))
        val copies = choices.map { worldReport(it, ny.id, ny.id, emptyList(), { key -> key }, { "紐約" }) }
        assertTrue(copies.first().endsWith("01:30 (UTC-04:00)"))
        assertTrue(copies.last().endsWith("01:30 (UTC-05:00)"))
    }
}
