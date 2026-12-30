package xyz.qbie.qalarm

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager

class RingingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val vibrator by lazy { getSystemService(VibratorManager::class.java)?.defaultVibrator }
    private var wake: PowerManager.WakeLock? = null
    private var player: AlarmSound? = null
    private var routeObserver: RingHistory? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val key = intent?.getStringExtra(SIGNAL_KEY)
        val action = Answer.entries.find { it.name == intent?.action }
        val previous = clock.state.queue.firstOrNull()?.takeIf { it.key == clock.audible }
        clock.deliver(key, action)
        val data = clock.state
        val head = data.queue.firstOrNull()
        previous?.answerEntry(key, action, intent?.getStringExtra(STOP_METHOD), head, data.savedWall)
            ?.let { recordAnswer(it) }
        if (head == null) {
            silence()
            if (intent?.action == DUE) {
                discardForegroundRequest(RING_CHANNEL, RING_ID, startId)
            } else {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
            return START_NOT_STICKY
        }
        stopTonePreview()
        val notice = clock.notices.ringing(head, data.queue.size, data.book.snooze)
        startForeground(RING_ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (clock.audible == head.key) return START_STICKY
        if (Live.id != 0L) {
            Live.detail = tr(R.string.probe_suspended)
            stopService(Intent(this, RingService::class.java))
        }
        silence()
        clock.audible = head.key
        wake = getSystemService(PowerManager::class.java)!!
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "QAlarm:ring")
            .also { it.acquire(10 * MINUTE + 5_000) }
        handler.postDelayed({
            if (clock.audible == head.key) startService(reply(head.key, Answer.TIMEOUT))
        }, 10 * MINUTE)
        if (head.vibrate) runCatching {
            vibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 350, 180, 350, 1250), 0),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
            )
        }
        player = AlarmSound(applicationContext, head, data.book.fade).also { it.play() }
        if (!head.timer) routeObserver = RingHistory(applicationContext, head)
        return START_STICKY
    }

    private fun silence() {
        handler.removeCallbacksAndMessages(null)
        routeObserver?.close()
        routeObserver = null
        player?.close()
        player = null
        vibrator?.cancel()
        wake?.let { if (it.isHeld) it.release() }
        wake = null
        clock.audible = ""
    }

    override fun onDestroy() {
        silence()
        super.onDestroy()
    }
}
