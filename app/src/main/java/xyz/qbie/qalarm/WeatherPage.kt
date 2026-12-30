package xyz.qbie.qalarm

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun MainActivity.WeatherRefresh() {
    if (weather.loading) CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), strokeWidth = 2.dp)
    else if (weather.selected.isNotBlank()) {
        IconButton({ lifecycleScope.launch { weather.refresh() } }) {
            Icon(Icons.Rounded.Refresh, tr(R.string.weather14_refresh), tint = dawn.onSurfaceVariant)
        }
    }
}

@Composable
internal fun MainActivity.WeatherPage(preferences: Boolean, settings: () -> Unit) {
    val state = weather
    var cities by rememberSaveable { mutableStateOf(false) }
    var units by rememberSaveable { mutableStateOf(false) }
    var sunrise by rememberSaveable { mutableStateOf(false) }
    val shades = listOf(tr(R.string.q15_light), tr(R.string.q15_normal), tr(R.string.q15_bold))
    var denied by rememberSaveable { mutableStateOf(false) }
    var foreground by remember { mutableStateOf(locationGranted()) }
    var background by remember { mutableStateOf(backgroundGranted()) }
    var now by remember { mutableLongStateOf(Instant.now().epochSecond) }
    val selected = state.selected.isNotEmpty()
    val auto = state.selected == AUTO_PLACE
    val forecast = state.forecast?.takeIf { it.today(now) != null }

    fun choose(name: String, manual: WeatherCity? = null) {
        denied = false
        state.select(name, manual)
        lifecycleScope.launch { state.refresh() }
    }

    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) choose(AUTO_PLACE)
    }
    fun open(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure { message(tr(R.string.weather14_open_failed)) }
    }
    fun permissions() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))

    // Only check for a refresh while the weather tab is visible. A permission
    // change in system settings is reflected when the user returns.
    LaunchedEffect(state.selected, preferences, state.forecast) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            foreground = locationGranted()
            background = backgroundGranted()
            state.schedule()
            if (foreground) denied = false
            var retryAfter = 0L
            while (true) {
                now = Instant.now().epochSecond
                val fresh = !state.failed &&
                    state.forecast?.let { !it.legacy && it.today(now) != null && now - it.updated < 1800 } == true
                if (!preferences && selected && (!auto || foreground) && !fresh && now >= retryAfter) {
                    retryAfter = now + 900
                    lifecycleScope.launch { state.refresh() }
                }
                delay(30000)
            }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        key(preferences, selected) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp).padding(bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (!preferences && selected) 10.dp else 14.dp)) {
                if (!preferences && selected) {
                    if (forecast != null) ForecastView(forecast, now, state) {
                        open(Intent(Intent.ACTION_VIEW, it.toUri()))
                    }
                    else {
                        Icon(if (state.loading) Icons.Rounded.Refresh else Icons.Rounded.CloudOff, null,
                            Modifier.padding(top = 48.dp).size(64.dp),
                            tint = dawn.onSurfaceVariant)
                        Text(if (state.loading) tr(R.string.weather14_refreshing) else state.displayPlace, fontSize = 20.sp,
                            textAlign = TextAlign.Center)
                        if (!state.loading) {
                            Text(tr(R.string.weather15_no_today), color = dawn.onSurfaceVariant)
                            if (state.failed) Text(state.error, color = dawn.error, textAlign = TextAlign.Center)
                        }
                    }
                    if (auto && !foreground) TextButton({ settings() }) { Text(tr(R.string.weather14_location_missing)) }
                    else if (forecast == null && !state.loading) TextButton({ settings() }) { Text(tr(R.string.weather14_change)) }
                } else {
                    if (!preferences) {
                        Image(painterResource(R.drawable.w_partly), null, Modifier.padding(top = 32.dp).size(76.dp))
                        Text(tr(R.string.weather14_choose_title), fontWeight = FontWeight.Medium, fontSize = 20.sp)
                    }
                    Panel {
                        OptionRow(tr(R.string.weather14_auto), if (auto) tr(R.string.weather14_selected) else "", Icons.Rounded.MyLocation) {
                            if (locationGranted()) choose(AUTO_PLACE)
                            else askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                        OptionRow(tr(R.string.weather14_choose), if (auto) "" else state.displayPlace,
                            Icons.Rounded.Place) { cities = true }
                        if (denied || (auto && !foreground)) OptionRow(tr(R.string.weather14_allow), tr(R.string.weather14_settings)) { permissions() }
                        else if (auto) OptionRow(tr(R.string.weather14_background), if (background) tr(R.string.weather14_granted) else tr(R.string.weather14_settings)) { permissions() }
                        if (selected) OptionRow(tr(R.string.weather14_off), icon = Icons.Rounded.CloudOff) { choose("") }
                    }
                    if (!selected || auto || denied) Text(when {
                        denied -> tr(R.string.weather14_location_denied)
                        auto && foreground && !background -> tr(R.string.weather14_location_bg)
                        else -> tr(R.string.weather14_location_help)
                    }, Modifier.padding(horizontal = 6.dp), fontSize = 13.sp, color = dawn.onSurfaceVariant)
                    if (preferences) Panel {
                        OptionRow(tr(R.string.weather14_unit), state.unit, Icons.Rounded.Thermostat) { units = true }
                        OptionRow(tr(R.string.weather14_widget_color), if (state.dark) tr(R.string.weather14_dark) else tr(R.string.weather14_white), Icons.Rounded.Contrast) {
                            state.appearance(!state.dark, state.showAlarm)
                        }
                        OptionRow(tr(R.string.q15_sun), shades[state.sunriseLevel], Icons.Rounded.WbSunny) { sunrise = true }
                        ToggleRow(tr(R.string.weather14_show_alarm), state.showAlarm) { state.appearance(state.dark, it) }
                    }
                    if (preferences && selected) WeatherStatus(state, now, auto, background) {
                        lifecycleScope.launch { state.refresh() }
                    }
                }
            }
        }
    }
    if (cities) WeatherCityPicker(state.selected, state.city, { cities = false },
        { open(Intent(Intent.ACTION_VIEW, it.toUri())) }) { key, city ->
        cities = false
        choose(key, city)
    }
    if (sunrise) PickOne(tr(R.string.q15_sun), shades, state.sunriseLevel, { sunrise = false }) {
        state.appearance(state.dark, state.showAlarm, it)
    }
    if (units) PickOne(tr(R.string.weather14_unit),
        listOf(tr(R.string.weather14_celsius), tr(R.string.weather14_fahrenheit)),
        if (state.fahrenheit) 1 else 0, { units = false }) { state.changeUnit(it == 1) }
}

