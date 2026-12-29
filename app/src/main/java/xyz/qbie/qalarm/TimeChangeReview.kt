package xyz.qbie.qalarm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime

@Composable
internal fun QuickEdit(store: ClockStore, alarm: Alarm, close: () -> Unit, requireNotices: () -> Unit) {
    val data = store.state
    val slot = remember { data.slots.firstOrNull { it.alarm == alarm.id } }
    val original = remember { alarm }
    var review by remember { mutableStateOf<TimeChange?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun save(change: TimeChange, together: Boolean) {
        val edited = change.edited
        val message = change.newSlot?.let { tr(R.string.q15_set_at, whenText(it.at)) } ?: tr(R.string.q15_saved)
        store.action(message) { current, wall ->
            if (current.book.alarm(alarm.id) != original || current.slots.firstOrNull { it.alarm == alarm.id } != slot ||
                change.newSlot?.at?.let { it <= wall } == true ||
                change.early.any { it.at <= wall }) null
            else current.updated(change.applyTo(current.book, together), wall)
        }
        close()
        if (edited.enabled) requireNotices()
    }
    AlarmDial(alarm, data.book.group(alarm.group), data.skipped, close, quick = true, slot = slot) { minute, alternate ->
        val now = ZonedDateTime.now()
        val once = alternate && alarm.enabled && slot != null
        val edited = when {
            once -> alarm.moveOnce(requireNotNull(slot), minute, now)
            alternate -> alarm.withTime(minute, now).rearmed(now)
            else -> alarm.withTime(minute, now)
        }
        if (edited == null) context.message(tr(R.string.restore_error))
        else if (edited == alarm) close()
        else {
            val change = data.timeChange(edited, once, now)
            when {
                once && (change.newSlot == null || change.newSlot.day != slot.day) -> context.message(tr(R.string.q15_due))
                change.early.isEmpty() -> save(change, false)
                else -> review = change
            }
        }
    }
    review?.let { change -> ChangeReview(change, { review = null }) { save(change, it) } }
}

@Composable
internal fun ChangeReview(change: TimeChange, close: () -> Unit, save: (Boolean) -> Unit) {
    var together by remember(change) { mutableStateOf(false) }
    val at = requireNotNull(change.newSlot).at
    AlertDialog(onDismissRequest = close, title = { Text(tr(R.string.q15_review)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val from = change.early.first().at
            Text(tr(R.string.q15_early, ringTimes(change.early.map { it.at }, from), ringTimes(listOf(at), from)))
            if (change.moved.isNotEmpty()) {
                ToggleRow(tr(R.string.q15_shift), together) { together = it }
                Text(tr(R.string.q15_moved, ringTimes(change.moved.map { it.second.at }, at)),
                    color = if (together) dawn.primary else dawn.onSurfaceVariant)
                if (together && change.collisions.isNotEmpty()) {
                    Text(tr(R.string.q15_collision, ringTimes(change.collisions.map { it.at }, at)), color = dawn.primary)
                }
            }
        }
    }, confirmButton = { Button({ save(together) }) { Text(tr(R.string.save)) } },
        dismissButton = { TextButton(close) { Text(tr(R.string.cancel)) } })
}
