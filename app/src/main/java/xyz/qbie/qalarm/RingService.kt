package xyz.qbie.qalarm

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*

class RingService : Service() {
    private val session by lazy { AlarmSession(this) }
    private val audio get() = session.audio
    private val handler = Handler(Looper.getMainLooper())
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ event ->
            if (event < 0 && current != 0L) fail(tr(R.string.focus_lost))
        }, handler)
        .build()
    private var current = 0L
    private var track: AudioTrack? = null
    private var wake: PowerManager.WakeLock? = null
    private var hasFocus = false
    private var warned = false
    private val routeCheck = RouteCheck()
    private val seen = linkedSetOf<String>()
    private var limit = Build.VERSION.SDK_INT < 36
    private var failed = false
    private var strategy = tr(R.string.prefer_speaker)

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra(RUN_ID, 0L) ?: 0L
        if (intent?.action == STOP) {
            if (current == id || current == 0L) stopSelf(startId)
            return START_NOT_STICKY
        }
        session.createChannel()
        if (!session.claim(id)) {
            if (current == 0L) discardForegroundRequest(CHANNEL, PROBE_ID, startId)
            return START_NOT_STICKY
        }
        stopTonePreview()
        current = id
        try {
            startForeground(PROBE_ID, notification(id), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            wake = getSystemService(PowerManager::class.java)!!
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "QAlarm:probe")
                .also { it.acquire(PLAY_MS + 3_000L) }
            handler.postDelayed({ stopSelf() }, PLAY_MS)
            hasFocus = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (hasFocus) play() else fail(tr(R.string.focus_failed))
        } catch (_: RuntimeException) {
            fail(tr(R.string.play_failed))
        }
        return START_NOT_STICKY
    }

    private fun notification(id: Long): Notification {
        val stop = PendingIntent.getService(this, 0, session.command(id, true), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_alarm)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentTitle(tr(R.string.probe_title))
            .setContentText(tr(R.string.stop_after))
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(session.openApp())
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, tr(R.string.stop_test), stop).build())
            .build()
    }

    private fun selectSpeaker(player: AudioTrack) {
        val outputs = session.outputs()
        if (outputs.any { !speaker(it.type) }) limit = true
        val target = outputs.find { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            ?: outputs.find { speaker(it.type) }
        if (target == null || !runCatching { player.setPreferredDevice(target) }.getOrDefault(false)) {
            strategy = tr(R.string.speaker_declined)
        }
    }

    private fun play() {
        val samples = pulse()
        val player = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        track = player
        check(player.write(samples, 0, samples.size) == samples.size)
        // Finite loops also bound playback if service teardown is delayed.
        check(player.setLoopPoints(0, samples.size, 7) == AudioTrack.SUCCESS)
        selectSpeaker(player)
        volume(player, false)
        player.addOnRoutingChangedListener({ if (track === player) inspect() }, handler)
        player.play()
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (track !== player) return
                inspect()
                handler.postDelayed(this, 250)
            }
        }, 150)
    }

    private fun volume(player: AudioTrack, speakerOnly: Boolean) {
        val percent = session.level.coerceAtMost(if (speakerOnly) 100 else 25)
        check(player.setVolume(percent / 100f) == AudioTrack.SUCCESS)
    }

    private fun inspect() {
        if (failed) return
        val player = track ?: return
        try {
            val devices = if (Build.VERSION.SDK_INT >= 36) player.routedDevices
                else listOfNotNull(player.routedDevice)
            val types = devices.map { it.type }
            val includesSpeaker = types.any(::speaker)
            // On older Android the single-device API cannot rule out a second output.
            if (types.any { !speaker(it) } || (!limit && session.outputs().any { !speaker(it.type) })) {
                limit = true
            }
            val onlySpeaker = !limit && includesSpeaker
            volume(player, onlySpeaker)
            Live.sampled = true
            Live.route = routes(types)
            if (types.isNotEmpty()) seen.add(Live.route)
            val action = routeCheck.observe(SystemClock.elapsedRealtime(), types)
            when (action) {
                ActionStep.RETRY -> {
                    strategy = tr(R.string.retry_speaker)
                    selectSpeaker(player)
                }
                ActionStep.DEFAULT -> {
                    strategy = if (player.setPreferredDevice(null)) tr(R.string.default_route) else tr(R.string.route_reset_failed)
                }
                ActionStep.WARN -> warn()
                ActionStep.OBSERVE -> Unit
            }
            val report = when {
                audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0 -> tr(R.string.alarm_muted)
                includesSpeaker -> strategy
                action == ActionStep.WARN -> tr(R.string.unconfirmed)
                else -> tr(R.string.confirming)
            }
            val cap = if (!onlySpeaker && session.level > 25) " · " + tr(R.string.limit_volume) else ""
            val history = if (seen.size > 1 || warned && includesSpeaker) {
                " · " + tr(R.string.route_changed)
            } else ""
            Live.detail = "$report$cap$history"
        } catch (_: RuntimeException) {
            fail(tr(R.string.route_failed))
        }
    }

    private fun warn() {
        if (warned) return
        warned = true
        runCatching {
            getSystemService(VibratorManager::class.java)?.defaultVibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 250, 160, 250), -1),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
            )
        }
    }

    private fun fail(message: String) {
        if (failed) return
        failed = true
        Live.detail = message
        if (!Live.sampled) Live.route = tr(R.string.unavailable_output)
        warn()
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        val player = track
        track = null
        player?.release()
        if (hasFocus) audio.abandonAudioFocusRequest(focus)
        wake?.let { if (it.isHeld) it.release() }
        if (current != 0L) {
            if (!Live.sampled) session.finish(tr(R.string.unavailable_output), tr(R.string.test_stopped))
            else {
                val prior = seen.filterNot { it == Live.route }
                val summary = if (prior.isEmpty()) "" else " · " + tr(R.string.prior_output, prior.joinToString(" / "))
                session.finish(Live.route, Live.detail + summary)
            }
        }
        current = 0L
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
