package xyz.qbie.qalarm

import java.io.File
import java.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ForecastTest {
    private val midnight = Instant.parse("2026-12-27T16:00:00Z").epochSecond
    private val now = midnight + 3550
    private val raw = """
        {"timezone":"Asia/Taipei","latitude":25.04,"longitude":121.56,"utc_offset_seconds":28800,
         "current":{"time":${midnight + 2700},"temperature_2m":22.7,"weather_code":2,"is_day":0},
         "daily":{"time":[$midnight,${midnight + 86400}],"temperature_2m_max":[25.4,23.8],
         "temperature_2m_min":[19.1,18.1],"weather_code":[1,61],"precipitation_probability_max":[30,100]},
         "hourly":{"time":[$midnight,${midnight + 3600},${midnight + 7200},${midnight + 86400}],
         "temperature_2m":[22.5,23.0,null,24.2],"weather_code":[2,0,0,3],"precipitation_probability":[10,null]}}
    """.trimIndent()
    private val data get() = parseForecast(raw, "台北市", now)

    @Test fun localDateAndRainAreForTodayOnly() {
        assertEquals(23, data.temp)
        assertEquals(Day("2026-12-28", 25, 19, 1, 30), data.today(now))
        assertEquals(100, data.days.last().rain)
        assertEquals(2, data.remaining(now).size)
        assertEquals(1, data.remaining(now + 50).size)
        assertNull(data.remaining(now + 50).single().rain)
        assertTrue(data.remaining(midnight + 86400).isEmpty())
    }

    @Test fun cacheCannotCrossMidnightOrClockRollback() {
        assertNotNull(data.today(midnight + 86399))
        assertNull(data.today(midnight + 86400))
        assertNull(data.today(now - 1))
        assertFalse(data.stale(now + 7199))
        assertTrue(data.stale(now + 7200))
    }

    @Test fun cacheHasNoServerCoordinates() {
        val encoded = Json.encodeToString(data)
        assertFalse(encoded.contains("latitude") || encoded.contains("longitude"))
        assertEquals(data, Json.decodeFromString<Forecast>(encoded))
    }

    @Test fun malformedOrStaleResponsesAreNotPublished() {
        for (text in listOf("{}", raw.replace("Asia/Taipei", "Invalid/Zone"),
            raw.replace("22.7", "200"), raw.replace("25.4", "null"))) {
            assertTrue(runCatching { parseForecast(text, "test", now) }.isFailure)
        }
        assertTrue(runCatching { parseForecast(raw, "test", now + 7200) }.isFailure)
        assertNull(parseForecast(raw.replace("[30,100]", "[130,100]"), "test", now).today(now)?.rain)
    }

    @Test fun locationRequestsUseOnlyRoundedGridAndHTTPS() {
        assertEquals(22, weatherCities.map { it.name }.distinct().size)
        val url = WeatherPlace("secret", 25.034567, 121.562234).endpoint
        assertTrue(url.startsWith("https://api.open-meteo.com/v1/forecast?latitude=25.05&longitude=121.55&"))
        assertFalse(url.contains("secret"))
        assertTrue(url.contains("timeformat=unixtime"))
    }

    @Test fun dayAndNightIconsAndSevereConditions() {
        assertEquals(Sky.MOON, sky(0, false))
        assertEquals(Sky.SUN, sky(0))
        assertEquals(Sky.PARTLY, sky(2))
        assertEquals(Sky.RAIN, sky(61))
        assertEquals(Sky.SNOW, sky(86))
        assertEquals(Sky.STORM, sky(99))
        assertEquals(Sky.FOG, sky(48))
        assertEquals(Sky.UNKNOWN, sky(null))
    }

    @Test fun widgetOnlyOffersOneTransparentFourByTwoLayout() {
        val info = File("src/main/res/xml/morning_widget.xml").readText()
        assertTrue(info.contains("targetCellWidth=\"4\"") && info.contains("targetCellHeight=\"2\""))
        assertTrue(info.contains("resizeMode=\"none\""))
        val layout = File("src/main/res/layout/morning_widget.xml").readText()
        assertTrue(layout.contains("<TextClock") && layout.contains("weather_area"))
        assertFalse(layout.contains("android:background") || layout.contains("widget_credit"))
    }
}
