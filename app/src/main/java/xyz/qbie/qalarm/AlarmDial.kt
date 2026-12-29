package xyz.qbie.qalarm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

// Quick edits retain on/off state and future one-shot dates. Repeating alarms
// can be moved to a new time today even if today's original time has passed.
internal fun Alarm.withTime(value: Int, now: ZonedDateTime): Alarm =
    if (value == minute) this else copy(minute = value, lastDay = 0,
        date = if (days == 0) maxOf(date, nextDate(value, now)) else 0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlarmDial(alarm: Alarm, group: Group?, skipped: List<Slot>, dismiss: () -> Unit,
    fixedDate: Boolean = false, confirm: (Int) -> Unit) {
    val dial = rememberTimePickerState(alarm.minute / 60, alarm.minute % 60, is24Hour = true)
    var typing by rememberSaveable { mutableStateOf(false) }
    var hour by rememberSaveable { mutableStateOf("") }
    var minute by rememberSaveable { mutableStateOf("") }
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(MINUTE - System.currentTimeMillis() % MINUTE + 30)
        }
    }
    val h = if (typing) hour.toIntOrNull() ?: -1 else dial.hour
    val m = if (typing) minute.toIntOrNull() ?: -1 else dial.minute
    val value = h * 60 + m
    val valid = h in 0..23 && m in 0..59
    val wall = now.toInstant().toEpochMilli()
    val at = remember(value, valid, now, alarm, group, skipped) {
        if (!valid) null else {
            val draft = if (fixedDate) alarm.copy(minute = value) else alarm.withTime(value, now)
            nextSlot(draft.copy(enabled = true), group?.copy(enabled = true), wall, now.zone,
                skipped = skipped)?.at
        }
    }
    val hint = when {
        !valid -> "請輸入 00:00 至 23:59"
        at == null && (!alarm.enabled || group?.enabled == false) -> "鬧鐘已關閉"
        at == null -> "目前沒有可用的響鈴時間"
        !alarm.enabled || group?.enabled == false -> "已關閉 · 開啟後 ${whenText(at)} 響鈴"
        else -> remainingText(at, wall) + "響鈴"
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.padding(horizontal = 8.dp)) {
            val wide = maxWidth >= 560.dp && maxHeight < 480.dp
            val hintColor = if (valid) dawn.onSurfaceVariant else dawn.error
            Surface(Modifier.widthIn(max = if (wide) 600.dp else 360.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp), color = dawn.surface) {
                Column(Modifier.imePadding().padding(horizontal = 12.dp, vertical = if (wide) 2.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!wide) Text(hint, Modifier.padding(vertical = 10.dp), fontSize = 15.sp, color = hintColor)
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        if (typing) {
                            Row(Modifier.widthIn(max = 336.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                NumberField(Modifier.weight(1f), "時", hour, 2, 0..23, true) { hour = it }
                                Text("∶", fontSize = 30.sp, color = dawn.primary)
                                NumberField(Modifier.weight(1f), "分", minute, 2, 0..59, true) { minute = it }
                            }
                        } else TimePicker(state = dial, layoutType = if (wide) TimePickerLayoutType.Horizontal
                            else TimePickerLayoutType.Vertical)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({
                            if (typing) {
                                if (valid) {
                                    dial.hour = h
                                    dial.minute = m
                                }
                            } else {
                                hour = clockText(value).take(2)
                                minute = clockText(value).takeLast(2)
                            }
                            typing = !typing
                        }) {
                            if (typing) Icon(Icons.Rounded.Schedule, "切換鐘面")
                            else Icon(Icons.Rounded.Keyboard, "鍵盤輸入")
                        }
                        if (wide) Text(hint, Modifier.weight(1f), fontSize = 14.sp, color = hintColor)
                        else Spacer(Modifier.weight(1f))
                        TextButton(dismiss) { Text("取消") }
                        Button({ confirm(value) }, enabled = valid) { Text("確定") }
                    }
                }
            }
        }
    }
}
