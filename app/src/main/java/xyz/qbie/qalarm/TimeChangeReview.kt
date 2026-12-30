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
internal fun QuickEdit(store: ClockStore, alarm: Alarm, close: () -> Unit, requireNotices: () -> Unit,
    selected: Slot? = null, fromCard: Boolean = false) {
    val data = store.state
    val slot = remember { selected ?: data.slots.firstOrNull { it.alarm == alarm.id } }
    val original = remember { alarm }
    val group = data.book.group(alarm.group)
    val changed = slot != null && (alarm.rules.offset(slot.day) != null || group?.rules?.offset(slot.day - alarm.carry) != null)
    var review by remember { mutableStateOf<TimeChange?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun save(change: TimeChange, together: Boolean) {
        val edited = change.edited
        val message = change.newSlot?.let { tr(R.string.q15_set_at, whenText(it.at)) } ?: tr(R.string.q15_saved)
        store.action(message) { current, wall ->
            if (current.book.alarm(alarm.id) != original || (selected == null && current.slots.firstOrNull { it.alarm == alarm.id } != slot) ||
                (selected != null && (current.skipDate(selected, wall) == null || current.book != data.book)) ||
                change.newSlot?.at?.let { it <= wall } == true ||
                change.early.any { it.at <= wall }) null
            else current.updated(change.applyTo(current.book, together), wall)
        }
        close()
        if (edited.enabled) requireNotices()
    }
    AlarmDial(alarm, group, data.skipped, close, quick = true, slot = slot,
        startOnce = fromCard && changed, onlyOnce = selected != null,
        skipOnce = slot?.let { s -> {
            close()
            store.action(tr(R.string.q15_skip_time, whenText(s.at))) { current, wall -> current.skipDate(s, wall) }
        } },
        clearOnce = if (slot == null || alarm.rules.offset(slot.day) == null) null else ({
            close()
            data.adjustments(System.currentTimeMillis()).firstOrNull {
                it.id == alarm.id && it.kind == Kind.MOVE && it.day == slot.day
            }?.let { store.cancelAdjustment(it) }
        })) { minute, alternate ->
        val now = ZonedDateTime.now()
        val once = alternate && alarm.enabled && slot != null
        val edited = when {
            once -> {
                val s = requireNotNull(slot)
                alarm.copy(rules = alarm.rules.changedTime(Adjustment(s.day, s.day, alarm.minute, s.at), minute))
            }
            alternate -> alarm.withTime(minute, now).rearmed(now)
            else -> alarm.withTime(minute, now)
        }
        if (edited == alarm) close()
        else {
            val change = data.timeChange(edited, once, now, if (once) selected else null)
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
