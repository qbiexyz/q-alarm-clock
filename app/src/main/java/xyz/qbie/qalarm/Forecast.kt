package xyz.qbie.qalarm

import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import androidx.annotation.StringRes
import kotlin.math.round
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal data class WeatherPlace(
    val name: String, val latitude: Double, val longitude: Double,
    val englishName: String = name, val zone: String = "",
) {
    fun label(english: Boolean) = if (english) englishName else name
    private val timeZone get() = if (zone.isBlank()) "auto" else URLEncoder.encode(zone, "UTF-8")

    // Send only a coarse grid point. Do not include identifiers or the place name.
    val endpoint: String
        get() = "https://api.open-meteo.com/v1/forecast?latitude=${round(latitude * 20) / 20}" +
            "&longitude=${round(longitude * 20) / 20}&timezone=$timeZone&forecast_days=6&timeformat=unixtime" +
            "&current=temperature_2m,apparent_temperature,weather_code,is_day" +
            "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
            ",apparent_temperature,relative_humidity_2m,precipitation,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code,sunrise,sunset"
}

// Representative points for manual forecasts. Automatic forecasts use the device's
// approximate position, never a guess at an administrative district.
internal val weatherCities = listOf(
    WeatherPlace("台北市", 25.04, 121.56, "Taipei"),
    WeatherPlace("新北市", 25.01, 121.46, "New Taipei"),
    WeatherPlace("基隆市", 25.13, 121.74, "Keelung"),
    WeatherPlace("桃園市", 24.99, 121.30, "Taoyuan"),
    WeatherPlace("新竹市", 24.80, 120.97, "Hsinchu City"),
    WeatherPlace("新竹縣", 24.83, 121.01, "Hsinchu County"),
    WeatherPlace("苗栗縣", 24.56, 120.82, "Miaoli"),
    WeatherPlace("台中市", 24.15, 120.67, "Taichung"),
    WeatherPlace("彰化縣", 24.08, 120.54, "Changhua"),
    WeatherPlace("南投縣", 23.91, 120.68, "Nantou"),
    WeatherPlace("雲林縣", 23.71, 120.54, "Yunlin"),
    WeatherPlace("嘉義市", 23.48, 120.45, "Chiayi City"),
    WeatherPlace("嘉義縣", 23.46, 120.29, "Chiayi County"),
    WeatherPlace("台南市", 22.99, 120.19, "Tainan"),
    WeatherPlace("高雄市", 22.63, 120.30, "Kaohsiung"),
    WeatherPlace("屏東縣", 22.67, 120.49, "Pingtung"),
    WeatherPlace("宜蘭縣", 24.75, 121.75, "Yilan"),
    WeatherPlace("花蓮縣", 23.99, 121.61, "Hualien"),
    WeatherPlace("台東縣", 22.76, 121.15, "Taitung"),
    WeatherPlace("澎湖縣", 23.57, 119.57, "Penghu"),
    WeatherPlace("金門縣", 24.43, 118.32, "Kinmen"),
    WeatherPlace("連江縣", 26.16, 119.95, "Lienchiang"),
)

internal enum class Sky(@StringRes private val caption: Int) {
    SUN(R.string.weather14_sky_sun), MOON(R.string.weather14_sky_moon),
    PARTLY(R.string.weather14_sky_partly), CLOUD(R.string.weather14_sky_cloud),
    FOG(R.string.weather14_sky_fog), RAIN(R.string.weather14_sky_rain),
    SNOW(R.string.weather14_sky_snow), STORM(R.string.weather14_sky_storm),
    UNKNOWN(R.string.weather14_sky_unknown);

