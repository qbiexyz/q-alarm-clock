package xyz.qbie.qalarm

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

private fun Long.shortDate(): String {
    val d = LocalDate.ofEpochDay(this)
    return shortDay(d)
}

@Composable
internal fun DateRow(label: String, date: Long, min: Long = LocalDate.now().toEpochDay(), change: (Long) -> Unit) {
    val context = LocalContext.current
    val day = LocalDate.ofEpochDay(date)
    OptionRow(label, if (englishUi) day.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", uiLocale)) else day.toString().replace('-', '/')) {
        val zone = ZoneId.systemDefault()
        DatePickerDialog(context, { _, y, m, d -> change(LocalDate.of(y, m + 1, d).toEpochDay()) },
            day.year, day.monthValue - 1, day.dayOfMonth).apply {
            datePicker.minDate = LocalDate.ofEpochDay(min).atStartOfDay(zone).toInstant().toEpochMilli()
            datePicker.maxDate = LocalDate.of(2100, 12, 31).atStartOfDay(zone).toInstant().toEpochMilli()
        }.show()
    }
}

@Composable
internal fun RuleFields(rules: Rules, next: Adjustment?, exceptions: Boolean, set: (Rules) -> Unit) {
    var mode by rememberSaveable { mutableStateOf("") }
    val today = LocalDate.now().toEpochDay()
    val shifted = rules.moveDay == next?.target && rules.minutes != 0
    val paused = rules.pauseTo >= today
    val days = (rules.forces + rules.skips).filter { it >= today }.sorted()
    val close = { mode = "" }
    Panel {
        if (next != null) {
            val value = if (shifted) {
                val dir = if (rules.minutes < 0) tr(R.string.earlier) else tr(R.string.later)
                tr(R.string.shifted_date, rules.moveDay.shortDate(), dir, abs(rules.minutes))
            } else whenText(next.at)
            OptionRow(tr(R.string.edit_next), value) { mode = "move" }
        }
        OptionRow(tr(R.string.vacation), if (paused) "${rules.pauseFrom.shortDate()} – ${rules.pauseTo.shortDate()}" else tr(R.string.off)) {
            mode = "pause"
        }
        if (exceptions) OptionRow(tr(R.string.exceptions), if (days.isEmpty()) tr(R.string.none) else dayCount(days.size)) {
            mode = "exceptions"
        }
    }
    when (mode) {
        "move" -> {
            var advance by rememberSaveable { mutableStateOf(shifted && rules.minutes < 0) }
            var amount by rememberSaveable {
                mutableStateOf(if (shifted) abs(rules.minutes).toString() else "30")
            }
            val minutes = (amount.toIntOrNull() ?: 0) * if (advance) -1 else 1
            val target = next?.target
            val at = next?.preview(minutes) ?: 0L
            val valid = target != null && abs(minutes) in 1..1439 && at > System.currentTimeMillis()
            AlertDialog(onDismissRequest = close, title = { Text(tr(R.string.edit_next)) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(advance, { advance = true }, { Text(tr(R.string.earlier)) })
                        FilterChip(!advance, { advance = false }, { Text(tr(R.string.later)) })
                    }
                    OutlinedTextField(amount, { if (it.length <= 4 && it.all(Char::isDigit)) amount = it },
                        singleLine = true, label = { Text(tr(R.string.minutes)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Text(if (valid) tr(R.string.adjusted, whenText(at)) else tr(R.string.choose_future),
                        color = if (valid) dawn.primary else dawn.error)
                    if (exceptions && target != null && days.size < 128) TextButton({
                        set(rules.copy(moveDay = 0, minutes = 0, skips = rules.skips.filter { it >= today }.toSet() + target,
                            forces = rules.forces - target))
                        close()
                    }) { Text(tr(R.string.skip_once)) }
                    if (shifted) TextButton({ set(rules.copy(moveDay = 0, minutes = 0)); close() }) {
                        Text(tr(R.string.clear_change))
                    }
                }
            }, confirmButton = {
                TextButton({ set(rules.copy(moveDay = requireNotNull(target), minutes = minutes)); close() },
                    enabled = valid) { Text(tr(R.string.apply)) }
            }, dismissButton = { TextButton(close) { Text(tr(R.string.cancel)) } })
        }
        "pause" -> {
            var from by rememberSaveable { mutableLongStateOf(maxOf(today, rules.pauseFrom)) }
            var to by rememberSaveable { mutableLongStateOf(maxOf(from, rules.pauseTo)) }
            AlertDialog(onDismissRequest = close, title = { Text(tr(R.string.vacation)) }, text = {
                Column {
                    DateRow(tr(R.string.start), from) { from = it; to = maxOf(it, to) }
                    DateRow(tr(R.string.end), to, from) { to = it }
                    Text(tr(R.string.resume_date, (to + 1).shortDate()), Modifier.padding(16.dp),
                        color = dawn.onSurfaceVariant)
                    if (paused) TextButton({ set(rules.copy(pauseFrom = 0, pauseTo = 0)); close() }) {
                        Text(tr(R.string.resume))
                    }
                }
            }, confirmButton = {
                TextButton({ set(rules.copy(pauseFrom = from, pauseTo = to)); close() }) { Text(tr(R.string.apply)) }
            }, dismissButton = { TextButton(close) { Text(tr(R.string.cancel)) } })
        }
        "exceptions" -> {
            var target by rememberSaveable { mutableLongStateOf(today) }
            fun put(day: Long, ring: Boolean?) {
                val force = rules.forces.filter { it >= today }.toSet() - day
                val skip = rules.skips.filter { it >= today }.toSet() - day
                set(rules.copy(forces = if (ring == true) force + day else force,
                    skips = if (ring == false) skip + day else skip))
            }
            AlertDialog(onDismissRequest = close, title = { Text(tr(R.string.exceptions)) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DateRow(tr(R.string.date), target) { target = it }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton({ put(target, true) }, enabled = days.size < 128 || target in days) { Text(tr(R.string.force_ring)) }
                        TextButton({ put(target, false) }, enabled = days.size < 128 || target in days) { Text(tr(R.string.force_skip)) }
                    }
                    for (day in days) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(LocalDate.ofEpochDay(day).toString(), Modifier.weight(1f), fontSize = 14.sp)
                        Text(if (day in rules.forces) tr(R.string.ring) else tr(R.string.skip), color = dawn.primary)
                        IconButton({ put(day, null) }) { Icon(Icons.Rounded.Close, tr(R.string.remove_exception)) }
                    }
                }
            }, confirmButton = { TextButton(close) { Text(tr(R.string.done)) } })
        }
    }
}
