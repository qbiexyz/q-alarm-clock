package xyz.qbie.qalarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.net.toUri
import kotlinx.coroutines.*

internal fun Context.readableTone(tone: Tone): Boolean = tone.uri.isBlank() ||
    runCatching { contentResolver.persistedUriPermissions.any {
        it.isReadPermission && it.uri.toString() == tone.uri
    } }.getOrDefault(false)

// Both players follow STREAM_ALARM. Never change system volume, disconnect a
// headset, enter communication mode, or change the route of other applications.
internal class AlarmSound(
    private val app: Context,
    private val signal: Signal,
    private val fade: Int,
) {
    private val audio = requireNotNull(app.getSystemService(AudioManager::class.java))
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private var checkRoute = RouteCheck()
    private var track: AudioTrack? = null
    private var media: MediaPlayer? = null
    private var started = 0L
    private var focusHeld = false
    private var fallback = false
    private var closed = false
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ event ->
            if (!closed && event == AudioManager.AUDIOFOCUS_LOSS) {
                focusHeld = false
                handler.postDelayed({ requestFocus() }, 2_000)
            }
        }, handler).build()

    fun play() {
        requestFocus()
        val tone = signal.tone
        when {
            tone.uri.isEmpty() -> builtIn()
            !app.readableTone(tone) -> builtIn(missing = true)
            else -> open(tone)
        }
    }

    private fun requestFocus() {
        if (closed || focusHeld) return
        focusHeld = runCatching {
            audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
        if (!focusHeld) handler.postDelayed({ requestFocus() }, 2_000)
    }

    private fun open(tone: Tone) {
        // A slow or unavailable document provider must not leave the alarm silent.
        handler.postDelayed({ if (started == 0L) builtIn(missing = true) }, 3_500)
        scope.launch(Dispatchers.IO) {
            try {
                requireNotNull(app.contentResolver.openAssetFileDescriptor(tone.uri.toUri(), "r")).use { fd ->
                    withContext(Dispatchers.Main.immediate) {
                        if (closed || fallback) return@withContext
                        val player = MediaPlayer()
                        media = player
                        player.setAudioAttributes(attributes)
                        player.setDataSource(fd)
                        player.isLooping = true
                        player.setOnErrorListener { p, _, _ ->
                            if (media === p) builtIn(missing = true)
                            true
                        }
                        player.setOnPreparedListener { p ->
                            if (p === media && !closed) {
                                runCatching { begin(p) { p.start() } }.onFailure { builtIn(missing = true) }
                            }
                        }
                        player.prepareAsync()
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main.immediate) { builtIn(missing = true) }
            }
        }
    }

    private fun builtIn(missing: Boolean = false) {
        if (closed || fallback) return
        fallback = true
        val old = media
        media = null
        old?.release()
        if (missing) app.clock.warn("tone_fallback")
        runCatching {
            val samples = pulse()
            val player = AudioTrack.Builder().setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2).build()
            track = player
            check(player.write(samples, 0, samples.size) == samples.size)
            check(player.setLoopPoints(0, samples.size, -1) == AudioTrack.SUCCESS)
            begin(player) { player.play() }
        }.onFailure { app.clock.warn("playback_error") }
    }

    private fun selectSpeaker(player: AudioRouting) {
        if (signal.timer) return
        val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val target = outputs.find { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            ?: outputs.find { speaker(it.type) }
        if (target != null) runCatching { player.setPreferredDevice(target) }
    }

    private fun begin(player: AudioRouting, start: () -> Unit) {
        checkRoute = RouteCheck()
        selectSpeaker(player)
        started = SystemClock.elapsedRealtime()
        gain(started)
        player.addOnRoutingChangedListener({ if (active(player)) inspect(player) }, handler)
        start()
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (!active(player)) return
                inspect(player)
                handler.postDelayed(this, 250)
            }
        }, 150)
    }

    private fun active(player: AudioRouting) = !closed && (media === player || track === player)

    // Unity gain is the user's current system alarm level, even after changing
    // it during a ring. Optional fade affects only this occurrence.
    private fun gain(now: Long) {
        val value = alarmGain(now - started, if (signal.timer) 0 else fade)
        track?.setVolume(value)
        media?.setVolume(value, value)
    }

    private fun inspect(player: AudioRouting) {
        val now = SystemClock.elapsedRealtime()
        runCatching { gain(now) }
        if (signal.timer) {
            app.clock.output = tr(R.string.system_output)
            return
        }
        val types = runCatching {
            if (Build.VERSION.SDK_INT >= 36) player.routedDevices.map { it.type }
            else listOfNotNull(player.routedDevice?.type)
        }.getOrDefault(emptyList())
        app.clock.output = routes(types)
        when (checkRoute.observe(now, types)) {
            ActionStep.RETRY -> selectSpeaker(player)
            ActionStep.DEFAULT -> runCatching { player.setPreferredDevice(null) }
            ActionStep.WARN -> app.clock.warn("speaker_warning")
            ActionStep.OBSERVE -> Unit
        }
    }

    fun close() {
        closed = true
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        media?.release()
        track?.release()
        if (focusHeld) audio.abandonAudioFocusRequest(focus)
        app.clock.output = ""
    }
}

internal fun alarmGain(elapsed: Long, fadeSeconds: Int): Float =
    if (fadeSeconds <= 0) 1f else 0.1f + 0.9f * (elapsed / (fadeSeconds * 1_000f)).coerceIn(0f, 1f)
