package xyz.qbie.qalarm

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val WEATHER_PAGE = 4
internal val clockTabs = listOf(R.string.alarm_tab, R.string.watch_tab, R.string.timer_tab,
    R.string.world_tab, R.string.weather_tab)
internal fun pageIndex(value: Int) = value.takeIf { it in clockTabs.indices } ?: 0

internal enum class SystemIssue(private val textId: Int) {
    VOLUME(R.string.alarm_muted),
    EXACT(R.string.grant_alarms),
    NOTICES(R.string.grant_notifications),
    PRIORITY(R.string.grant_importance),
    LIVE(R.string.grant_progress),
    FULL(R.string.grant_fullscreen),
    SCHEDULE(R.string.schedule_error);

    val message get() = tr(textId)
}

internal fun alarmSilent(index: Int, muted: Boolean): Boolean = index == 0 || muted

class MainActivity : ComponentActivity() {
    private val audio by lazy { requireNotNull(getSystemService(AudioManager::class.java)) }
    private var page by mutableIntStateOf(0)
    private var weatherSettings by mutableStateOf(false)
    private var settings by mutableStateOf(false)
    private var issues by mutableStateOf(emptyList<SystemIssue>())
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        clock.recover()
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        clock.notices.track(this)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        page = pageIndex(savedInstanceState?.getInt(PAGE) ?: intent.getIntExtra(PAGE, 0))
        weatherSettings = savedInstanceState?.getBoolean("weatherSettings") == true
        settings = savedInstanceState?.getBoolean("settings") == true
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch {
                    snapshotFlow { clock.state.queue.firstOrNull()?.key }.collect {
                        if (it != null) startActivity(ringScreen())
                    }
                }
                while (true) {
                    refresh()
                    delay(1500)
                }
            }
        }
        setContent {
            MaterialTheme(colorScheme = dawn) {
                val inSettings = settings || weatherSettings
                val forecastPage = page == WEATHER_PAGE && !inSettings
                val goToSettings = { if (forecastPage) weatherSettings = true else settings = true }
                val back = { if (weatherSettings) weatherSettings = false else settings = false }
                BackHandler(inSettings, onBack = back)
                BoxWithConstraints(Modifier.fillMaxSize().background(dawn.background).safeDrawingPadding()) {
                    val compact = maxHeight < 480.dp && maxWidth >= 540.dp
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        val tabs = clockTabs.map { tr(it) }
                        val icons = listOf(Icons.Rounded.Alarm, Icons.Rounded.Timer, Icons.Rounded.HourglassEmpty,
                            Icons.Rounded.Public, Icons.Rounded.WbSunny)
                        CompositionLocalProvider(LocalContentColor provides dawn.onBackground) {
                            if (compact && !inSettings) {
                                Row(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 12.dp)
                                    .height(58.dp).selectableGroup(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    tabs.forEachIndexed { i, name ->
                                        Surface(selected = page == i, onClick = { page = i },
                                            modifier = Modifier.weight(1f).height(48.dp), shape = CircleShape,
                                            color = if (page == i) dawn.primary else dawn.background,
                                            contentColor = if (page == i) dawn.onPrimary else dawn.onSurfaceVariant) {
                                            Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically) {
                                                Icon(icons[i], null, Modifier.size(20.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (i == 3) tr(R.string.world_short) else name, maxLines = 1, fontWeight = FontWeight.Medium,
                                                    autoSize = TextAutoSize.StepBased(8.sp, 16.sp))
                                            }
                                        }
                                    }
                                    if (forecastPage) WeatherRefresh()
                                    IconButton(goToSettings) {
                                        Icon(Icons.Rounded.Settings, if (forecastPage) tr(R.string.weather_settings) else tr(R.string.settings))
                                    }
                                }
                            } else Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().height(68.dp)
                                .padding(start = if (inSettings) 8.dp else 22.dp, end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                if (inSettings) IconButton(back) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.back))
                                }
                                Text(when {
                                    weatherSettings -> tr(R.string.weather_widget)
                                    settings -> tr(R.string.settings)
                                    else -> tabs[page]
                                },
                                    Modifier.weight(1f).semantics { heading() },
                                    maxLines = 1, autoSize = TextAutoSize.StepBased(18.sp, 27.sp), fontWeight = FontWeight.Bold)
                                if (forecastPage) WeatherRefresh()
                                if (!inSettings) IconButton(goToSettings) {
                                    Icon(Icons.Rounded.Settings, if (forecastPage) tr(R.string.weather_settings) else tr(R.string.settings),
                                        tint = dawn.onSurfaceVariant)
                                }
                            }
                            val data = clock.state
                            val warning = when (page) {
                                1 -> issues.firstOrNull { it == SystemIssue.NOTICES || it == SystemIssue.LIVE }
                                2 -> issues.firstOrNull()
                                else -> null
                            }
                            if (!inSettings && warning != null) Box(Modifier.widthIn(max = 560.dp).padding(horizontal = 16.dp)) {
                                AlertRow(warning.message) { resolve(warning) }
                            }
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                if (weatherSettings || forecastPage) WeatherPage(weatherSettings, goToSettings)
                                else if (settings) SettingsPage(clock, issues, ::resolve, ::requireNotices) {
                                    weatherSettings = true
                                }
                                else when (page) {
                                    0 -> AlarmPage(clock, issues, ::resolve, ::requireNotices)
                                    1 -> StopwatchPage(data.watch) {
                                        clock.changeWatch(it)
                                        if (it.start != 0L) requireNotices()
                                    }
                                    2 -> TimerPage(data.timers, data.book.timerPresets(),
                                        SystemIssue.EXACT !in issues && SystemIssue.SCHEDULE !in issues, {
                                        clock.changeTimers(data.timers, it)
                                        if (it.any { timer -> timer.end > 0L }) requireNotices()
                                    }) { presets -> clock.changeBook { it.withTimerPresets(presets) } }
                                    3 -> WorldClock(data.book.cities) { cities ->
                                        clock.changeBook { it.copy(cities = cities) }
                                    }
                                }
                            }
                            if (!inSettings && !compact) NavigationBar(containerColor = dawn.surfaceContainerLow,
                                windowInsets = WindowInsets(0, 0, 0, 0)) {
                                tabs.forEachIndexed { i, name ->
                                    NavigationBarItem(
                                        selected = page == i,
                                        onClick = { page = i },
                                        icon = { Icon(icons[i], null) },
                                        label = {
                                            Text(if (i == 3) tr(R.string.world_short) else name, Modifier.padding(horizontal = 1.dp), maxLines = 1, letterSpacing = 0.sp,
                                                autoSize = TextAutoSize.StepBased(7.sp, 12.sp, .5.sp))
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = dawn.onPrimary, indicatorColor = dawn.primary,
                                            selectedTextColor = dawn.primary,
                                            unselectedIconColor = dawn.onSurfaceVariant,
                                            unselectedTextColor = dawn.onSurfaceVariant)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra(PAGE)) {
            settings = false
            weatherSettings = false
            page = pageIndex(intent.getIntExtra(PAGE, 0))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(PAGE, page)
        outState.putBoolean("weatherSettings", weatherSettings)
        outState.putBoolean("settings", settings)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        (application as ClockApp).syncDisplay()
        clock.recover()
        refresh()
    }

    private fun requireNotices() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !getPreferences(MODE_PRIVATE).getBoolean("askedV1", false)) {
            getPreferences(MODE_PRIVATE).edit { putBoolean("askedV1", true) }
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun refresh() {
        // While visible, recover an overdue deadline even if the system did
        // not deliver its PendingIntent (for instance after changing a grant).
        val data = clock.state
        if (data.skipped.any { it.at <= System.currentTimeMillis() }) clock.recover()
        val due = data.nextWall()?.let { it <= System.currentTimeMillis() - 1000 } == true ||
            data.nextTimer()?.let { it <= android.os.SystemClock.elapsedRealtime() - 1000 } == true
        if (due) {
            runCatching { startForegroundService(Intent(this, RingingService::class.java).setAction(DUE)) }
                .onFailure { clock.warn("alarm_background") }
        }
        val scheduled = clock.state.nextWall() != null || clock.state.timers.isNotEmpty()
        issues = buildList {
            if (alarmSilent(audio.getStreamVolume(AudioManager.STREAM_ALARM),
                    audio.isStreamMute(AudioManager.STREAM_ALARM))) add(SystemIssue.VOLUME)
            if (!clock.exact) add(SystemIssue.EXACT)
            if (clock.scheduleFailed) add(SystemIssue.SCHEDULE)
            if (!clock.notices.enabled) add(SystemIssue.NOTICES)
            else if (!clock.notices.highPriority) add(SystemIssue.PRIORITY)
            if (scheduled && !clock.notices.fullScreen) add(SystemIssue.FULL)
            if (!clock.notices.liveEnabled) add(SystemIssue.LIVE)
        }
    }

    private fun resolve(issue: SystemIssue) {
        val pkg = "package:$packageName".toUri()
        val intent = when (issue) {
            SystemIssue.VOLUME -> Intent(Settings.ACTION_SOUND_SETTINGS)
            SystemIssue.EXACT -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)
            SystemIssue.NOTICES, SystemIssue.PRIORITY, SystemIssue.LIVE -> {
                if (!getPreferences(MODE_PRIVATE).getBoolean("askedV1", false) &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requireNotices()
                    return
                }
                val enabled = getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
                if (enabled) Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, if (issue == SystemIssue.LIVE) LIVE_CHANNEL else RING_CHANNEL)
                else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            SystemIssue.FULL -> if (android.os.Build.VERSION.SDK_INT >= 34)
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg) else return
            SystemIssue.SCHEDULE -> {
                clock.recover()
                refresh()
                return
            }
        }
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, tr(R.string.check_permissions), Toast.LENGTH_LONG).show()
        }
    }
}
