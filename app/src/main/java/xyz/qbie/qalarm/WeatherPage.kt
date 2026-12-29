package xyz.qbie.qalarm

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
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
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun MainActivity.WeatherRefresh() {
    if (weather.loading) CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), strokeWidth = 2.dp)
    else if (weather.selected.isNotBlank()) {
        IconButton({ lifecycleScope.launch { weather.refresh() } }) {
            Icon(Icons.Rounded.Refresh, "更新天氣", tint = dawn.onSurfaceVariant)
        }
    }
}

@Composable
internal fun MainActivity.WeatherPage(preferences: Boolean, settings: () -> Unit) {
    val state = weather
    var cities by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var foreground by remember { mutableStateOf(locationGranted()) }
    var background by remember { mutableStateOf(backgroundGranted()) }
    var now by remember { mutableLongStateOf(Instant.now().epochSecond) }
    val selected = state.selected.isNotEmpty()
    val auto = state.selected == AUTO_PLACE
    val forecast = state.forecast?.takeIf { it.today(now) != null }

    fun choose(name: String) {
        denied = false
        state.select(name)
        lifecycleScope.launch { state.refresh() }
    }

    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) choose(AUTO_PLACE)
    }
    fun open(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure { message("請從系統設定或瀏覽器開啟") }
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
                val fresh = state.forecast?.let { !it.legacy && it.today(now) != null && now - it.updated < 1800 } == true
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
                    if (forecast != null) ForecastView(forecast, now, state.error) {
                        open(Intent(Intent.ACTION_VIEW, it.toUri()))
                    }
                    else {
                        Image(painterResource(R.drawable.w_partly), null, Modifier.padding(top = 48.dp).size(72.dp))
                        Text(if (state.loading) "正在更新" else state.selected, fontSize = 20.sp)
                        if (state.error.isNotBlank()) Text(state.error, color = dawn.error)
                    }
                    if (auto && !foreground) TextButton({ settings() }) { Text("允許位置或選擇縣市") }
                    else if (forecast == null && !state.loading) TextButton({ settings() }) { Text("變更地點") }
                } else {
                    if (!preferences) {
                        Image(painterResource(R.drawable.w_partly), null, Modifier.padding(top = 32.dp).size(76.dp))
                        Text("選擇天氣地點", fontWeight = FontWeight.Medium, fontSize = 20.sp)
                    }
                    Panel {
                        OptionRow(AUTO_PLACE, if (auto) "已選用" else "", Icons.Rounded.MyLocation) {
                            if (locationGranted()) choose(AUTO_PLACE)
                            else askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                        OptionRow("選擇縣市", if (auto) "" else state.selected, Icons.Rounded.Place) { cities = true }
                        if (denied || (auto && !foreground)) OptionRow("允許概略位置", "開啟設定") { permissions() }
                        else if (auto) OptionRow("背景定位", if (background) "已允許" else "前往設定") { permissions() }
                        if (selected) OptionRow("關閉天氣", icon = Icons.Rounded.CloudOff) { choose("") }
                    }
                    if (!selected || auto || denied) Text(when {
                        denied -> "可直接選擇縣市，無需定位。"
                        auto && foreground && !background -> "隨移動更新桌面天氣，請在「權限 → 位置」選「一律允許」。"
                        else -> "使用概略位置查詢 Open-Meteo，並由系統地名服務辨識地區。"
                    }, Modifier.padding(horizontal = 6.dp), fontSize = 13.sp, color = dawn.onSurfaceVariant)
                    if (preferences) Panel {
                        OptionRow("小工具字色", if (state.dark) "深色" else "白色", Icons.Rounded.Contrast) {
                            state.appearance(!state.dark, state.showAlarm)
                        }
                        ToggleRow("顯示下個鬧鐘", state.showAlarm) { state.appearance(state.dark, it) }
                    }
                    if (preferences && selected) WeatherStatus(state, now, auto, background) {
                        lifecycleScope.launch { state.refresh() }
                    }
                }
            }
        }
    }
    if (cities) PickOne("選擇縣市", weatherCities.map { it.name },
        weatherCities.indexOfFirst { it.name == state.selected }, { cities = false }) {
        choose(weatherCities[it].name)
    }
}