    val title get() = tr(caption)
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
internal data class Hour(
    val time: Long, val temp: Int, val code: Int?, val rain: Int?, val daylight: Boolean? = null,
    val tempF: Int? = null,
    val feelsLike: Int? = null, val feelsLikeF: Int? = null,
    val humidity: Int? = null, val precipitation: Double? = null, val windSpeed: Double? = null,
)

internal data class RainPeak(val chance: Int, val endsAt: Long?)

// Each probability covers the hour ending at its timestamp. Never substitute
// a later point for a missing hour or imply that a tied maximum is unique.
internal fun peakRain(hours: List<Hour>, now: Long): RainPeak? {
    val window = hours.filter { it.time > now && it.time <= now + 6 * 3600 }
    if (window.size != 6 || window.any { it.rain.chance() == null }) return null
    for (i in 1..window.lastIndex) if (window[i].time - window[i - 1].time != 3600L) return null
    val max = window.maxOf { requireNotNull(it.rain) }
    return RainPeak(max, window.singleOrNull { it.rain == max }?.time)
}

@Serializable
internal data class Day(
    val date: String, val high: Int, val low: Int, val code: Int?, val rain: Int?,
    val sunrise: Long? = null, val sunset: Long? = null,
    val highF: Int? = null, val lowF: Int? = null,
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
    val tempF: Int? = null, val feelsLikeF: Int? = null,
) {
    fun local(time: Long) = Instant.ofEpochSecond(time).atZone(ZoneId.of(zone))
    // Open-Meteo reports precipitation for the preceding hour. Distinguish
    // repeated local clock readings when the UTC offset changes.
    fun rainInterval(end: Long): String {
        val start = local(end - 3600)
        val finish = local(end)
        return if (start.offset == finish.offset) "${start.format(hm)}–${finish.format(hm)}"
        else "${start.format(hm)} (${start.offset}) – ${finish.format(hm)} (${finish.offset})"
    }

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
    val apparent_temperature: List<Double?>? = null,
    val relative_humidity_2m: List<Int?>? = null,
    val precipitation: List<Double?>? = null,
    val wind_speed_10m: List<Double?>? = null,
)

@Serializable
private data class Daily(
    val time: List<Long>, val temperature_2m_max: List<Double?>, val temperature_2m_min: List<Double?>,
    val weather_code: List<Int?>, val precipitation_probability_max: List<Int?>,
    val sunrise: List<Long?> = emptyList(), val sunset: List<Long?> = emptyList(),
)

@Serializable
private data class ForecastResponse(
    val timezone: String, val current: Conditions, val hourly: Hourly, val daily: Daily,
    val utc_offset_seconds: Int? = null,
)

private val weatherJson = Json { ignoreUnknownKeys = true }
private fun Int?.chance() = this?.takeIf { it in 0..100 }
private fun Double?.degrees() = this?.takeIf { it in -100.0..80.0 }

// Convert unrounded data first. Pre-1.4 offline caches only have rounded °C.
internal fun fahrenheitOf(celsius: Double): Int = (celsius * 1.8 + 32).roundToInt()
internal fun formatTemperature(celsius: Int, fahrenheit: Int?, useFahrenheit: Boolean): String =
    (if (useFahrenheit) fahrenheit ?: fahrenheitOf(celsius.toDouble()) else celsius).toString() + "°"

internal fun parseForecast(text: String, place: String, now: Long): Forecast {
    val (zone, current, hourly, daily, offset) = weatherJson.decodeFromString<ForecastResponse>(text)
    val localZone = ZoneId.of(zone)
    require(now - current.time in -900L..5400L)
    // The service applies the offset at request time to every midnight. Advance
    // the calendar date, not the number of elapsed hours, across DST changes.
    val dayZone = offset?.let(ZoneOffset::ofTotalSeconds) ?: localZone
    val start = Instant.ofEpochSecond(daily.time.first()).atZone(dayZone).toLocalDate()
    val days = daily.time.take(6).mapIndexedNotNull { i, _ ->
        val high = daily.temperature_2m_max.getOrNull(i).degrees() ?: return@mapIndexedNotNull null
        val low = daily.temperature_2m_min.getOrNull(i).degrees() ?: return@mapIndexedNotNull null
        val date = start.plusDays(i.toLong())
        fun event(values: List<Long?>) = values.getOrNull(i)?.takeIf {
            it > 0 && Instant.ofEpochSecond(it).atZone(localZone).toLocalDate() == date
        }
        Day(date.toString(), high.roundToInt(), low.roundToInt(), daily.weather_code.getOrNull(i),
            daily.precipitation_probability_max.getOrNull(i).chance(), event(daily.sunrise), event(daily.sunset),
            fahrenheitOf(high), fahrenheitOf(low))
    }
    // Keep enough points for a rolling window even at 23:59 on a 25-hour day.
    val hours = hourly.time.take(50).mapIndexedNotNull { i, time ->
        if (time <= now) return@mapIndexedNotNull null
        val temp = hourly.temperature_2m.getOrNull(i).degrees() ?: return@mapIndexedNotNull null
        val daylight = hourly.is_day.getOrNull(i)?.takeIf { it in 0..1 }?.let { it == 1 }
        val feels = hourly.apparent_temperature?.getOrNull(i).degrees()
        Hour(time, temp.roundToInt(), hourly.weather_code.getOrNull(i), hourly.precipitation_probability.getOrNull(i).chance(),
            daylight, fahrenheitOf(temp),
            feelsLike = feels?.roundToInt(), feelsLikeF = feels?.let(::fahrenheitOf),
            humidity = hourly.relative_humidity_2m?.getOrNull(i)?.takeIf { it in 0..100 },
            precipitation = hourly.precipitation?.getOrNull(i)?.takeIf { it in 0.0..1000.0 },
            windSpeed = hourly.wind_speed_10m?.getOrNull(i)?.takeIf { it in 0.0..500.0 })
    }
    val actual = requireNotNull(current.temperature_2m.degrees())
    val feels = current.apparent_temperature.degrees()
    return Forecast(place, zone, now, actual.roundToInt(), current.weather_code,
        current.is_day == 1, hours, days, feels?.roundToInt(), legacy = false,
        tempF = fahrenheitOf(actual), feelsLikeF = feels?.let(::fahrenheitOf))
        .also { require(it.today(now) != null) }
}
