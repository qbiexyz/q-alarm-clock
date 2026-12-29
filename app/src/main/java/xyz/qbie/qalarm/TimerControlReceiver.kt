package xyz.qbie.qalarm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings

private const val CONTROL = "xyz.qbie.qalarm.TIMER_CONTROL"

internal fun Context.timerAction(timer: TimerItem, boot: Int, action: TimerAction): PendingIntent {
    // Extras alone do not distinguish PendingIntents. Include each state in
    // the immutable identity, with no user label or other private content.
    val uri = Uri.Builder().scheme("qalarm").authority("timer")
        .appendPath(timer.id).appendPath(timer.revision.toString())
        .appendPath(boot.toString()).appendPath(action.name).build()
    val command = Intent(this, TimerControlReceiver::class.java).setAction(CONTROL).setData(uri)
    return PendingIntent.getBroadcast(this, 0, command, PendingIntent.FLAG_IMMUTABLE)
}

class TimerControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.data ?: return
        if (intent.action != CONTROL || uri.scheme != "qalarm" || uri.authority != "timer") return
        val (id, revision, boot, verb) = uri.pathSegments.takeIf { it.size == 4 } ?: return
        val command = TimerCommand(id, revision.toLongOrNull() ?: return, boot.toIntOrNull() ?: return,
            TimerAction.entries.firstOrNull { it.name == verb } ?: return)
        val store = context.clock
        val current = store.state
        val now = SystemClock.elapsedRealtime()
        if (current.boot != command.boot || now < current.savedElapsed) return
        val activeBoot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        val revised = command.applyTo(current.timers, activeBoot, now, store.exact && !store.scheduleFailed)
        if (revised !== current.timers) store.changeTimers(current.timers, revised)
    }
}
