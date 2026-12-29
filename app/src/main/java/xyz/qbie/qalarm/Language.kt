package xyz.qbie.qalarm

import android.app.LocaleManager
import android.content.res.Configuration
import android.content.res.Resources
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// Services, lock screen, Compose and RemoteViews share one set of resources.
// Never hold an Activity or modify the device's global configuration.
private var translations by mutableStateOf<Resources?>(null)
internal var englishUi by mutableStateOf(false)
    private set
internal var is24h by mutableStateOf(true)
    private set

internal fun initDisplay(app: ClockApp) {
    updateDisplay(app)
}

internal fun staleLanguage(requested: String?, currentEnglish: Boolean): Boolean = when (requested) {
    "en" -> !currentEnglish
    "zh" -> currentEnglish
    else -> false
}

internal fun updateDisplay(app: ClockApp): Boolean {
    val manager = app.getSystemService(LocaleManager::class.java)
    val system = manager?.systemLocales
    // After an APK update, the manager can already have the new selection while
    // Application resources still resolve the previous language. Read through a
    // local configuration in that window. Keep the normal Android fallback for
    // system languages outside the supported pair.
    val selected = manager?.applicationLocales?.takeUnless { it.isEmpty } ?: system
    val resources = if (selected != null && staleLanguage(selected[0]?.language,
            app.resources.getBoolean(R.bool.ui_english))) {
        app.createConfigurationContext(Configuration().apply { setLocales(selected) }).resources
    } else app.resources
    translations = resources
    val english = resources.getBoolean(R.bool.ui_english)
    // If the device has no explicit 12/24 preference, use the system locale,
    // even when the user has chosen a different language for Q Dawn.
    val context = if (system == null || system == app.resources.configuration.locales) app
        else app.createConfigurationContext(Configuration().apply { setLocales(system) })
    val full = DateFormat.is24HourFormat(context)
    if (englishUi == english && is24h == full) return false
    englishUi = english
    is24h = full
    return true
}

internal fun tr(@StringRes id: Int, vararg args: Any): String {
    val resources = requireNotNull(translations)
    return if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)
}

internal fun dayCount(count: Int): String =
    requireNotNull(translations).getQuantityString(R.plurals.exception_days, count, count)

internal val uiLocale: Locale get() = if (englishUi) Locale.ENGLISH else Locale.TAIWAN
private val fullClock = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val englishClock = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val taiwanClock = DateTimeFormatter.ofPattern("a h:mm", Locale.TAIWAN)
internal fun timeFormat(full: Boolean, english: Boolean): DateTimeFormatter = when {
    full -> fullClock
    english -> englishClock
    else -> taiwanClock
}
internal val hm: DateTimeFormatter get() = timeFormat(is24h, englishUi)
internal fun meridiem(pm: Boolean): String =
    if (englishUi) (if (pm) "PM" else "AM") else (if (pm) "下午" else "上午")
internal fun inputHour(hour: Int, full: Boolean): Int =
    if (full) hour else (hour + 11) % 12 + 1

internal fun resolveHour(input: Int?, full: Boolean, pm: Boolean): Int? = when {
    input == null -> null
    full -> input.takeIf { it in 0..23 }
    input !in 1..12 -> null
    else -> input % 12 + if (pm) 12 else 0
}

internal fun dayName(index: Int, long: Boolean = false): String =
    if (!englishUi && !long) "一二三四五六日"[index].toString()
    else DayOfWeek.of(index + 1).getDisplayName(if (long) TextStyle.FULL else TextStyle.SHORT, uiLocale)

internal fun shortDay(day: LocalDate): String = if (englishUi)
    day.format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)) else "${day.monthValue}/${day.dayOfMonth}"

internal fun widgetDate(day: LocalDate, full: Boolean): String = when {
    !full -> shortDay(day)
    englishUi -> day.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH))
    else -> day.format(DateTimeFormatter.ofPattern("M月d日　EEEE", Locale.TAIWAN))
}

internal val Signal.quickNap get() = !timer && snoozed && alarm.isBlank()
internal val Signal.displayTitle get() = if (quickNap) tr(R.string.q15_nap)
    else title.ifBlank { tr(if (timer) R.string.timer_tab else R.string.alarm) }
internal fun queueLabel(label: String, size: Int) =
    if (size > 1) tr(R.string.more_queued, label, size - 1) else label

// Stable codes are stored with the alarm state. Keep reading warnings saved by 1.3.
internal fun warningText(code: String): String = when (code) {
    "alarm_background", "背景響鈴受限，請檢查鬧鐘和電池設定" -> tr(R.string.alarm_background)
    "tone_fallback", "自選鈴聲無法讀取，已改用晨響提示音" -> tr(R.string.tone_fallback)
    "playback_error", "播放失敗，請檢查音訊輸出" -> tr(R.string.playback_error)
    "speaker_warning", "上次響鈴未確認手機外放，請執行外放測試" -> tr(R.string.speaker_warning)
    "read_error", "無法讀取設定，請從備份還原" -> tr(R.string.read_error)
    "missed_alarm", "有逾時未響的提醒，請檢查排程" -> tr(R.string.missed_alarm)
    "expired_alarm", "有逾時未處理的提醒，請檢查排程" -> tr(R.string.expired_alarm)
    else -> code
}
