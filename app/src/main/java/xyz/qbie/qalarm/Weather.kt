package xyz.qbie.qalarm

import android.Manifest
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.UserManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.net.URI
import java.net.UnknownHostException
import java.time.Instant
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlin.coroutines.resume

internal const val AUTO_PLACE = "自動定位"
internal const val WEATHER_SITE = "https://open-meteo.com/"
private const val JOB = 7272
private const val CHECK_INTERVAL = 30 * 60_000L
private const val CURRENT_PLACE = "目前位置"

internal fun Context.unlocked() = getSystemService(UserManager::class.java)?.isUserUnlocked == true
internal fun Context.locationGranted() =
    checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
internal fun Context.backgroundGranted() = locationGranted() &&
    checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

internal val Context.weather: Weather get() = (applicationContext as ClockApp).weather

// Don't wake location providers just to check if the device might have moved.
private suspend fun Context.locate(passiveOnly: Boolean): Location? {
    if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val manager = getSystemService(LocationManager::class.java) ?: return null
    if (!manager.isLocationEnabled) return null
    val providers = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .filter { manager.isProviderEnabled(it) }
    val recent = (providers + LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.elapsedRealtimeNanos }
    if (passiveOnly) return recent?.takeIf { it.elapsedRealtimeAgeMillis < CHECK_INTERVAL }
    if (recent != null && recent.elapsedRealtimeAgeMillis < 5 * 60_000) return recent
    for (provider in providers) {
        val fix = withTimeoutOrNull(7000) {
            suspendCancellableCoroutine<Location?> { continuation ->
                val cancel = CancellationSignal()
                continuation.invokeOnCancellation { cancel.cancel() }
                manager.getCurrentLocation(provider, cancel, mainExecutor) { continuation.resume(it) }
            }
        }
        if (fix != null) return fix
    }
    return recent?.takeIf { it.elapsedRealtimeAgeMillis < CHECK_INTERVAL }
}

// Only administrative names belong on the lockable device's home screen. Never
// use a street or address line, even when the geocoder includes one.
internal fun districtName(subLocality: String?, locality: String?, county: String?, region: String?): String? {
    val parts = listOfNotNull(subLocality, locality, county, region)
        .map { it.trim() }.filter { it.length in 2..16 && it.none(Char::isISOControl) }
    return parts.firstOrNull { it.last() in "區鎮鄉" }
        ?: parts.firstOrNull { it.last() in "縣市" }
        ?: parts.firstOrNull { it == locality || it == county || it == region }
}

private suspend fun Context.district(fix: Location): String? = try {
    if (!Geocoder.isPresent()) null else withTimeoutOrNull(2_500) {
        suspendCancellableCoroutine<String?> { continuation ->
            Geocoder(this@district, Locale.TAIWAN).getFromLocation(fix.latitude, fix.longitude, 1,
                object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: List<Address>) {
                        val address = addresses.firstOrNull()
                        continuation.resume(address?.let {
                            districtName(it.subLocality, it.locality, it.subAdminArea, it.adminArea)
                        })
                    }

                    override fun onError(errorMessage: String?) = continuation.resume(null)
                })
        }
    }
} catch (cancel: CancellationException) {
    throw cancel
} catch (_: Exception) {
    null // Weather remains usable without a platform geocoder.
}

// Without a running process there is deliberately no retained coordinate.
// A new district then serves as an approximate movement signal.
internal fun moved(distanceMeters: Float?, district: String?, previous: String?) =
    if (distanceMeters != null) distanceMeters >= 5_000 else district != null && district != previous