@Composable
private fun ForecastView(data: Forecast, now: Long, state: Weather, open: (String) -> Unit) {
    val cached = state.failed || data.stale(now)
    val today = data.today(now) ?: return
    val condition = sky(data.code, data.daylight)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (state.city != null) state.displayPlace else state.widgetPlace(data),
            fontSize = 18.sp, fontWeight = FontWeight.Medium, color = dawn.primary,
            maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
        if (cached) Text(tr(R.string.weather15_cached, data.updatedAt()), fontSize = 14.sp, color = dawn.secondary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painterResource(condition.icon), null, Modifier.size(56.dp))
            Text(state.temperature(data.temp, data.tempF) + state.unit.last(),
                maxLines = 1, autoSize = TextAutoSize.StepBased(26.sp, 58.sp),
                fontWeight = FontWeight.Light, lineHeight = 66.sp)
        }
        val low = state.temperature(today.low, today.lowF)
        val high = state.temperature(today.high, today.highF)
        Text("${condition.title}   $low – $high", fontSize = 16.sp, textAlign = TextAlign.Center)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            data.feelsLike?.let {
                Text(tr(R.string.weather14_feels, state.temperature(it, data.feelsLikeF)),
                    fontSize = 14.sp, color = dawn.onSurfaceVariant)
            }
            today.rain?.let {
                Text(tr(R.string.weather14_rain, it), fontSize = 14.sp,
                    textAlign = TextAlign.Center, color = dawn.onSurfaceVariant)
            }
        }
        val status = when {
            state.loading -> tr(R.string.weather14_refreshing)
            state.failed -> state.error
            data.stale(now) -> tr(R.string.weather14_stale)
            else -> tr(R.string.weather14_updated, data.updatedAt())
        }
        Text(status, fontSize = 13.sp, color = if (state.failed && !state.loading) dawn.error
            else dawn.onSurfaceVariant, textAlign = TextAlign.Center)
    }
    val hours = data.remaining(now)
    if (hours.isNotEmpty()) Panel {
        var selectedHour by rememberSaveable(state.selected, data.place, data.zone) { mutableLongStateOf(0L) }
        val localTime = data.local(now)
        val offset = if (localTime.offset != localTime.withZoneSameInstant(ZoneId.systemDefault()).offset)
            " · UTC" + localTime.offset.id.replace("Z", "+00:00") else ""
        ForecastHeading(tr(R.string.weather14_hourly) + offset, tr(R.string.weather16_tap_hour))
        if (!cached) peakRain(hours, now)?.let { peak ->
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr(R.string.weather16_peak, peak.chance), color = dawn.secondary, fontSize = 14.sp)
                peak.endsAt?.let { end ->
                    val interval = data.rainInterval(end)
                    val tomorrow = data.local(end - 3600).toLocalDate() > localTime.toLocalDate()
                    Text(if (tomorrow) tr(R.string.weather14_midnight, interval) else interval,
                        color = dawn.onSurfaceVariant, fontSize = 14.sp)
                }
            }
        }
        val events = data.solarEvents(now)
        key(data.place, data.zone) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 6.dp, end = 6.dp, bottom = 8.dp)) {
                var from = now
                for (hour in hours) {
                    for (event in events) if (event.time > from && event.time <= hour.time) {
                        SolarColumn(data, event)
                    }
                    val local = data.local(hour.time)
                    val kind = sky(hour.code, hour.daylight ?: (local.hour in 6..17))
                    val midnight = local.hour == 0
                    val label = if (midnight) tr(R.string.weather14_midnight, local.format(hm)) else local.format(hm)
                    HourColumn(label, kind.icon, kind.title,
                        state.temperature(hour.temp, hour.tempF), hour.rain?.let { "$it%" } ?: "—", midnight = midnight,
                        onClick = { selectedHour = hour.time })
                    from = hour.time
                }
                for (event in events) if (event.time > from) SolarColumn(data, event)
            }
        }
        hours.firstOrNull { it.time == selectedHour }?.let {
            HourDetails(data, it, state, cached) { selectedHour = 0L }
        }
    }
    val upcoming = data.upcoming(now)
    if (upcoming.isNotEmpty()) Panel {
        ForecastHeading(tr(R.string.weather14_days))
        upcoming.forEach { day ->
            val date = LocalDate.parse(day.date)
            val kind = sky(day.code)
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 37.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ForecastCell(shortDay(date), if (englishUi) 1.65f else 1.3f, TextAlign.Start)
                Spacer(Modifier.width(4.dp))
                ForecastCell(date.dayOfWeek.getDisplayName(TextStyle.SHORT, uiLocale), 1.1f, TextAlign.Start)
                Box(Modifier.weight(.85f), contentAlignment = Alignment.Center) {
                    Image(painterResource(kind.icon), kind.title, Modifier.size(24.dp))
                }
                ForecastCell(day.rain?.let { "$it%" } ?: "—", 1.4f, color = dawn.secondary)
                ForecastCell(state.temperature(day.low, day.lowF), 1.23f, color = dawn.onSurfaceVariant)
                Text("–", Modifier.padding(start = 8.dp), color = dawn.onSurfaceVariant)
                ForecastCell(state.temperature(day.high, day.highF), 1.1f)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton({ open(WEATHER_SITE) }) {
            Text("Open-Meteo", color = dawn.onSurfaceVariant, fontSize = 13.sp)
        }
        TextButton({ open("https://creativecommons.org/licenses/by/4.0/") }) {
            Text(tr(R.string.weather14_license), color = dawn.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun SolarColumn(data: Forecast, event: SolarEvent) {
    val label = if (event.sunrise) tr(R.string.weather14_rise) else tr(R.string.weather14_set)
    HourColumn(data.local(event.time).format(hm), R.drawable.w_sunrise, label, label, "",
        solar = true, sunset = !event.sunrise)
}

@Composable
private fun ForecastHeading(title: String, hint: String? = null) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, color = dawn.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (hint != null) Text(hint, color = dawn.primary, fontSize = 13.sp)
    }
}

@Composable
private fun RowScope.ForecastCell(value: String, weight: Float, alignment: TextAlign = TextAlign.End,
    color: Color = dawn.onSurface) {
    Text(value, Modifier.weight(weight), textAlign = alignment, maxLines = 1, color = color,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
        autoSize = TextAutoSize.StepBased(10.sp, 16.sp))
}

@Composable
private fun HourColumn(time: String, icon: Int, description: String, title: String, rain: String,
    midnight: Boolean = false, solar: Boolean = false, sunset: Boolean = false, onClick: (() -> Unit)? = null) {
    val action = if (onClick == null) Modifier else Modifier.clip(RoundedCornerShape(12.dp))
        .clickable(role = Role.Button, onClickLabel = tr(R.string.weather16_details), onClick = onClick)
    Column(Modifier.widthIn(min = if (midnight || !is24h) 78.dp else 62.dp).then(action).padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(time, fontSize = 13.sp, color = if (midnight || solar) dawn.primary else dawn.onSurfaceVariant)
        Image(painterResource(icon), if (solar) null else description,
            Modifier.size(25.dp).rotate(if (sunset) 180f else 0f))
        Text(title, fontWeight = FontWeight.Medium, color = if (solar) dawn.primary else dawn.onSurface)
        Text(rain, color = dawn.secondary, fontSize = 13.sp)
    }
}

@Composable
private fun HourDetails(data: Forecast, hour: Hour, state: Weather, cached: Boolean, close: () -> Unit) {
    val local = data.local(hour.time)
    val kind = sky(hour.code, hour.daylight ?: (local.hour in 6..17))
    AlertDialog(
        onDismissRequest = close,
        title = { Text("${shortDay(local.toLocalDate())} · ${local.format(hm)}") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cached) Text(tr(R.string.weather15_cached, data.updatedAt()), color = dawn.secondary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(painterResource(kind.icon), null, Modifier.size(36.dp))
                    Text(state.temperature(hour.temp, hour.tempF) + state.unit.last(), fontSize = 24.sp,
                        color = dawn.onSurface)
                    Text(kind.title)
                }
                hour.feelsLike?.let {
                    StatusLine(tr(R.string.weather16_feels), state.temperature(it, hour.feelsLikeF) + state.unit.last())
                }
                hour.humidity?.let { StatusLine(tr(R.string.weather16_humidity), "$it%") }
                hour.windSpeed?.let { StatusLine(tr(R.string.weather16_wind), tr(R.string.weather16_kmh, it)) }
                if (hour.rain != null || hour.precipitation != null) {
                    HorizontalDivider()
                    Text(data.rainInterval(hour.time), color = dawn.primary, fontWeight = FontWeight.Medium)
                    hour.rain?.let { StatusLine(tr(R.string.weather16_chance), "$it%") }
                    hour.precipitation?.let { StatusLine(tr(R.string.weather16_precip), tr(R.string.weather16_mm, it)) }
                }
            }
        },
        confirmButton = { TextButton(close) { Text(tr(R.string.weather14_close)) } },
    )
}