@Composable
private fun ForecastView(data: Forecast, now: Long, error: String, open: (String) -> Unit) {
    val today = data.today(now) ?: return
    val condition = sky(data.code, data.daylight)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(data.place, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = dawn.primary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painterResource(condition.icon), null, Modifier.size(56.dp))
            Text("${data.temp}°", fontSize = 58.sp, fontWeight = FontWeight.Light, lineHeight = 66.sp)
        }
        Text("${condition.title}　${today.low}° – ${today.high}°", fontSize = 16.sp)
        val more = listOfNotNull(data.feelsLike?.let { "體感 $it°" }, today.rain?.let { "降雨 $it%" })
        if (more.isNotEmpty()) Text(more.joinToString("　"), fontSize = 14.sp, color = dawn.onSurfaceVariant)
        val status = when {
            error.isNotBlank() -> " · $error"
            data.stale(now) -> " · 資料可能已過時"
            else -> ""
        }
        Text("${data.updatedAt()} 更新$status", fontSize = 13.sp,
            color = if (error.isBlank()) dawn.onSurfaceVariant else dawn.error, textAlign = TextAlign.Center)
    }
    val hours = data.remaining(now)
    if (hours.isNotEmpty()) Panel {
        ForecastHeading("未來 24 小時")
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
                    HourColumn(if (midnight) "明 00:00" else local.format(hm), kind.icon, kind.title,
                        "${hour.temp}°", hour.rain?.let { "$it%" } ?: "—", midnight = midnight)
                    from = hour.time
                }
                for (event in events) if (event.time > from) SolarColumn(data, event)
            }
        }
    }
    val upcoming = data.upcoming(now)
    if (upcoming.isNotEmpty()) Panel {
        ForecastHeading("未來五天")
        upcoming.forEach { day ->
            val date = LocalDate.parse(day.date)
            val kind = sky(day.code)
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 37.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ForecastCell("${date.monthValue}/${date.dayOfMonth}", 1.3f, TextAlign.Start)
                Spacer(Modifier.width(4.dp))
                ForecastCell("週${weekNames[date.dayOfWeek.value - 1]}", 1.1f, TextAlign.Start)
                Box(Modifier.weight(.85f), contentAlignment = Alignment.Center) {
                    Image(painterResource(kind.icon), kind.title, Modifier.size(24.dp))
                }
                ForecastCell(day.rain?.let { "$it%" } ?: "—", 1.4f, color = dawn.secondary)
                ForecastCell("${day.low}°", 1.23f, color = dawn.onSurfaceVariant)
                Text("–", Modifier.padding(start = 8.dp), color = dawn.onSurfaceVariant)
                ForecastCell("${day.high}°", .97f)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton({ open(WEATHER_SITE) }) {
            Text("Open-Meteo", color = dawn.onSurfaceVariant, fontSize = 13.sp)
        }
        TextButton({ open("https://creativecommons.org/licenses/by/4.0/") }) {
            Text("CC BY 4.0 · 溫度取整", color = dawn.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun SolarColumn(data: Forecast, event: SolarEvent) {
    val label = if (event.sunrise) "日出" else "日落"
    HourColumn(data.local(event.time).format(hm), R.drawable.w_sunrise, label, label, "",
        solar = true, sunset = !event.sunrise)
}

@Composable
private fun ForecastHeading(title: String) {
    Text(title, Modifier.padding(start = 16.dp, top = 6.dp, bottom = 4.dp),
        color = dawn.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
    midnight: Boolean = false, solar: Boolean = false, sunset: Boolean = false) {
    Column(Modifier.widthIn(min = if (midnight) 76.dp else 62.dp).padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(time, fontSize = 13.sp, color = if (midnight || solar) dawn.primary else dawn.onSurfaceVariant)
        Image(painterResource(icon), if (solar) null else description,
            Modifier.size(25.dp).rotate(if (sunset) 180f else 0f))
        Text(title, fontWeight = FontWeight.Medium, color = if (solar) dawn.primary else dawn.onSurface)
        Text(rain, color = dawn.secondary, fontSize = 13.sp)
    }
}

@Composable
private fun MainActivity.WeatherStatus(state: Weather, now: Long, auto: Boolean, background: Boolean,
    refresh: () -> Unit) {
    val widget = remember(now) {
        AppWidgetManager.getInstance(this).getAppWidgetIds(ComponentName(this, MorningWidget::class.java)).isNotEmpty()
    }
    fun stamp(time: Long): String {
        if (time <= 0L) return "尚無紀錄"
        val local = Instant.ofEpochSecond(time).atZone(ZoneId.systemDefault())
        return if (local.toLocalDate() == LocalDate.now()) local.format(hm)
            else local.format(DateTimeFormatter.ofPattern("M/d HH:mm"))
    }
    val status = when {
        !widget -> "未放置小工具"
        auto && !background -> "需要背景定位權限"
        state.backgroundScheduled -> "已排程"
        else -> "等待排程"
    }
    Panel {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("更新狀態", Modifier.weight(1f), fontWeight = FontWeight.Medium)
            TextButton(refresh, enabled = !state.loading) { Text(if (state.loading) "更新中" else "立即更新") }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusLine("背景更新", status)
            if (auto) StatusLine("上次定位", stamp(state.lastLocated))
            StatusLine("預報更新", stamp(state.forecast?.updated ?: 0))
            if (state.error.isNotEmpty()) Text("${stamp(state.lastAttempt)} · ${state.error}",
                color = dawn.error, fontSize = 14.sp)
        }
    }
}

@Composable
private fun StatusLine(title: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, fontSize = 14.sp, color = dawn.onSurfaceVariant)
        Text(value, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
