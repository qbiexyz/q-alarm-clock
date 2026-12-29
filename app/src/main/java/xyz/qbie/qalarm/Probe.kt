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
    val route: String = "",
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

private enum class Output(val zh: String, val en: String) {
    SPEAKER("手機喇叭", "Phone speaker"), EARPIECE("聽筒", "Earpiece"),
    BT("藍牙音訊", "Bluetooth audio"), LE("藍牙 LE 音訊", "Bluetooth LE audio"),
    HEARING("助聽裝置", "Hearing device"), WIRED("有線耳機", "Wired headphones"),
    USB("USB 音訊", "USB audio"), HDMI("HDMI", "HDMI"), NONE("未取得輸出", "No output detected");

    fun name(enUi: Boolean): String = if (enUi) en else zh
}

private fun output(type: Int): Output? = when (type) {
    TYPE_BUILTIN_SPEAKER, TYPE_BUILTIN_SPEAKER_SAFE -> Output.SPEAKER
    TYPE_BUILTIN_EARPIECE -> Output.EARPIECE
    TYPE_BLUETOOTH_A2DP, TYPE_BLUETOOTH_SCO -> Output.BT
    TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER, TYPE_BLE_BROADCAST,
    TYPE_BLE_CENTRAL, TYPE_BLE_CENTRAL_BROADCAST -> Output.LE
    TYPE_HEARING_AID, TYPE_BLE_HEARING_AID -> Output.HEARING
    TYPE_WIRED_HEADSET, TYPE_WIRED_HEADPHONES -> Output.WIRED
    TYPE_USB_HEADSET, TYPE_USB_DEVICE, TYPE_USB_ACCESSORY -> Output.USB
    TYPE_HDMI, TYPE_HDMI_ARC, TYPE_HDMI_EARC -> Output.HDMI
    else -> null
}

internal fun routes(types: List<Int>, en: Boolean = englishUi): String =
    types.map { output(it)?.name(en) ?: if (en) "Other output ($it)" else "其他輸出 ($it)" }
        .distinct().joinToString(if (en) ", " else "、").ifEmpty { Output.NONE.name(en) }

// Only probe-generated output descriptions are localized. Never rewrite user labels.
internal fun localizedRoute(previous: String): String =
    previous.split("、", ", ").mapNotNull { old ->
        Output.entries.firstOrNull { old == it.zh || old == it.en }?.name(englishUi)
    }.joinToString(if (englishUi) ", " else "、").ifEmpty { tr(R.string.test_retry) }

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