@Composable
private fun MainActivity.WeatherStatus(state: Weather, now: Long, auto: Boolean, background: Boolean,
    refresh: () -> Unit) {
    val widget = remember(now) {
        AppWidgetManager.getInstance(this).getAppWidgetIds(ComponentName(this, MorningWidget::class.java)).isNotEmpty()
    }
    fun stamp(time: Long): String {
        if (time <= 0L) return tr(R.string.weather14_no_time)
        val local = Instant.ofEpochSecond(time).atZone(ZoneId.systemDefault())
        return if (local.toLocalDate() == LocalDate.now()) local.format(hm)
            else "${local.monthValue}/${local.dayOfMonth}  ${local.format(hm)}"
    }
    val status = when {
        !widget -> tr(R.string.weather14_no_widget)
        auto && !background -> tr(R.string.weather14_waiting_location)
        state.backgroundScheduled -> tr(R.string.weather14_scheduled)
        else -> tr(R.string.weather14_pending)
    }
    Panel {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.weather14_status), Modifier.weight(1f), fontWeight = FontWeight.Medium)
            TextButton(refresh, enabled = !state.loading) { Text(if (state.loading) tr(R.string.weather14_refreshing) else tr(R.string.weather14_refresh_now)) }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusLine(tr(R.string.weather14_background_updates), status)
            if (auto) StatusLine(tr(R.string.weather14_last_fix), stamp(state.lastLocated))
            StatusLine(tr(R.string.weather14_last_update), stamp(state.forecast?.updated ?: 0))
            if (state.failed && !state.loading) Text("${stamp(state.lastAttempt)} · ${state.error}",
                color = dawn.error, fontSize = 14.sp)
        }
    }
}

@Composable
private fun StatusLine(title: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), fontSize = 14.sp, color = dawn.onSurfaceVariant)
        Text(value, Modifier.weight(1.25f), fontSize = 14.sp, textAlign = TextAlign.End)
    }
}
