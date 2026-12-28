package xyz.qbie.qalarm

import android.Manifest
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.LocalDate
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
            if (foreground) denied = false
            var retryAfter = 0L
            while (true) {
                now = Instant.now().epochSecond
                val fresh = state.forecast?.let { it.today(now) != null && now - it.updated < 1800 } == true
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
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!preferences && selected) {
                    if (forecast != null) ForecastView(forecast, now) { open(Intent(Intent.ACTION_VIEW, it.toUri())) }
                    else {
                        Image(painterResource(R.drawable.w_partly), null, Modifier.padding(top = 48.dp).size(72.dp))
                        Text(if (state.loading) "正在更新" else state.selected, fontSize = 20.sp)
                    }
                    if (state.error.isNotBlank()) Text(state.error, color = dawn.error)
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
                        else -> "自動定位只會將概略座標傳給 Open-Meteo 查詢天氣。"
                    }, Modifier.padding(horizontal = 6.dp), fontSize = 13.sp, color = dawn.onSurfaceVariant)
                    if (preferences) Panel {
                        OptionRow("小工具字色", if (state.dark) "深色" else "白色", Icons.Rounded.Contrast) {
                            state.appearance(!state.dark, state.showAlarm)
                        }
                        ToggleRow("顯示下個鬧鐘", state.showAlarm) { state.appearance(state.dark, it) }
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
private fun ForecastView(data: Forecast, now: Long, open: (String) -> Unit) {
    val today = data.today(now) ?: return
    val condition = sky(data.code, data.daylight)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(data.place, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = dawn.primary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painterResource(condition.icon), null, Modifier.size(56.dp))
            Text("${data.temp}°", fontSize = 64.sp, fontWeight = FontWeight.Light, lineHeight = 76.sp)
        }
        Text("${condition.title}　${today.low}° – ${today.high}°" +
            (today.rain?.let { "　降雨 $it%" } ?: ""))
        Text("${data.local(data.updated).format(hm)} 更新" + if (data.stale(now)) " · 資料可能已過時" else "",
            fontSize = 13.sp, color = dawn.onSurfaceVariant)
    }
    val hours = data.remaining(now)
    if (hours.isNotEmpty()) Panel {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 8.dp)) {
            hours.forEach { hour ->
                val local = data.local(hour.time)
                val kind = sky(hour.code, local.hour in 6..17)
                Column(Modifier.width(62.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(local.format(hm), fontSize = 13.sp, color = dawn.onSurfaceVariant)
                    Image(painterResource(kind.icon), kind.title, Modifier.size(25.dp))
                    Text("${hour.temp}°", fontWeight = FontWeight.Medium)
                    Text(hour.rain?.let { "$it%" } ?: "—", color = dawn.secondary, fontSize = 13.sp)
                }
            }
        }
    }
    if (data.days.size > 1) Panel {
        data.days.drop(1).forEach { day ->
            val date = LocalDate.parse(day.date)
            val kind = sky(day.code)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${date.monthValue}/${date.dayOfMonth}  週${"一二三四五六日"[date.dayOfWeek.value - 1]}")
                Image(painterResource(kind.icon), kind.title, Modifier.size(24.dp))
                Text(day.rain?.let { "$it%" } ?: "—", color = dawn.secondary, fontSize = 14.sp)
                Text("${day.low}° – ${day.high}°")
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
