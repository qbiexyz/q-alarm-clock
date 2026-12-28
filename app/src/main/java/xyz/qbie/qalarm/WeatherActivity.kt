package xyz.qbie.qalarm

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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

class WeatherActivity : ComponentActivity() {
    private var foreground by mutableStateOf(false)
    private var background by mutableStateOf(false)
    private var denied by mutableStateOf(false)
    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) choose(AUTO_PLACE)
    }

    private fun choose(name: String) {
        denied = false
        weather.select(name)
        lifecycleScope.launch { weather.refresh() }
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure { message("請從系統設定或瀏覽器開啟") }
    }

    private fun permissions() {
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
    }

    override fun onResume() {
        super.onResume()
        val newlyGranted = locationGranted() && !foreground
        foreground = locationGranted()
        background = backgroundGranted()
        val auto = weather.selected == AUTO_PLACE
        val now = Instant.now().epochSecond
        if ((!auto || foreground) && ((auto && newlyGranted) ||
                weather.forecast?.let { it.today(now) != null && now - it.updated < 1800 } != true)) {
            lifecycleScope.launch { weather.refresh() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        clock.notices.track(this)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                snapshotFlow { clock.state.queue.firstOrNull()?.key }.collect {
                    if (it != null) startActivity(ringScreen())
                }
            }
        }
        setContent {
            MaterialTheme(colorScheme = dawn) {
                Surface(Modifier.fillMaxSize(), color = dawn.background, contentColor = dawn.onBackground) {
                    WeatherPage()
                }
            }
        }
    }

    @Composable
    private fun WeatherPage() {
        val state = weather
        var cities by rememberSaveable { mutableStateOf(false) }
        var now by remember { mutableLongStateOf(Instant.now().epochSecond) }
        LaunchedEffect(state.forecast) {
            while (true) {
                now = Instant.now().epochSecond
                delay(30000)
            }
        }
        val forecast = state.forecast?.takeIf { it.today(now) != null }
        val auto = state.selected == AUTO_PLACE
        val selected = state.selected.isNotEmpty()
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().height(66.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton({ finish() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                Text("今日天氣", Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold)
                if (state.loading) CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), strokeWidth = 2.dp)
                else if (selected) IconButton({ lifecycleScope.launch { state.refresh() } }) {
                    Icon(Icons.Rounded.Refresh, "更新天氣")
                }
            }
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp).padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (forecast != null) ForecastView(forecast, now) { open(Intent(Intent.ACTION_VIEW, it.toUri())) }
                if (state.error.isNotEmpty()) Text(state.error, color = dawn.error)
                if (!selected) {
                    Image(painterResource(R.drawable.w_partly), null,
                        Modifier.align(Alignment.CenterHorizontally).padding(top = 20.dp).size(68.dp))
                    Text("選擇天氣地點", Modifier.align(Alignment.CenterHorizontally),
                        fontWeight = FontWeight.Medium, fontSize = 20.sp)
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
                if (!selected || auto) Text(when {
                    denied -> "可直接選擇縣市，無需定位。"
                    auto && foreground && !background -> "移動時要自動更新，請在「權限 → 位置」選「一律允許」。"
                    else -> "自動定位只會將概略座標傳給 Open-Meteo 查詢天氣。"
                }, Modifier.padding(horizontal = 6.dp), fontSize = 13.sp, color = dawn.onSurfaceVariant)
                Panel {
                    OptionRow("小工具字色", if (state.dark) "深色" else "白色", Icons.Rounded.Contrast) {
                        state.appearance(!state.dark, state.showAlarm)
                    }
                    OptionRow("顯示下個鬧鐘", if (state.showAlarm) "開啟" else "關閉", Icons.Rounded.Alarm) {
                        state.appearance(state.dark, !state.showAlarm)
                    }
                }
            }
        }
        if (cities) PickOne("選擇縣市", weatherCities.map { it.name },
            weatherCities.indexOfFirst { it.name == state.selected }, { cities = false }) {
            choose(weatherCities[it].name)
        }
    }
}

@Composable
private fun ForecastView(data: Forecast, now: Long, open: (String) -> Unit) {
    val today = data.today(now) ?: return
    val condition = sky(data.code, data.daylight)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(data.place, fontSize = 18.sp, color = dawn.primary)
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
