package xyz.qbie.qalarm

import android.media.AudioDeviceInfo.*
import kotlin.math.PI
import kotlin.math.sin

internal const val WINDOW_MS = 60_000L
internal const val PLAY_MS = 15_000L
internal const val SAMPLE_RATE = 24_000
internal const val LATE_LIMIT = 30_000L

internal data class TestState(
    val running: Boolean = false,
    val secondsLeft: Int = -1,
    val connected: String = "",
    val route: String = "尚未測試",
    val detail: String = "",
    val issue: String = "",
    val volume: Int = 0,
    val volumeMax: Int = 1,
    val level: Int = 25,
)

internal fun secondsLeft(due: Long, now: Long): Int =
    if (due == 0L) -1 else ((due - now).coerceAtLeast(0L) + 999).div(1000).toInt()

internal fun withinWindow(due: Long, now: Long): Boolean =
    due > 0 && (now - due) in -WINDOW_MS..LATE_LIMIT

internal fun speaker(type: Int) = type == TYPE_BUILTIN_SPEAKER || type == TYPE_BUILTIN_SPEAKER_SAFE

internal fun label(type: Int): String = when (type) {
    TYPE_BUILTIN_SPEAKER, TYPE_BUILTIN_SPEAKER_SAFE -> "手機喇叭"
    TYPE_BUILTIN_EARPIECE -> "聽筒"
    TYPE_BLUETOOTH_A2DP, TYPE_BLUETOOTH_SCO -> "藍牙音訊"
    TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER, TYPE_BLE_BROADCAST,
    TYPE_BLE_CENTRAL, TYPE_BLE_CENTRAL_BROADCAST -> "藍牙 LE 音訊"
    TYPE_HEARING_AID, TYPE_BLE_HEARING_AID -> "助聽裝置"
    TYPE_WIRED_HEADSET, TYPE_WIRED_HEADPHONES -> "有線耳機"
    TYPE_USB_HEADSET, TYPE_USB_DEVICE, TYPE_USB_ACCESSORY -> "USB 音訊"
    TYPE_HDMI, TYPE_HDMI_ARC, TYPE_HDMI_EARC -> "HDMI"
    else -> "其他輸出 ($type)"
}

internal fun routes(types: List<Int>) =
    types.map(::label).distinct().joinToString("、").ifEmpty { "未取得輸出" }

internal enum class ActionStep { OBSERVE, RETRY, DEFAULT, WARN }

// The device list is meaningful only during playback. Allow Bluetooth time to settle,
// then retry once and give the system alarm policy a chance before reporting failure.
internal class RouteCheck {
    private var missingSince: Long? = null
    private var attempts = 0

    fun observe(now: Long, devices: List<Int>): ActionStep {
        if (devices.any(::speaker)) {
            missingSince = null
            return ActionStep.OBSERVE
        }
        val since = missingSince ?: now.also { missingSince = it }
        if (now - since < 1_000L) return ActionStep.OBSERVE
        if (attempts >= 2) return ActionStep.WARN
        missingSince = now
        return if (++attempts == 1) ActionStep.RETRY else ActionStep.DEFAULT
    }
}

// Short non-musical double beep, with a rounded envelope to avoid clicks at loop boundaries.
internal fun pulse(): ShortArray = ShortArray(SAMPLE_RATE * 2) { i ->
    val t = i.toDouble() / SAMPLE_RATE
    val x = if (t < .5) t else t - .5
    val envelope = minOf(x / .045, (.36 - x) / .115).coerceIn(0.0, 1.0)
    (sin(2 * PI * 740 * x) * 24_000 * envelope).toInt().toShort()
}
