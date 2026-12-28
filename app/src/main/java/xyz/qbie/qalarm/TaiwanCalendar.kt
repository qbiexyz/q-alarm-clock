package xyz.qbie.qalarm

import java.time.DayOfWeek
import java.time.LocalDate

/** 行政院人事行政總處辦公日曆。資料來源與更新方法見 docs/taiwan-calendar.md。 */
internal object TaiwanCalendar {
    val years: IntRange = 2025..2027
    const val attribution =
        "行政院人事行政總處《中華民國政府行政機關辦公日曆表》2025（10 月 20 日更新）、2026、2027 年版。\n" +
        "本資料依政府資料開放授權條款第 1 版（Open Government Data License）公開，遵守條款即可利用。\n" +
        "https://data.gov.tw/dataset/14718\nhttps://data.gov.tw/license"

    // YYYY_MM_DD. Store only exceptions to the Monday–Friday schedule.
    private val weekdayHolidays = setOf(
        2025_01_01, 2025_01_27, 2025_01_28, 2025_01_29, 2025_01_30, 2025_01_31,
        2025_02_28, 2025_04_03, 2025_04_04, 2025_05_30, 2025_09_29,
        2025_10_06, 2025_10_10, 2025_10_24, 2025_12_25,

        2026_01_01, 2026_02_16, 2026_02_17, 2026_02_18, 2026_02_19, 2026_02_20,
        2026_02_27, 2026_04_03, 2026_04_06, 2026_05_01, 2026_06_19,
        2026_09_25, 2026_09_28, 2026_10_09, 2026_10_26, 2026_12_25,

        2027_01_01, 2027_02_04, 2027_02_05, 2027_02_08, 2027_02_09, 2027_02_10,
        2027_03_01, 2027_04_05, 2027_04_06, 2027_04_30, 2027_06_09,
        2027_09_15, 2027_09_28, 2027_10_11, 2027_10_25, 2027_12_24, 2027_12_31,
    )
    private val weekendWorkdays = setOf(2025_02_08)

    /** Returns null for every date outside the published years bundled with this app. */
    fun workingDay(date: LocalDate): Boolean? {
        if (date.year !in years) return null
        val key = date.year * 10_000 + date.monthValue * 100 + date.dayOfMonth
        return if (date.dayOfWeek <= DayOfWeek.FRIDAY) key !in weekdayHolidays
        else key in weekendWorkdays
    }
}
