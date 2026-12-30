package xyz.qbie.qalarm

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.Instant
import java.time.LocalDate

internal fun dayCaption(time: Long, today: LocalDate = LocalDate.now()): String {
    val day = time.atZoneOf().toLocalDate()
    return when (day) {
        today -> tr(R.string.today)
        today.plusDays(1) -> tr(R.string.tomorrow)
        else -> shortDay(day)
    }
}

internal fun whenText(time: Long, today: LocalDate = LocalDate.now()): String =
    "${dayCaption(time, today)} ${time.atZoneOf().format(hm)}"

internal val Sky.icon: Int get() = when (this) {
    Sky.SUN -> R.drawable.w_sun
    Sky.MOON -> R.drawable.w_moon
    Sky.PARTLY -> R.drawable.w_partly
    Sky.CLOUD, Sky.UNKNOWN -> R.drawable.w_cloud
    Sky.FOG -> R.drawable.w_fog
    Sky.RAIN -> R.drawable.w_rain
    Sky.SNOW -> R.drawable.w_snow
    Sky.STORM -> R.drawable.w_storm
}

// Hosts report usable dp, not cell counts. Give the clock priority on short
// rows, then add the date, location, rain chance and optional alarm as space permits.
internal class WidgetSize(val width: Int, val height: Int) {
    val weather = width >= 90 && height >= 56
    val date = height >= 105 && width >= 110
    val fullDate = width >= 205
    val place = width >= 195
    val rain = width >= 245
    val alarm = width >= 150 && height >= 126
    val small = width < 245 || height < 115
    val bodyHeight = minOf(height, (width * 0.74f).toInt().coerceIn(140, 240))
}

// Only the visible alarm title belongs on the home screen, never its note.
internal data class WidgetAlarm(val time: String, val title: String, val adjustment: String?) {
    fun line(size: WidgetSize, genericTitle: String): String? = when {
        !size.alarm -> null
        adjustment == null -> "$time · ${if (size.place) title else genericTitle}"
        !size.place -> "$time · $adjustment"
        else -> "$time · $adjustment · $title"
    }
}

internal enum class WidgetForecast { CURRENT, UPDATING, FAILED, STALE, NO_TODAY, EMPTY }

// The small weather row cannot show both an old reading and an explanation.
// A successful, same-day reading is the only state that exposes measurements.
internal fun widgetForecast(data: Forecast?, now: Long, loading: Boolean, failed: Boolean): WidgetForecast {
    val hasToday = data?.today(now) != null
    return when {
        hasToday && !failed && !data.stale(now) -> WidgetForecast.CURRENT
        loading -> WidgetForecast.UPDATING
        failed -> WidgetForecast.FAILED
        data == null -> WidgetForecast.EMPTY
        !hasToday -> WidgetForecast.NO_TODAY
        else -> WidgetForecast.STALE
    }
}

