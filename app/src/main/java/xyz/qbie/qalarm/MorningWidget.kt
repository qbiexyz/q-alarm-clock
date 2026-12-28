package xyz.qbie.qalarm

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import java.time.LocalDate

internal fun whenText(time: Long, today: LocalDate = LocalDate.now()): String {
    val value = time.atZoneOf()
    val day = value.toLocalDate()
    val prefix = when (day) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        else -> "${day.monthValue}/${day.dayOfMonth}"
    }
    return "$prefix ${value.format(hm)}"
}

class MorningWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, context.clock.state, ids)
    }

    companion object {
        internal fun render(context: Context, data: ClockData, ids: IntArray? = null) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val targets = ids ?: manager.getAppWidgetIds(ComponentName(context, MorningWidget::class.java))
            if (targets.isEmpty()) return
            val views = RemoteViews(context.packageName, R.layout.morning_widget)
            views.setOnClickPendingIntent(R.id.widget, context.openClock(0))
            // Launcher may reapply RemoteViews to a recycled layout. Always
            // overwrite the previous value, even when the last alarm was disabled.
            val next = data.nextWall()?.let {
                val time = it.atZoneOf()
                "鬧鐘  ${time.monthValue}/${time.dayOfMonth}  ${time.format(hm)}"
            }
                ?: context.getString(R.string.widget_next)
            views.setTextViewText(R.id.next, next)
            manager.updateAppWidget(targets, views)
        }
    }
}