private fun download(place: WeatherPlace): Forecast {
    val connection = URI.create(place.endpoint).toURL().openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.setRequestProperty("User-Agent", "Q-Alarm-Clock/1.3 (github.com/qbiexyz/q-alarm-clock)")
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
    var error by mutableStateOf(prefs.getString("failure", "").orEmpty())
        private set
    var lastLocated by mutableLongStateOf(prefs.getLong("locationTime", 0))
        private set
    var lastAttempt by mutableLongStateOf(prefs.getLong("attemptTime", 0))
        private set
    var backgroundScheduled by mutableStateOf(false)
        private set
    // Only the in-memory reference to the last successful forecast is used
    // to measure movement. No coordinates go into preferences or job extras.
    private var reference: Location? = null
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
        lastLocated = 0
        lastAttempt = 0
        reference = null
        prefs.edit {
            putString("place", name)
            remove("forecast")
            remove("locationTime")
            remove("attemptTime")
            remove("failure")
        }
        render()
        schedule()
    }

    private fun render() = MorningWidget.render(app, app.clock.state)

    private fun canRun() = selected.isNotBlank() &&
        (selected != AUTO_PLACE || app.backgroundGranted()) &&
        AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, MorningWidget::class.java)).isNotEmpty()

    fun schedule() {
        val scheduler = jobs ?: return
        val pending = scheduler.getPendingJob(JOB)
        if (!canRun()) {
            backgroundScheduled = false
            if (pending != null) cancelJob()
            return
        }
        // Reuse the existing job on every widget update. Replacing it would
        // reset its execution window. Also replaces the 1.2 one-shot job.
        if (pending != null && pending.isPeriodic && pending.isPersisted && pending.intervalMillis == CHECK_INTERVAL) {
            backgroundScheduled = true
            return
        }
        val request = JobInfo.Builder(JOB, ComponentName(app, WeatherJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(CHECK_INTERVAL)
            .setPersisted(true)
            .build()
        backgroundScheduled = try {
            scheduler.schedule(request) == JobScheduler.RESULT_SUCCESS
        } catch (_: IllegalStateException) {
            false // System job limit. The next widget/page visit can retry.
        }
    }

    fun cancelJob() {
        backgroundScheduled = false
        jobs?.cancel(JOB)
    }

    suspend fun refresh(background: Boolean = false) {
        if (background && !canRun()) {
            cancelJob()
            return
        }
        if (loading || selected.isBlank()) return
        val now = Instant.now().epochSecond
        val name = selected
        val auto = name == AUTO_PLACE
        val previous = forecast
        val due = !background || previous == null || previous.refreshDue(now)
        if (!due && !auto) return
        val token = ++generation
        fun begin() {
            lastAttempt = now
            loading = true
            error = ""
            prefs.edit { putLong("attemptTime", now); remove("failure") }
        }
        var message = "找不到位置，請開啟定位或選擇縣市"
        try {
            if (due) begin()
            val fix = if (auto) app.locate(passiveOnly = !due) else null
            if (generation != token) return
            val place = if (auto) {
                if (fix == null) {
                    if (due) error = message
                    return
                }
                val fixTime = Instant.now().epochSecond - fix.elapsedRealtimeAgeMillis / 1000
                if (lastLocated != fixTime) {
                    lastLocated = fixTime
                    prefs.edit { putLong("locationTime", lastLocated) }
                }
                val distance = reference?.distanceTo(fix)
                val cached = previous?.place?.takeUnless { it == CURRENT_PLACE }
                // Reject old fixes and stationary devices before asking the
                // optional geocoder, which itself can require network access.
                if (!due && (fixTime <= previous.updated ||
                        (distance != null && !moved(distance, null, cached)))) return
                val district = if (cached != null && distance != null && distance < 1_000) cached else app.district(fix)
                if (generation != token) return
                if (!due && !moved(distance, district, cached)) return
                if (!due) begin()
                WeatherPlace(district ?: CURRENT_PLACE, fix.latitude, fix.longitude)
            } else weatherCities.first { it.name == name }
            if (background && !canRun()) return
            message = "無法更新天氣，請稍後重試"
            val latest = withContext(Dispatchers.IO) { download(place) }
            if (generation == token) {
                reference = fix
                forecast = latest
                prefs.edit { putString("forecast", Json.encodeToString(latest)) }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: UnknownHostException) {
            if (generation == token && loading) error = "無法連線，請檢查網路"
        } catch (_: Exception) {
            if (generation == token && loading) error = message
        } finally {
            if (generation == token && loading) {
                if (error.isNotBlank()) prefs.edit { putString("failure", error) }
                loading = false
                render()
            }
        }
    }
}

// Reconcile the previous version's one-shot job even if the user leaves
// the existing widget in place and never opens the new version.
class WeatherReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (context.unlocked()) context.weather.schedule()
    }
}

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
