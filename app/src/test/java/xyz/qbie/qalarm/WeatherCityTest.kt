package xyz.qbie.qalarm

import java.net.URI
import java.net.URLDecoder
import java.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class WeatherCityTest {
    private val springfield = """
        {"id":123,"name":"Springfield","admin2":"Sangamon County","admin1":"Illinois",
         "latitude":39.8017,"longitude":-89.6436,"timezone":"America/Chicago","country_code":"US"}
    """.trimIndent()

    @Test fun queryIsEncodedAndCannotChangeParameters() {
        val query = "San José, CR &count=1#測試"
        val url = URI(citySearchUrl("  $query  ", english = true))
        assertEquals("https", url.scheme)
        assertEquals("geocoding-api.open-meteo.com", url.host)
        assertNull(url.rawFragment)
        val parameters = url.rawQuery.split('&')
        assertEquals(4, parameters.size)
        assertEquals(query, URLDecoder.decode(parameters.first().substringAfter('='), "UTF-8"))
        assertTrue(parameters.contains("language=en"))
        assertTrue(citySearchUrl("東京", english = false).contains("language=zh"))
        for (value in listOf(" ", "X", "😀", "a".repeat(81), "bad\nname")) {
            assertThrows(IllegalArgumentException::class.java) { citySearchUrl(value, true) }
        }
    }

    @Test fun duplicatesByIdAreRemovedButSameNameCitiesRemainDistinct() {
        val second = springfield.replace("123", "234").replace("Illinois", "Missouri")
            .replace("Sangamon", "Greene").replace("39.8017", "37.209")
        val text = """{"generationtime_ms":1,"results":[$springfield, $second, $springfield]}"""
        val rows = parseCities(text)
        assertEquals(listOf("city/123", "city/234"), rows.map { it.key })
        assertNotEquals(rows[0].subtitle(true), rows[1].subtitle(true))
        assertTrue(rows[0].subtitle(true).contains("Illinois"))
        assertTrue(rows[1].subtitle(false).contains("Missouri"))
        assertEquals("United States", rows.first().country(true))
        assertFalse(rows.first().country(false).isBlank())
    }

    @Test fun requestedCityPersistsOnlyItsCoarseForecastPointAndStableSelection() {
        val city = parseCities("""{"results":[$springfield]}""").single()
        assertEquals(39.8, city.latitude, 0.0)
        assertEquals(-89.65, city.longitude, 0.0)
        val url = city.place.endpoint
        assertTrue(url.contains("timezone=America%2FChicago"))
        assertFalse(url.contains("Springfield"))
        assertFalse(url.contains("123"))
        val stored = Json.encodeToString(city)
        assertFalse(stored.contains("39.8017"))
        assertEquals(city, Json.decodeFromString<WeatherCity>(stored))
        assertEquals(city.key, validSelection(city.key, city))
        assertEquals("", validSelection("city/999", city))
        assertEquals("", validSelection(city.key, null))
        assertEquals("", validSelection("Unknown", null))
    }

    @Test fun malformedRowsAreRejectedIndividuallyAndEmptyResultsRemainDistinct() {
        assertTrue(parseCities("""{"generationtime_ms":0.04}""").isEmpty())
        assertTrue(parseCities("""{"results":[]}""").isEmpty())
        for (invalid in listOf("bad", """{"error":true}""", """{"results":123}""", """{"results":[null]}""")) {
            assertTrue(runCatching { parseCities(invalid) }.isFailure)
        }
        for (bad in listOf(
            springfield.replace("39.8017", "90.0001"),
            springfield.replace("-89.6436", "-181"),
            springfield.replace("Springfield", " "),
            springfield.replace("Springfield", "\u202eright"),
            springfield.replace("US", "A1"),
            springfield.replace("123", "-1"),
        )) {
            val cities = parseCities("""{"results":[$bad, $springfield]}""")
            assertEquals(1, cities.size)
            assertEquals("Springfield", cities.single().name)
        }
        val noZone = springfield.replace("America/Chicago", "invalid/zone")
        assertTrue(parseCities("""{"results":[$noZone]}""").single().place.endpoint.contains("timezone=auto"))
    }

    @Test fun taiwanChoicesRetainStableV13KeysInBothLanguages() {
        assertEquals("自動定位", validSelection("自動定位", null))
        assertEquals(22, weatherCities.map { it.label(true) }.distinct().size)
        for (place in weatherCities) {
            assertEquals(place.name, validSelection(place.name, null))
            assertEquals(place.name, place.label(false))
            assertNotEquals(place.name, place.label(true))
        }
    }

    @Test fun unitsUseRawForecastValuesBeforeRoundingAndFallbackForV13Caches() {
        assertEquals(-40, fahrenheitOf(-40.0))
        assertEquals(32, fahrenheitOf(0.0))
        assertEquals(212, fahrenheitOf(100.0))
        val legacy = Json.decodeFromString<Forecast>("""
            {"place":"台北市","zone":"Asia/Taipei","updated":1780660800,"temp":20,"code":1,
             "daylight":true,"hours":[],"days":[],"legacy":false}
        """.trimIndent())
        assertNull(legacy.tempF)
        assertEquals("68°", formatTemperature(legacy.temp, legacy.tempF, true))
        assertEquals("20°", formatTemperature(legacy.temp, legacy.tempF, false))
        assertEquals("69°", formatTemperature(20, fahrenheitOf(20.4), true))
        assertEquals("20°", formatTemperature(20, fahrenheitOf(20.4), false))
    }

    @Test fun dailyReferenceUsesServerOffsetButHourlyConversionFollowsCityDst() {
        // New York changes its offset at 07:00 UTC. A response after that
        // change uses -04:00 even to encode midnight at the start of the day.
        val first = Instant.parse("2026-03-08T04:00:00Z").epochSecond
        val reading = Instant.parse("2026-03-08T16:00:00Z").epochSecond
        val weather = parseForecast("""
            {"timezone":"America/New_York","utc_offset_seconds":-14400,
             "current":{"time":$reading,"temperature_2m":7.4,"weather_code":3,"is_day":1},
             "hourly":{"time":[],"temperature_2m":[],"weather_code":[],"precipitation_probability":[]},
             "daily":{"time":[$first],"temperature_2m_min":[4],"temperature_2m_max":[11],
             "weather_code":[3],"precipitation_probability_max":[50]}}
        """.trimIndent(), "New York", reading)
        assertEquals("2026-03-08", weather.today(reading)?.date)
        assertEquals(1, weather.local(first + 7200).hour)
        assertEquals(3, weather.local(first + 10800).hour)
    }
}
