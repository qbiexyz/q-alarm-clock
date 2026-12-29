package xyz.qbie.qalarm

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private const val SAMPLE_LIMIT_MS = 5_000L

internal data class AlarmLevel(val volume: Int, val max: Int, val muted: Boolean)

@Composable
internal fun currentAlarmLevel(): AlarmLevel {
    val context = LocalContext.current
    val audio = remember(context) { requireNotNull(context.getSystemService(AudioManager::class.java)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun read(): AlarmLevel {
        val stream = AudioManager.STREAM_ALARM
        val level = audio.getStreamVolume(stream)
        return AlarmLevel(level, audio.getStreamMaxVolume(stream), alarmSilent(level, audio.isStreamMute(stream)))
    }
    var level by remember(audio) { mutableStateOf(read()) }
    LaunchedEffect(audio, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                level = read()
                delay(1_200)
            }
        }
    }
    return level
}

// A due alarm can already be in transit to its service when the user taps Play.
internal fun ClockData.canPreviewTone(wall: Long, elapsed: Long, audible: Boolean, testing: Boolean): Boolean =
    !audible && !testing && queue.isEmpty() &&
        (nextWall()?.let { it > wall } != false) && (nextTimer()?.let { it > elapsed } != false)

// All starts, service handoffs, callbacks and releases run on the main looper.
// Keep only the active player. No Activity or editor state enters the services.
private var activePreview: Preview? = null

internal fun stopTonePreview() {
    activePreview?.stop()
}

private class Preview : AlarmSound.PreviewListener {
    private val handler = Handler(Looper.getMainLooper())
    private var sound: AlarmSound? = null
    var playing by mutableStateOf(false)
        private set
    var route by mutableStateOf("")
        private set
    var notice by mutableIntStateOf(0)
        private set

    fun play(app: Context, store: ClockStore, tone: Tone) {
        route = ""
        notice = 0
        if (!store.state.canPreviewTone(System.currentTimeMillis(), SystemClock.elapsedRealtime(),
                store.audible.isNotEmpty(), Live.id != 0L)) {
            notice = R.string.preview_busy
            return
        }
        stopTonePreview()
        activePreview = this
        playing = true
        // Include loading time, even if the selected document provider is slow.
        handler.postDelayed({ stop() }, SAMPLE_LIMIT_MS)
        try {
            val player = AlarmSound(app, tone, this)
            sound = player
            player.play()
        } catch (_: RuntimeException) {
            failed(R.string.playback_error)
        }
    }

    override fun output(route: String) {
        this.route = route
    }

    override fun fallback() {
        notice = R.string.tone_fallback
    }

    override fun failed(message: Int) {
        notice = message
        stop()
    }

    fun stop() {
        if (activePreview !== this) return
        activePreview = null
        playing = false
        handler.removeCallbacksAndMessages(null)
        sound?.close()
        sound = null
    }
}

@Composable
internal fun TonePreview(store: ClockStore, alarm: Alarm) {
    val app = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val level = currentAlarmLevel()
    val tone = store.state.book.toneFor(alarm)
    val preview = remember(alarm.id, tone) { Preview() }
    DisposableEffect(lifecycle, preview) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) preview.stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            preview.stop()
        }
    }
    val playing = preview.playing
    val color = if (playing) dawn.primary else dawn.onSurface
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
        when {
            preview.playing -> preview.stop()
            level.muted -> app.message(tr(R.string.alarm_muted))
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) -> preview.play(app, store, tone)
        }
    }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null,
            tint = dawn.primary, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(if (playing) R.string.preview_stop else R.string.preview_alarm),
                    Modifier.weight(1f), fontSize = 16.sp, color = color)
                if (!playing) Text(tr(R.string.seconds_count, SAMPLE_LIMIT_MS / 1_000),
                    fontSize = 13.sp, color = dawn.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (tone.uri.isBlank()) tr(R.string.default_chime) else tone.name,
                    Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                    color = dawn.onSurfaceVariant)
                Text(if (level.muted) tr(R.string.muted) else tr(R.string.preview_volume, level.volume, level.max),
                    fontSize = 13.sp, color = if (level.muted) dawn.error else dawn.onSurfaceVariant)
            }
            if (playing || preview.route.isNotBlank()) Text(
                when {
                    preview.route.isEmpty() -> tr(R.string.detecting)
                    playing -> preview.route
                    else -> tr(R.string.preview_last_output, preview.route)
                }, fontSize = 13.sp, color = if (playing) dawn.primary else dawn.onSurfaceVariant)
            if (preview.notice != 0) Text(tr(preview.notice), color = dawn.error, fontSize = 13.sp)
        }
    }
}
