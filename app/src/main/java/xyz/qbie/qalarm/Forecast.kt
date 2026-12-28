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
            "&longitude=${round(longitude * 20) / 20}&timezone=auto&forecast_days=4&timeformat=unixtime" +
            "&current=temperature_2m,weather_code,is_day&hourly=temperature_2m,weather_code,precipitation_probability" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code"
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
internal data class Hour(val time: Long, val temp: Int, val code: Int?, val rain: Int?)

@Serializable
internal data class Day(val date: String, val high: Int, val low: Int, val code: Int?, val rain: Int?)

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
) {
    fun local(time: Long) = Instant.ofEpochSecond(time).atZone(ZoneId.of(zone))
    fun today(now: Long): Day? {
        if (now - updated !in 0L until 86400L) return null
        return days.firstOrNull()?.takeIf { it.date == local(now).toLocalDate().toString() }
    }

    fun remaining(now: Long): List<Hour> {
        val date = today(now)?.date ?: return emptyList()
        return hours.filter { it.time + 3600 > now && local(it.time).toLocalDate().toString() == date }
    }

    fun stale(now: Long) = now - updated >= 7200L
}

@Serializable
private data class Conditions(val time: Long, val temperature_2m: Double, val weather_code: Int?, val is_day: Int)

@Serializable
private data class Hourly(
    val time: List<Long>, val temperature_2m: List<Double?>,
    val weather_code: List<Int?>, val precipitation_probability: List<Int?>,
)

@Serializable
private data class Daily(
    val time: List<Long>, val temperature_2m_max: List<Double?>, val temperature_2m_min: List<Double?>,
    val weather_code: List<Int?>, val precipitation_probability_max: List<Int?>,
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
    val days = daily.time.take(4).mapIndexedNotNull { i, time ->
        val high = daily.temperature_2m_max.getOrNull(i).degrees() ?: return@mapIndexedNotNull null
        val low = daily.temperature_2m_min.getOrNull(i).degrees() ?: return@mapIndexedNotNull null
        val date = Instant.ofEpochSecond(time).atZone(localZone).toLocalDate()
        Day(date.toString(), high, low, daily.weather_code.getOrNull(i),
            daily.precipitation_probability_max.getOrNull(i).chance())
    }
    val hours = hourly.time.take(26).mapIndexedNotNull { i, time ->
        val temp = hourly.temperature_2m.getOrNull(i).degrees() ?: return@mapIndexedNotNull null
        Hour(time, temp, hourly.weather_code.getOrNull(i), hourly.precipitation_probability.getOrNull(i).chance())
    }
    return Forecast(place, zone, now, requireNotNull(current.temperature_2m.degrees()), current.weather_code,
        current.is_day == 1, hours, days).also { require(it.today(now) != null) }
}
