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

    @Test fun currentConditionsRemainSeparateFromFutureHoursAndMissingTemperatures() {
        assertEquals(23, data.temp)
        assertEquals(73, data.tempF)
        assertEquals(76, data.remaining(now).last().tempF)
        assertEquals(Day("2026-12-28", 25, 19, 1, 30, highF = 78, lowF = 66), data.today(now))
        assertEquals(100, data.days.last().rain)
        assertEquals(data.days.drop(1), data.upcoming(now))
        assertEquals(2, data.remaining(now).size)
        assertEquals(1, data.remaining(now + 50).size)
        assertEquals(midnight + 86400, data.remaining(now + 50).single().time)
        assertNull(data.remaining(now + 50).single().rain)
        assertTrue(data.remaining(midnight + 86400).isEmpty())
    }

    private fun fullForecast(reading: Long): Forecast {
        fun days(offset: Int) = List(6) { midnight + it * 86_400 + offset }
        val text = """
            {"timezone":"Asia/Taipei","current":{"time":$reading,"temperature_2m":18.1,
             "apparent_temperature":15.8,"weather_code":0,"is_day":0},
             "daily":{"time":${days(0)},"temperature_2m_max":[24,22,24,23,22,23],
             "temperature_2m_min":[13,14,13,15,16,15],"weather_code":[0,1,2,3,45,81],
             "sunrise":${days(6 * 3600)},"sunset":${days(18 * 3600)},
             "precipitation_probability_max":[0,2,16,21,40,100]},
             "hourly":{"time":${List(144) { midnight + it * 3600 }},"temperature_2m":${List(144) { 19 }},
             "is_day":${List(144) { if (it % 24 in 6..17) 1 else 0 }},
             "weather_code":${List(144) { 0 }},"precipitation_probability":${List(144) { 5 }}}}
        """.trimIndent()
        return parseForecast(text, "測試", reading)
    }

    @Test fun lateNightIncludesAllOfTomorrowAndFiveSubsequentDatesEvenWhenCached() {
        val forecast = fullForecast(midnight + 7200)
        assertEquals(16, forecast.feelsLike)
        assertEquals(60, forecast.feelsLikeF)
        val late = midnight + 86399
        val tomorrow = midnight + 86400
        val hours = forecast.remaining(late)
        assertEquals(List(24) { tomorrow + it * 3600 }, hours.map { it.time })
        assertEquals(false, hours.first().daylight)
        assertEquals(true, hours[6].daylight)
        assertEquals(listOf(SolarEvent(tomorrow + 21600, true), SolarEvent(tomorrow + 64800, false)),
            forecast.solarEvents(late))
        assertEquals(listOf("2026-12-29", "2026-12-30", "2026-12-31", "2027-01-01", "2027-01-02"),
            forecast.upcoming(late).map { it.date })
        assertTrue(forecast.solarEvents(tomorrow).isEmpty())
        assertTrue(forecast.upcoming(tomorrow).isEmpty())
    }

    @Test fun forecastWindowRollsForwardAtExactHourAndSkipsPastSunrise() {
        val time = midnight + 21600
        val forecast = fullForecast(time)
        assertEquals(List(24) { time + (it + 1) * 3600 }, forecast.remaining(time).map { it.time })
        assertEquals(listOf(SolarEvent(midnight + 64800, false), SolarEvent(time + 86400, true)),
            forecast.solarEvents(time))
        assertEquals(time + 7200, forecast.remaining(time + 3600).first().time)
        assertEquals(24, forecast.remaining(time + 3600).size)
        assertTrue(data.solarEvents(now).isEmpty())
    }

    @Test fun backgroundChecksUseForecastZoneAndKeepPreviousCacheUntilReplaced() {
        val day = midnight + 12 * 3600
        val afternoon = fullForecast(day)
        assertFalse(afternoon.refreshDue(day + 30 * 60))
        assertTrue(afternoon.refreshDue(day + 60 * 60))
        assertFalse(data.refreshDue(now + 60 * 60))
        assertTrue(data.refreshDue(now + 120 * 60))
        assertTrue(afternoon.refreshDue(day - 1))
        assertTrue(fullForecast(midnight + 86_399).refreshDue(midnight + 86_400))
        val old = Json.decodeFromString<Forecast>(Json.encodeToString(data).replace(",\"legacy\":false", ""))
        assertNotNull(old.today(now))
        assertTrue(old.refreshDue(now))
    }

    @Test fun districtNamesAvoidNeighborhoodDetailsAndMovementRequiresEvidence() {
        assertEquals("板橋區", districtName("新民里", "板橋區", "新北市", "臺灣"))
        assertEquals("新北市", districtName("新民里", null, "新北市", "臺灣"))
        assertNull(districtName("新民里", null, null, null))
        assertFalse(moved(4_999f, "甲區", "乙區"))
        assertTrue(moved(5_000f, "甲區", "甲區"))
        assertFalse(moved(null, null, "甲區"))
        assertFalse(moved(null, "甲區", "甲區"))
        assertTrue(moved(null, "甲區", "乙區"))
    }

    @Test fun cacheCannotCrossMidnightOrClockRollback() {
        assertNotNull(data.today(midnight + 86399))
        assertNull(data.today(midnight + 86400))
        assertNull(data.today(now - 1))
        assertFalse(data.stale(now + 7199))
        assertTrue(data.stale(now + 7200))
    }

    @Test fun widgetShowsMeasurementsOnlyForCurrentData() {
        val reading = data
        assertEquals(WidgetForecast.CURRENT, widgetForecast(reading, now, loading = false, failed = false))
        assertEquals(WidgetForecast.CURRENT, widgetForecast(reading, now + 7199, loading = true, failed = false))
        assertEquals(WidgetForecast.STALE, widgetForecast(reading, now + 7200, loading = false, failed = false))
        assertEquals(WidgetForecast.UPDATING, widgetForecast(reading, now + 7200, loading = true, failed = false))
        assertEquals(WidgetForecast.FAILED, widgetForecast(reading, now + 20, loading = false, failed = true))
        assertEquals(WidgetForecast.UPDATING, widgetForecast(reading, now + 21, loading = true, failed = true))
        assertEquals(WidgetForecast.EMPTY, widgetForecast(null, now, loading = false, failed = false))
        assertEquals(WidgetForecast.FAILED, widgetForecast(null, now, loading = false, failed = true))
    }

    @Test fun midnightAtForecastLocationExpiresEvenAOneSecondOldReading() {
        val tomorrow = midnight + 86400
        val reading = fullForecast(tomorrow - 1)
        assertEquals(WidgetForecast.CURRENT, widgetForecast(reading, tomorrow - 1, false, false))
        assertEquals(WidgetForecast.NO_TODAY, widgetForecast(reading, tomorrow, false, false))
        assertEquals(WidgetForecast.NO_TODAY, widgetForecast(reading, tomorrow - 2, false, false))
        assertEquals(WidgetForecast.UPDATING, widgetForecast(reading, tomorrow, true, false))
        assertEquals(WidgetForecast.FAILED, widgetForecast(reading, tomorrow, false, true))
    }

    @Test fun rainSummaryUsesTheDailyMaximumAndNeverInventsAValueForUnknownRain() {
        assertEquals(30, data.today(now)?.rain)
        assertEquals(100, data.upcoming(now).first().rain)
        val dry = parseForecast(raw.replace("[30,100]", "[0,100]"), "台北市", now)
        val missing = parseForecast(raw.replace("[30,100]", "[null,100]"), "台北市", now)
        assertEquals(0, dry.today(now)?.rain)
        assertNull(missing.today(now)?.rain)
    }

    @Test fun hourlyDetailsKeepTheSourceIndexAndCorrectFahrenheitWhenAnHourIsMissing() {
        val text = raw.replace("\"hourly\":{", """
            "hourly":{"apparent_temperature":[10,22.7,30,200],
            "relative_humidity_2m":[0,99,82,101],"precipitation":[1.2,0.0,null,-1.0],
            "wind_speed_10m":[0,13.5],
        """.trimIndent())
        val forecast = parseForecast(text, "test", now)
        val first = forecast.hours.first()
        assertEquals(23, first.feelsLike)
        assertEquals(73, first.feelsLikeF)
        assertEquals(99, first.humidity)
        assertEquals(0.0, requireNotNull(first.precipitation), 0.0)
        assertEquals(13.5, requireNotNull(first.windSpeed), 0.0)
        val last = forecast.hours.last()
        assertNull(last.feelsLike)
        assertNull(last.feelsLikeF)
        assertNull(last.humidity)
        assertNull(last.precipitation)
        assertNull(last.windSpeed)
        assertEquals(forecast, Json.decodeFromString<Forecast>(Json.encodeToString(forecast)))
    }

    @Test fun earlierOfflineCacheDoesNotInventNewHourlyFields() {
        val hour = Json.decodeFromString<Hour>("""{"time":3600,"temp":17,"code":0,"rain":0,"tempF":63}""")
        assertEquals(Hour(3600, 17, 0, 0, tempF = 63), hour)
        assertNull(data.remaining(now).first().humidity)
        val missing = raw.replace("\"hourly\":{", """ "hourly":{"relative_humidity_2m":null,"precipitation":null,""")
        assertEquals(data, parseForecast(missing, "台北市", now))
    }

    @Test fun nextSixHourPeakUsesLocalIntervalsAcrossMidnightAndIgnoresLaterRain() {
        val late = midnight + 21 * 3600 + 30 * 60
        val forecast = fullForecast(late)
        val chances = listOf(0, 15, 20, 80, 30, 5, 100)
        val hours = forecast.remaining(late).take(7).mapIndexed { i, hour -> hour.copy(rain = chances[i]) }
        val oneAm = midnight + 25 * 3600
        assertEquals(RainPeak(80, oneAm), peakRain(hours, late))
        assertEquals("00:00–01:00", forecast.rainInterval(oneAm))
        assertEquals(RainPeak(100, hours.last().time), peakRain(hours, hours.first().time))
        assertEquals(RainPeak(0, null), peakRain(hours.map { it.copy(rain = 0) }, late))
        assertEquals(RainPeak(80, null), peakRain(hours.map { it.copy(rain = 80) }, late))
        assertEquals(0, forecast.today(late)?.rain)
    }

    @Test fun partialUnknownOrDuplicateHoursCannotProduceAPeak() {
        val hours = fullForecast(now).remaining(now)
        assertNull(peakRain(hours.take(5), now))
        assertNull(peakRain(hours.drop(1), now))
        for (rain in listOf(null, -1, 101)) {
            assertNull(peakRain(listOf(hours.first().copy(rain = rain)) + hours.drop(1), now))
        }
        assertNull(peakRain(listOf(hours[1]) + hours.drop(1), now))
    }

    @Test fun rainIntervalMarksTheRepeatedAutumnHour() {
        val end = Instant.parse("2026-11-01T06:00:00Z").epochSecond
        assertEquals("01:00 (-04:00) – 01:00 (-05:00)", data.copy(zone = "America/New_York").rainInterval(end))
    }

    @Test fun alarmAdjustmentIsCompactAndOnlyAppearsOnWidgetsWithAnAlarmRow() {
        val alarm = WidgetAlarm("明天 07:30", "出門", "已調整")
        assertNull(alarm.line(WidgetSize(300, 120), "鬧鐘"))
        assertEquals("明天 07:30 · 已調整", alarm.line(WidgetSize(160, 150), "鬧鐘"))
        assertEquals("明天 07:30 · 已調整 · 出門", alarm.line(WidgetSize(320, 150), "鬧鐘"))
        val normal = alarm.copy(adjustment = null)
        assertEquals("明天 07:30 · 鬧鐘", normal.line(WidgetSize(160, 150), "鬧鐘"))
        assertEquals("明天 07:30 · 出門", normal.line(WidgetSize(320, 150), "鬧鐘"))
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
        assertTrue(url.contains("forecast_days=6"))
        val hourly = url.substringAfter("&hourly=").substringBefore('&').split(',')
        assertTrue(hourly.containsAll(listOf("apparent_temperature", "relative_humidity_2m",
            "precipitation", "wind_speed_10m", "precipitation_probability")))
        assertTrue(url.contains("sunrise,sunset"))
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

    @Test fun transparentWidgetStartsAtFourByTwoAndResizesOnBothAxes() {
        val info = File("src/main/res/xml/morning_widget.xml").readText()
        assertTrue(info.contains("targetCellWidth=\"4\"") && info.contains("targetCellHeight=\"2\""))
        assertTrue(info.contains("resizeMode=\"horizontal|vertical\""))
        assertTrue(info.contains("minWidth=\"300dp\"") && info.contains("minResizeWidth=\"105dp\""))
        assertTrue(info.contains("minResizeHeight=\"48dp\""))
        val layout = File("src/main/res/layout/morning_widget.xml").readText()
        assertTrue(layout.contains("<TextClock") && layout.contains("weather_area"))
        assertFalse(layout.contains("android:background") || layout.contains("widget_credit"))
    }

    @Test fun weatherIsTheFifthTabAndExistingNotificationTargetsAreStable() {
        assertEquals(listOf(R.string.alarm_tab, R.string.watch_tab, R.string.timer_tab,
            R.string.world_tab, R.string.weather_tab), clockTabs)
        assertEquals(4, WEATHER_PAGE)
        for (index in clockTabs.indices) assertEquals(index, pageIndex(index))
        assertEquals(0, pageIndex(-1))
        assertEquals(0, pageIndex(5))
    }

    @Test fun shortAndNarrowWidgetsPrioritizeTheClock() {
        val tiny = WidgetSize(105, 48)
        assertFalse(tiny.weather || tiny.date || tiny.alarm)
        val short = WidgetSize(130, 79)
        assertTrue(short.weather)
        assertFalse(short.date || short.place || short.rain || short.alarm)
        val narrow = WidgetSize(140, 165)
        assertTrue(narrow.weather && narrow.date)
        assertFalse(narrow.fullDate || narrow.rain || narrow.alarm)
        val middle = WidgetSize(220, 160)
        assertTrue(middle.fullDate && middle.place && middle.alarm)
        assertFalse(middle.rain)
    }

    @Test fun fullWidgetHasAllFieldsAndTallLayoutsStayTogether() {
        val typical = WidgetSize(320, 160)
        assertTrue(typical.fullDate && typical.place && typical.rain && typical.alarm)
        assertEquals(160, typical.bodyHeight)
        for (width in 90..500 step 5) for (height in 38..600 step 5) {
            val spec = WidgetSize(width, height)
            assertTrue(spec.bodyHeight in 1..minOf(height, 240))
            if (spec.alarm) assertTrue(spec.date && spec.weather)
            if (spec.rain) assertTrue(spec.place)
        }
    }
}
