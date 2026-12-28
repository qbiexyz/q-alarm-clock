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
    return "${d.monthValue}/${d.dayOfMonth}"
}

@Composable
internal fun DateRow(label: String, date: Long, min: Long = LocalDate.now().toEpochDay(), change: (Long) -> Unit) {
    val context = LocalContext.current
    val day = LocalDate.ofEpochDay(date)
    OptionRow(label, day.toString().replace('-', '/')) {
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
                val dir = if (rules.minutes < 0) "提前" else "延後"
                "${rules.moveDay.shortDate()} $dir ${abs(rules.minutes)} 分"
            } else whenText(next.at)
            OptionRow("只改下一次", value) { mode = "move" }
        }
        OptionRow("休假暫停", if (paused) "${rules.pauseFrom.shortDate()} – ${rules.pauseTo.shortDate()}" else "關閉") {
            mode = "pause"
        }
        if (exceptions) OptionRow("例外日期", if (days.isEmpty()) "無" else "${days.size} 天") {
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
            AlertDialog(onDismissRequest = close, title = { Text("只改下一次") }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(advance, { advance = true }, { Text("提前") })
                        FilterChip(!advance, { advance = false }, { Text("延後") })
                    }
                    OutlinedTextField(amount, { if (it.length <= 4 && it.all(Char::isDigit)) amount = it },
                        singleLine = true, label = { Text("分鐘") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Text(if (valid) "調整後  ${whenText(at)}" else "請選擇未來時間",
                        color = if (valid) dawn.primary else dawn.error)
                    if (exceptions && target != null && days.size < 128) TextButton({
                        set(rules.copy(moveDay = 0, minutes = 0, skips = rules.skips.filter { it >= today }.toSet() + target,
                            forces = rules.forces - target))
                        close()
                    }) { Text("略過這次") }
                    if (shifted) TextButton({ set(rules.copy(moveDay = 0, minutes = 0)); close() }) {
                        Text("取消調整")
                    }
                }
            }, confirmButton = {
                TextButton({ set(rules.copy(moveDay = requireNotNull(target), minutes = minutes)); close() },
                    enabled = valid) { Text("套用") }
            }, dismissButton = { TextButton(close) { Text("取消") } })
        }
        "pause" -> {
            var from by rememberSaveable { mutableLongStateOf(maxOf(today, rules.pauseFrom)) }
            var to by rememberSaveable { mutableLongStateOf(maxOf(from, rules.pauseTo)) }
            AlertDialog(onDismissRequest = close, title = { Text("休假暫停") }, text = {
                Column {
                    DateRow("開始", from) { from = it; to = maxOf(it, to) }
                    DateRow("結束", to, from) { to = it }
                    Text("${(to + 1).shortDate()} 自動恢復", Modifier.padding(16.dp),
                        color = dawn.onSurfaceVariant)
                    if (paused) TextButton({ set(rules.copy(pauseFrom = 0, pauseTo = 0)); close() }) {
                        Text("取消暫停")
                    }
                }
            }, confirmButton = {
                TextButton({ set(rules.copy(pauseFrom = from, pauseTo = to)); close() }) { Text("套用") }
            }, dismissButton = { TextButton(close) { Text("取消") } })
        }
        "exceptions" -> {
            var target by rememberSaveable { mutableLongStateOf(today) }
            fun put(day: Long, ring: Boolean?) {
                val force = rules.forces.filter { it >= today }.toSet() - day
                val skip = rules.skips.filter { it >= today }.toSet() - day
                set(rules.copy(forces = if (ring == true) force + day else force,
                    skips = if (ring == false) skip + day else skip))
            }
            AlertDialog(onDismissRequest = close, title = { Text("例外日期") }, text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DateRow("日期", target) { target = it }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton({ put(target, true) }, enabled = days.size < 128 || target in days) { Text("指定響鈴") }
                        TextButton({ put(target, false) }, enabled = days.size < 128 || target in days) { Text("指定略過") }
                    }
                    for (day in days) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(LocalDate.ofEpochDay(day).toString(), Modifier.weight(1f), fontSize = 14.sp)
                        Text(if (day in rules.forces) "響鈴" else "略過", color = dawn.primary)
                        IconButton({ put(day, null) }) { Icon(Icons.Rounded.Close, "移除例外") }
                    }
                }
            }, confirmButton = { TextButton(close) { Text("完成") } })
        }
    }
}
