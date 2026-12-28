package xyz.qbie.qalarm

import java.security.MessageDigest
import java.time.LocalDate
import java.time.Year
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaiwanCalendarTest {
    @Test fun distinguishesWeekendsMakeupWorkAndObservedHolidays() {
        val cases = mapOf(
            "2025-02-08" to true,  // Saturday makeup workday
            "2025-02-09" to false,
            "2025-09-29" to false, // Revised 2025 calendar
            "2026-02-20" to false,
            "2026-02-23" to true,
            "2026-05-01" to false,
            "2026-12-31" to true,
            "2027-01-01" to false,
            "2027-02-10" to false,
            "2027-02-11" to true,
            "2027-12-31" to false, // Observed holiday crosses a year boundary
        )
        cases.forEach { (day, expected) ->
            assertEquals(day, expected, TaiwanCalendar.workingDay(LocalDate.parse(day)))
        }
    }

    @Test fun unknownYearsReturnNullEvenForWeekends() {
        val years = TaiwanCalendar.years
        assertNull(TaiwanCalendar.workingDay(LocalDate.of(years.first - 1, 12, 31)))
        assertNull(TaiwanCalendar.workingDay(LocalDate.of(years.last + 1, 1, 1)))
        assertNull(TaiwanCalendar.workingDay(LocalDate.MIN))
        assertNull(TaiwanCalendar.workingDay(LocalDate.MAX))
    }

    @Test fun everyDateMatchesTheOfficialCsv() {
        // SHA-256 of the CSV's 是否放假 column in date order, with no separators.
        val expected = mapOf(
            2025 to "cd7a5d74645ce567001d67a7e37aacece8f2560440b2061525d4c6198cfeb091",
            2026 to "340d91244aa0b46e801bebae5b40a375885bef3f5e2204e5833282703d887f55",
            2027 to "94f4ac8f422387f8bda09ca57117c6d976fb928e4bc94a7595dc37854729fe15",
        )
        assertEquals(expected.keys, TaiwanCalendar.years.toSet())
        for ((year, fingerprint) in expected) {
            val flags = buildString {
                for (day in 1..Year.of(year).length()) {
                    val date = LocalDate.ofYearDay(year, day)
                    append(if (checkNotNull(TaiwanCalendar.workingDay(date)) { date }) '0' else '2')
                }
            }
            val digest = MessageDigest.getInstance("SHA-256").digest(flags.toByteArray())
            assertEquals(year.toString(), fingerprint, digest.joinToString("") { "%02x".format(it) })
        }
    }
}
