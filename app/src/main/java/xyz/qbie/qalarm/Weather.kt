package xyz.qbie.qalarm

import android.Manifest
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.UserManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.net.URI
import java.time.Instant
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlin.coroutines.resume

internal const val AUTO_PLACE = "自動定位"
internal const val WEATHER_SITE = "https://open-meteo.com/"
private const val JOB = 7272

internal fun Context.unlocked() = getSystemService(UserManager::class.java)?.isUserUnlocked == true
internal fun Context.locationGranted() =
    checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
internal fun Context.backgroundGranted() = locationGranted() &&
    checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

internal val Context.weather: Weather get() = (applicationContext as ClockApp).weather

private suspend fun Context.locate(): WeatherPlace? {
    if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val manager = getSystemService(LocationManager::class.java) ?: return null
    if (!manager.isLocationEnabled) return null
    val providers = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .filter { manager.isProviderEnabled(it) }
    val recent = (providers + LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.elapsedRealtimeNanos }
    fun place(location: Location) = WeatherPlace("目前位置", location.latitude, location.longitude)
    if (recent != null && recent.elapsedRealtimeAgeMillis < 5 * 60_000) return place(recent)
    for (provider in providers) {
        val fix = withTimeoutOrNull(7000) {
            suspendCancellableCoroutine<Location?> { continuation ->
                val cancel = CancellationSignal()
                continuation.invokeOnCancellation { cancel.cancel() }
                manager.getCurrentLocation(provider, cancel, mainExecutor) { continuation.resume(it) }
            }
        }
        if (fix != null) return place(fix)
    }
    return recent?.takeIf { it.elapsedRealtimeAgeMillis < 30 * 60_000 }?.let(::place)
}

private fun download(place: WeatherPlace): Forecast {
    val connection = URI.create(place.endpoint).toURL().openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.setRequestProperty("User-Agent", "Q-Alarm-Clock/1.1 (github.com/qbiexyz/q-alarm-clock)")
        check(connection.responseCode == 200)
        val body = connection.inputStream.use { it.readNBytes(131073) }
        require(body.size <= 131072)
        return parseForecast(body.decodeToString(), place.name, Instant.now().epochSecond)
    } finally {
        connection.disconnect()
    }
}

// Main-thread state shared by the widget, forecast activity and JobService.
// Weather never participates in direct boot, alarm scheduling or alarm backups.
internal class Weather(private val app: ClockApp) {
    private val prefs = app.getSharedPreferences("weather", Context.MODE_PRIVATE)
    var selected by mutableStateOf(prefs.getString("place", "").orEmpty())
        private set
    var forecast by mutableStateOf(runCatching {
        prefs.getString("forecast", null)?.let { Json.decodeFromString<Forecast>(it) }
    }.getOrNull())
        private set
    var dark by mutableStateOf(prefs.getBoolean("dark", false))
        private set
    var showAlarm by mutableStateOf(prefs.getBoolean("alarm", false))
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set
    private var generation = 0
    private val jobs get() = app.getSystemService(JobScheduler::class.java)

    fun appearance(darkText: Boolean, nextAlarm: Boolean) {
        dark = darkText
        showAlarm = nextAlarm
        prefs.edit { putBoolean("dark", dark); putBoolean("alarm", showAlarm) }
        render()
    }

    fun select(name: String) {
        if (selected == name) return
        generation++
        cancelJob()
        selected = name
        forecast = null
        loading = false
        error = ""
        prefs.edit { putString("place", name); remove("forecast") }
        render()
    }

    private fun render() = MorningWidget.render(app, app.clock.state)

    private fun canRun() = !loading && selected.isNotBlank() &&
        (selected != AUTO_PLACE || app.backgroundGranted()) &&
        AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, MorningWidget::class.java)).isNotEmpty()

    fun schedule() {
        if (!canRun()) return
        val now = Instant.now().epochSecond
        if (forecast?.let { it.today(now) != null && now - it.updated < 45 * 60 } == true) return
        val scheduler = jobs ?: return
        if (scheduler.getPendingJob(JOB) == null) {
            scheduler.schedule(JobInfo.Builder(JOB, ComponentName(app, WeatherJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())
        }
    }

    fun cancelJob() { jobs?.cancel(JOB) }

    suspend fun refresh(background: Boolean = false) {
        if (loading || selected.isBlank() || (background && !canRun())) return
        val name = selected
        val token = ++generation
        loading = true
        error = ""
        var message = "找不到位置，請開啟定位或選擇縣市"
        try {
            val place = if (name == AUTO_PLACE) app.locate() else weatherCities.find { it.name == name }
            if (generation != token) return
            if (place == null) {
                error = message
                return
            }
            message = "無法更新天氣，請稍後重試"
            val latest = withContext(Dispatchers.IO) { download(place) }
            if (generation == token) {
                forecast = latest
                prefs.edit { putString("forecast", Json.encodeToString(latest)) }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            if (generation == token) error = message
        } finally {
            if (generation == token) {
                loading = false
                render()
            }
        }
    }
}

// Android coalesces widget updates. Only enqueue a network job when the host
// requests an update and data is due. Removing the last widget stops the work.
class WeatherJob : JobService() {
    private var task: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (!unlocked()) return false
        task = CoroutineScope(Dispatchers.Main).launch {
            weather.refresh(background = true)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        task?.cancel()
        return false
    }
}
