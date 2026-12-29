package xyz.qbie.qalarm

import java.time.Instant
import java.time.ZoneId
import kotlin.math.round
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal data class WeatherPlace(val name: String, val latitude: Double, val longitude: Double) {
    // Send only a coarse grid point. Do not include identifiers or the place name.
    val endpoint: String
        get() = "https://api.open-meteo.com/v1/forecast?latitude=${round(latitude * 20) / 20}" +
            "&longitude=${round(longitude * 20) / 20}&timezone=auto&forecast_days=6&timeformat=unixtime" +
            "&current=temperature_2m,apparent_temperature,weather_code,is_day" +
            "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code,sunrise,sunset"
}

// Representative points for manual forecasts. Automatic forecasts use the device's
// approximate position, never a guess at an administrative district.
internal val weatherCities = listOf(
    WeatherPlace("台北市", 25.04, 121.56), WeatherPlace("新北市", 25.01, 121.46),
    WeatherPlace("基隆市", 25.13, 121.74), WeatherPlace("桃園市", 24.99, 121.30),
    WeatherPlace("新竹市", 24.80, 120.97), WeatherPlace("新竹縣", 24.83, 121.01),
    WeatherPlace("苗栗縣", 24.56, 120.82), WeatherPlace("台中市", 24.15, 120.67),
    WeatherPlace("彰化縣", 24.08, 120.54), WeatherPlace("南投縣", 23.91, 120.68),
    WeatherPlace("雲林縣", 23.71, 120.54), WeatherPlace("嘉義市", 23.48, 120.45),
    WeatherPlace("嘉義縣", 23.46, 120.29), WeatherPlace("台南市", 22.99, 120.19),
    WeatherPlace("高雄市", 22.63, 120.30), WeatherPlace("屏東縣", 22.67, 120.49),
    WeatherPlace("宜蘭縣", 24.75, 121.75), WeatherPlace("花蓮縣", 23.99, 121.61),
    WeatherPlace("台東縣", 22.76, 121.15), WeatherPlace("澎湖縣", 23.57, 119.57),
    WeatherPlace("金門縣", 24.43, 118.32), WeatherPlace("連江縣", 26.16, 119.95),
)

internal enum class Sky(val title: String) {
    SUN("晴朗"), MOON("晴夜"), PARTLY("晴時多雲"), CLOUD("多雲"), FOG("有霧"),
    RAIN("有雨"), SNOW("降雪"), STORM("雷雨"), UNKNOWN("天氣不詳"),
}

internal fun sky(code: Int?, day: Boolean = true) = when (code) {
    0 -> if (day) Sky.SUN else Sky.MOON
    1, 2 -> if (day) Sky.PARTLY else Sky.CLOUD
    3 -> Sky.CLOUD
    45, 48 -> Sky.FOG
    in 51..67, in 80..82 -> Sky.RAIN
    in 71..77, 85, 86 -> Sky.SNOW
    95, 96, 99 -> Sky.STORM
    else -> Sky.UNKNOWN
}

@Serializable
internal data class Hour(val time: Long, val temp: Int, val code: Int?, val rain: Int?, val daylight: Boolean? = null)

@Serializable
internal data class Day(
    val date: String, val high: Int, val low: Int, val code: Int?, val rain: Int?,
    val sunrise: Long? = null, val sunset: Long? = null,
)

internal data class SolarEvent(val time: Long, val sunrise: Boolean)

