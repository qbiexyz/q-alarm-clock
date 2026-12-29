package xyz.qbie.qalarm

import java.net.URLEncoder
import java.time.ZoneId
import java.util.Locale
import kotlin.math.round
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

internal const val CITY_CREDITS = "https://open-meteo.com/en/docs/geocoding-api"
internal const val GEONAMES_SITE = "https://www.geonames.org/"

internal fun citySearchUrl(query: String, english: Boolean): String {
    val name = query.trim()
    require(name.codePointCount(0, name.length) >= 2 && name.length <= 80 && name.none(Char::isISOControl))
    val language = if (english) "en" else "zh"
    return "https://geocoding-api.open-meteo.com/v1/search?name=" + URLEncoder.encode(name, "UTF-8") +
        "&count=15&language=$language&format=json"
}

// Only the selected public city is retained. Device fixes and search terms
// never enter this object. The stable GeoNames ID distinguishes homonyms.
@Serializable
internal data class WeatherCity(
    val id: Long,
    val name: String,
    val region: String,
    val countryCode: String,
    val zone: String,
    val latitude: Double,
    val longitude: Double,
) {
    init {
        require(id > 0 && name.isNotBlank() && name.length <= 100 && region.length <= 180)
        require(countryCode.length == 2 && countryCode.all { it in 'A'..'Z' })
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
        require(zone.isBlank() || runCatching { ZoneId.of(zone) }.isSuccess)
    }

    val key get() = "city/$id"
    val place get() = WeatherPlace(name, latitude, longitude, zone = zone)
    fun country(english: Boolean): String {
        val locale = if (english) Locale.ENGLISH else Locale.TAIWAN
        return Locale.Builder().setRegion(countryCode).build().getDisplayCountry(locale).ifBlank { countryCode }
    }
    fun subtitle(english: Boolean): String =
        listOf(region, country(english)).filter(String::isNotBlank).distinct().joinToString(" · ")
}

private fun JsonObject.label(key: String): String? {
    val field = this[key] as? JsonPrimitive ?: return null
    return field.content.trim().takeIf {
        field.isString && it.isNotEmpty() && it.length <= 100 &&
            it.none { char -> char.isISOControl() || char in '\u202a'..'\u202e' || char in '\u2066'..'\u2069' }
    }
}

private fun JsonObject.asCity(): WeatherCity? {
    val id = get("id")?.jsonPrimitive?.longOrNull ?: return null
    val name = label("name") ?: return null
    val lat = get("latitude")?.jsonPrimitive?.doubleOrNull ?: return null
    val lon = get("longitude")?.jsonPrimitive?.doubleOrNull ?: return null
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    val country = label("country_code")?.uppercase(Locale.ROOT) ?: return null
    val region = listOfNotNull(label("admin2"), label("admin1"))
        .filterNot { it.equals(name, ignoreCase = true) }.distinct().joinToString(", ").take(180)
    val zone = label("timezone")?.takeIf { runCatching { ZoneId.of(it) }.isSuccess }.orEmpty()
    return WeatherCity(id, name, region, country, zone, round(lat * 20) / 20, round(lon * 20) / 20)
}

internal fun parseCities(body: String): List<WeatherCity> {
    val response = Json.parseToJsonElement(body).jsonObject
    require(response["error"]?.jsonPrimitive?.booleanOrNull != true)
    // Open-Meteo omits the results key for an empty search.
    val rows = response["results"]?.jsonArray ?: return emptyList()
    val cities = rows.take(15).mapNotNull { runCatching { it.jsonObject.asCity() }.getOrNull() }
        .distinctBy { it.id }
        .distinctBy { Triple(it.place, it.region, it.countryCode) }
    require(rows.isEmpty() || cities.isNotEmpty())
    return cities
}

internal fun searchWeatherCities(query: String, english: Boolean): List<WeatherCity> {
    val cities = parseCities(requestWeather(citySearchUrl(query, english)))
    if (english || cities.isEmpty()) return cities
    // The API's zh translation can be Simplified Chinese. Use the system's
    // local ICU data and retain the original spelling if unavailable.
    val converter = runCatching {
        android.icu.text.Transliterator.getInstance("Simplified-Traditional")
    }.getOrNull() ?: return cities
    return cities.map { it.copy(name = converter.transliterate(it.name), region = converter.transliterate(it.region)) }
}
