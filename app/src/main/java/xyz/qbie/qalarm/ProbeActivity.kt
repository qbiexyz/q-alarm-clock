package xyz.qbie.qalarm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.core.net.toUri
import androidx.core.content.edit
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ProbeActivity : ComponentActivity() {
    private val session by lazy { AlarmSession(this) }
    private var state by mutableStateOf(TestState())
    private var level by mutableIntStateOf(25)
    private var scheduleWhenGranted = false
    private val askNotifications = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { allowed ->
        if (allowed && scheduleWhenGranted && session.canNotify) session.begin(true, level)
        scheduleWhenGranted = false
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        clock.notices.track(this)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        session.createChannel()
        volumeControlStream = AudioManager.STREAM_ALARM
        level = savedInstanceState?.getInt("level") ?: session.level
        scheduleWhenGranted = savedInstanceState?.getBoolean("auto") == true
        refresh()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                snapshotFlow { clock.state.queue.firstOrNull()?.key }.collect {
                    if (it != null) startActivity(ringScreen())
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    refresh()
                    delay(if (state.running || state.secondsLeft >= 0) 200 else 900)
                }
            }
        }
        setContent {
            TestScreen(
                state = state.copy(level = level),
                onBack = { finish() },
                onNow = { begin(false) },
                onSchedule = { begin(true) },
                onStop = { session.stop(); refresh() },
                onFix = { fix(false) },
                onVolume = { level = it }
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("level", level)
        outState.putBoolean("auto", scheduleWhenGranted)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        session.reconcile()
        refresh()
    }

    private fun refresh() {
        val snapshot = session.snapshot()
        // Ask for notifications only when scheduling. Show a recovery action after denial.
        state = if (snapshot.volume > 0 && session.canSchedule && !session.canNotify &&
            !getPreferences(MODE_PRIVATE).getBoolean("asked", false)
        ) snapshot.copy(issue = "") else snapshot
    }

    private fun begin(delayed: Boolean) {
        refresh()
        if (state.volume == 0 || (delayed && (!session.canSchedule || !session.canNotify))) {
            fix(delayed)
            return
        }
        session.begin(delayed, level)
        refresh()
    }

    private fun fix(delayed: Boolean) {
        val appUri = "package:$packageName".toUri()
        val intent = when {
            state.volume == 0 -> Intent(Settings.ACTION_SOUND_SETTINGS)
            !session.canSchedule -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, appUri)
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                (!getPreferences(MODE_PRIVATE).getBoolean("asked", false) ||
                    shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) -> {
                getPreferences(MODE_PRIVATE).edit { putBoolean("asked", true) }
                scheduleWhenGranted = delayed
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
            else -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        try {
            startActivity(intent)
        } catch (_: RuntimeException) {
            Toast.makeText(this, tr(R.string.probe_permissions), Toast.LENGTH_LONG).show()
        }
    }
}