class MorningWidget : AppWidgetProvider() {
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        render(context, context.clock.state, intArrayOf(id), options)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, context.clock.state, ids)
        if (context.unlocked()) context.weather.schedule()
    }

    override fun onDisabled(context: Context) {
        if (context.unlocked()) context.weather.cancelJob()
    }

    companion object {
        internal fun render(context: Context, data: ClockData, ids: IntArray? = null, options: Bundle? = null) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val targets = ids ?: manager.getAppWidgetIds(ComponentName(context, MorningWidget::class.java))
            if (targets.isEmpty()) return
            // All launcher sizes share the same occurrence and adjustment lookup.
            val next = if (context.unlocked() && context.weather.showAlarm) {
                data.nextAlarm()?.let {
                    val adjusted = data.hasUpcomingChanges(System.currentTimeMillis())
                    WidgetAlarm(whenText(it.at), it.displayTitle, if (adjusted) tr(R.string.weather16_adjusted) else null)
                }
            } else null
            for (id in targets) {
                val bounds = options ?: manager.getAppWidgetOptions(id)
                fun view(width: Int, height: Int) = layout(context, next,
                    WidgetSize(width.takeIf { it > 0 } ?: 300, height.takeIf { it > 0 } ?: 150))
                val sizes = bounds.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                    .orEmpty().filter { it.width > 0 && it.height > 0 }.distinct()
                val views = when (sizes.size) {
                    1 -> view(sizes.first().width.toInt(), sizes.first().height.toInt())
                    in 2..16 -> RemoteViews(sizes.associateWith { view(it.width.toInt(), it.height.toInt()) })
                    else -> {
                        // Some launchers only supply the older portrait/landscape bounds.
                        val portrait = view(bounds.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
                            bounds.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
                        val landscape = view(bounds.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH),
                            bounds.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
                        RemoteViews(landscape, portrait)
                    }
                }
                manager.updateAppWidget(id, views)
            }
        }

        private fun layout(context: Context, alarm: WidgetAlarm?, size: WidgetSize): RemoteViews {
            val weather = if (context.unlocked()) context.weather else null
            val now = Instant.now().epochSecond
            val cached = weather?.forecast
            val status = widgetForecast(cached, now, weather?.loading == true, weather?.failed == true)
            val forecast = cached?.takeIf { status == WidgetForecast.CURRENT }
            val rain = forecast?.today(now)?.rain?.takeIf { size.rain }
            val sky = forecast?.let { sky(it.code, it.daylight) }
            val next = alarm?.line(size, tr(R.string.alarm))
            val label = when {
                weather == null -> tr(R.string.unlock_weather)
                weather.selected.isBlank() -> tr(if (size.place) R.string.widget_weather else R.string.set_up)
                forecast != null -> weather.widgetPlace(forecast)
                status == WidgetForecast.UPDATING -> tr(R.string.updating)
                status == WidgetForecast.FAILED -> when {
                    size.width >= 260 -> tr(R.string.weather15_retry) + " · " + tr(R.string.tap_refresh)
                    size.width >= 130 -> tr(R.string.weather15_retry)
                    else -> tr(R.string.weather15_retry_short)
                }
                status == WidgetForecast.NO_TODAY -> when {
                    size.place -> tr(R.string.weather15_no_today)
                    size.width >= 130 -> tr(R.string.weather15_no_forecast)
                    else -> tr(R.string.refresh)
                }
                status == WidgetForecast.STALE && cached != null -> if (size.place)
                    tr(R.string.stale) + " · " + tr(R.string.updated_at, cached.updatedAt()) else tr(R.string.stale)
                else -> tr(if (size.place) R.string.tap_refresh else R.string.refresh)
            }
            val views = RemoteViews(context.packageName, R.layout.morning_widget)
            // Let TextClock handle noon, midnight and minute ticks. Keep the
            // period visible without giving it the same weight as the digits.
            val pattern = android.text.SpannableString(tr(R.string.widget_time_12))
            val marker = pattern.indexOf('a')
            if (marker >= 0) {
                pattern.setSpan(android.text.style.RelativeSizeSpan(0.42f), marker, marker + 1,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                views.setCharSequence(R.id.widget_clock, "setFormat12Hour", pattern)
            }
            val clock = context.openClock(0)
            val details = context.openClock(WEATHER_PAGE)
            views.setOnClickPendingIntent(R.id.widget, clock)
            views.setOnClickPendingIntent(R.id.next, clock)
            views.setOnClickPendingIntent(R.id.weather_area, details)

            // Reset all optional fields when the launcher reuses an existing view.
            fun visible(id: Int, show: Boolean) = views.setViewVisibility(id, if (show) View.VISIBLE else View.GONE)
            // Keep rows together on tall grids without adding another layout.
            val density = context.resources.displayMetrics.density
            val horizontal = ((if (size.width < 195) 9 else 4) * density).toInt()
            val vertical = ((size.height - size.bodyHeight) * density / 2).toInt()
            views.setViewPadding(R.id.widget, horizontal, vertical, horizontal, vertical)
            visible(R.id.widget_day, size.date)
            visible(R.id.watermark, size.date)
            // The drawable itself is capped at 40%. Keep the clock and weather fully opaque.
            views.setInt(R.id.watermark, "setImageAlpha", when (weather?.sunriseLevel) {
                0 -> 108
                2 -> 255
                else -> 154
            })
            visible(R.id.weather_area, size.weather)
            val showIcon = forecast != null || weather?.selected?.isBlank() == true
            visible(R.id.weather_icon, showIcon)
            visible(R.id.weather_label, forecast == null || size.place)
            views.setViewLayoutMargin(R.id.weather_label, RemoteViews.MARGIN_START, if (showIcon) 8f else 0f,
                TypedValue.COMPLEX_UNIT_DIP)
            views.setImageViewResource(R.id.weather_icon, sky?.icon ?: R.drawable.w_partly)
            views.setContentDescription(R.id.weather_icon, sky?.title)
            views.setTextViewText(R.id.weather_temp, forecast?.let {
                weather.temperature(it.temp, it.tempF).removeSuffix("°") + weather.unit
            }.orEmpty())
            visible(R.id.weather_temp, forecast != null)
            visible(R.id.weather_drop, rain != null)
            visible(R.id.weather_rain, rain != null)
            views.setTextViewText(R.id.weather_rain, rain?.let { "$it%" }.orEmpty())
            views.setContentDescription(R.id.weather_rain, rain?.let { tr(R.string.rain_chance, it) })
            views.setTextViewText(R.id.next, next.orEmpty())
            visible(R.id.next, next != null)
            val today = LocalDate.now()
            views.setTextViewText(R.id.widget_day, widgetDate(today, size.fullDate))
            val reserved = when {
                rain != null -> 183
                forecast != null -> 103
                showIcon -> 48
                else -> 18
            }
            val maxLabel = (size.width - reserved).coerceAtLeast(36)
            val paint = android.text.TextPaint().apply {
                textSize = (if (size.small) 13 else 16) * density *
                    context.resources.configuration.fontScale.coerceIn(1f, 1.18f)
            }
            views.setTextViewText(R.id.weather_label, android.text.TextUtils.ellipsize(
                label, paint, maxLabel * density, android.text.TextUtils.TruncateAt.END))
            // A launcher cell stays the same size even with enlarged system fonts.
            // Limit single-line labels while allowing the main clock to auto-size.
            val scale = context.resources.configuration.fontScale.coerceIn(1f, 1.18f)
            fun textSize(id: Int, dp: Int) =
                views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, dp * scale)
            textSize(R.id.widget_day, if (size.small) 14 else 16)
            textSize(R.id.weather_temp, if (size.small) 15 else 18)
            textSize(R.id.weather_label, if (size.small) 13 else 16)
            textSize(R.id.weather_rain, 16)
            textSize(R.id.next, if (size.small) 10 else 12)
            val ink = if (weather?.dark == true) Color.rgb(17, 29, 49) else Color.WHITE
            for (id in intArrayOf(R.id.widget_day, R.id.widget_clock, R.id.weather_temp, R.id.weather_label,
                R.id.weather_rain, R.id.next)) views.setTextColor(id, ink)
            return views
        }
    }
}