@Serializable
internal data class Forecast(
    val place: String,
    val zone: String,
    val updated: Long,
    val temp: Int,
    val code: Int?,
    val daylight: Boolean,
    val hours: List<Hour>,
    val days: List<Day>,
    val feelsLike: Int? = null,
    // Pre-1.3 caches can still render offline while a full forecast is fetched.
    val legacy: Boolean = true,
) {
    fun local(time: Long) = Instant.ofEpochSecond(time).atZone(ZoneId.of(zone))
    fun updatedAt() = Instant.ofEpochSecond(updated).atZone(ZoneId.systemDefault()).format(hm)
    fun today(now: Long): Day? {
        if (now - updated !in 0L until 86400L) return null
        return days.firstOrNull()?.takeIf { it.date == local(now).toLocalDate().toString() }
    }

    fun remaining(now: Long): List<Hour> {
        if (today(now) == null) return emptyList()
        // The current reading already has its own panel. Do not fill missing hours
        // with forecast points from outside the 24-hour window.
        return hours.filter { it.time > now && it.time <= now + 86_400 }.take(24)
    }

    fun upcoming(now: Long): List<Day> = if (today(now) == null) emptyList() else days.drop(1).take(5)

    fun solarEvents(now: Long): List<SolarEvent> {
        if (today(now) == null) return emptyList()
        return buildList {
            for (day in days) {
                day.sunrise?.let { if (it > now && it <= now + 86_400) add(SolarEvent(it, true)) }
                day.sunset?.let { if (it > now && it <= now + 86_400) add(SolarEvent(it, false)) }
            }
        }.sortedBy { it.time }
    }

    fun stale(now: Long) = now - updated >= 7200L

    fun refreshDue(now: Long): Boolean {
        if (legacy || today(now) == null) return true
        val interval = if (local(now).hour < 6) 7200L else 3600L
        // Do not defer for another half-hour because a prior download took a
        // few seconds or the system slightly coalesced adjacent runs.
        return now - updated >= interval - 60
    }
}

@Serializable
private data class Conditions(
    val time: Long, val temperature_2m: Double, val weather_code: Int?, val is_day: Int,
    val apparent_temperature: Double? = null,
)

@Serializable
private data class Hourly(
    val time: List<Long>, val temperature_2m: List<Double?>,
    val weather_code: List<Int?>, val precipitation_probability: List<Int?>,
    val is_day: List<Int?> = emptyList(),
)

@Serializable
private data class Daily(
    val time: List<Long>, val temperature_2m_max: List<Double?>, val temperature_2m_min: List<Double?>,
    val weather_code: List<Int?>, val precipitation_probability_max: List<Int?>,
    val sunrise: List<Long?> = emptyList(), val sunset: List<Long?> = emptyList(),
)

@Serializable
private data class ForecastResponse(val timezone: String, val current: Conditions, val hourly: Hourly, val daily: Daily)

private val weatherJson = Json { ignoreUnknownKeys = true }
private fun Int?.chance() = this?.takeIf { it in 0..100 }
private fun Double?.degrees() = this?.takeIf { it in -100.0..80.0 }?.roundToInt()

internal fun parseForecast(text: String, place: String, now: Long): Forecast {
    val (zone, current, hourly, daily) = weatherJson.decodeFromString<ForecastResponse>(text)
    val localZone = ZoneId.of(zone)
    require(now - current.time in -900L..5400L)
    // The service applies the offset at request time to every midnight. Advance
    // the calendar date, not the number of elapsed hours, across DST changes.
    val start = Instant.ofEpochSecond(daily.time.first()).atZone(localZone).toLocalDate()
    val days = daily.time.take(6).mapIndexedNotNull { i, _ ->
        val high = daily.temperature_2m_max.getOrNull(i).degrees() ?: return@mapIndexedNotNull null
        val low = daily.temperature_2m_min.getOrNull(i).degrees() ?: return@mapIndexedNotNull null
        val date = start.plusDays(i.toLong())
        fun event(values: List<Long?>) = values.getOrNull(i)?.takeIf {
            it > 0 && Instant.ofEpochSecond(it).atZone(localZone).toLocalDate() == date
        }
        Day(date.toString(), high, low, daily.weather_code.getOrNull(i),
            daily.precipitation_probability_max.getOrNull(i).chance(), event(daily.sunrise), event(daily.sunset))
    }
    // Keep enough points for a rolling window even at 23:59 on a 25-hour day.
    val hours = hourly.time.take(50).mapIndexedNotNull { i, time ->
        if (time <= now) return@mapIndexedNotNull null
        val temp = hourly.temperature_2m.getOrNull(i).degrees() ?: return@mapIndexedNotNull null
        val daylight = hourly.is_day.getOrNull(i)?.takeIf { it in 0..1 }?.let { it == 1 }
        Hour(time, temp, hourly.weather_code.getOrNull(i), hourly.precipitation_probability.getOrNull(i).chance(),
            daylight)
    }
    return Forecast(place, zone, now, requireNotNull(current.temperature_2m.degrees()), current.weather_code,
        current.is_day == 1, hours, days, current.apparent_temperature.degrees(), legacy = false)
        .also { require(it.today(now) != null) }
}
