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
    fixedDate: Boolean = false, quick: Boolean = false, slot: Slot? = null,
    startOnce: Boolean = false, onlyOnce: Boolean = false, adjustment: Adjustment? = null,
    skipOnce: (() -> Unit)? = null, clearOnce: (() -> Unit)? = null,
    confirm: (Int, Boolean) -> Unit) {
    // Keep the interpretation of an unfinished entry even if preferences change.
    val canEnable = quick && !alarm.enabled && group?.enabled != false
    val canMove = quick && alarm.enabled && slot != null && alarm.days != 0
    var alternate by rememberSaveable(alarm.id, canEnable, canMove) { mutableStateOf(canMove && (startOnce || onlyOnce)) }
    val once = alternate && canMove
    val format24 = rememberSaveable { is24h }
    val active = (adjustment?.at ?: slot?.at)?.atZoneOf()
    val pending = active?.let { it.hour * 60 + it.minute } ?: alarm.minute
    val initial = if (once || adjustment != null) pending else alarm.minute
    val dial = rememberTimePickerState(initial / 60, initial % 60, is24Hour = format24)
    var pm by rememberSaveable { mutableStateOf(initial >= 720) }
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
    val h = if (typing) resolveHour(hour.toIntOrNull(), format24, pm) ?: -1 else dial.hour
    val m = if (typing) minute.toIntOrNull() ?: -1 else dial.minute
    val value = h * 60 + m
    val valid = h in 0..23 && m in 0..59
    val wall = now.toInstant().toEpochMilli()
    val day = adjustment?.day ?: slot?.day
    val initialShift = if (day == null || active == null) 0 else (active.toLocalDate().toEpochDay() - day).toInt()
    var carry by rememberSaveable { mutableIntStateOf(if (once || adjustment != null) initialShift else 0) }
    fun pick(total: Int, newCarry: Int) {
        val normalized = Math.floorMod(total, 1440)
        carry = newCarry + Math.floorDiv(total, 1440)
        dial.hour = normalized / 60
        dial.minute = normalized % 60
        pm = dial.hour >= 12
        hour = inputHour(dial.hour, format24).toString().padStart(2, '0')
        minute = dial.minute.toString().padStart(2, '0')
    }
    val specific = once || adjustment != null
    val passedToday = specific && day != null && day == now.toLocalDate().toEpochDay() &&
        carry == 0 && value < alarm.minute && valid && shiftedTime(day, value, 0, now.zone).toInstant().toEpochMilli() <= wall
    val offset = (if (passedToday) 1 else carry) * 1440 + value - alarm.minute
    val at = remember(value, valid, now, alarm, group, skipped, slot, alternate, carry, adjustment) {
        if (!valid) null else if (specific) {
            if (offset !in -1439..1439) null
            else shiftedTime(requireNotNull(day), alarm.minute, offset, now.zone)
                .toInstant().toEpochMilli().takeIf { it > wall }
        } else {
            val draft = when {
                fixedDate -> alarm.copy(minute = value)
                canEnable && alternate -> alarm.withTime(value, now).rearmed(now)
                else -> alarm.withTime(value, now)
            }
            nextSlot(draft.copy(enabled = true), group?.copy(enabled = true), wall, now.zone,
                skipped = skipped)?.at
        }
    }
    val hint = when {
        !valid -> tr(if (format24) R.string.invalid_time else R.string.invalid_half_day)
        specific && at == null -> tr(R.string.q15_due)
        group?.enabled == false -> tr(R.string.group_off)
        at == null && (!alarm.enabled || group?.enabled == false) -> tr(R.string.alarm_off)
        at == null -> tr(R.string.no_next)
        !alarm.enabled && !alternate -> tr(R.string.off_preview, whenText(at))
        specific -> whenText(at) + " · " + tr(R.string.s16_usual, clockText(alarm.minute))
        quick -> whenText(at) + " · " + remainingText(at, wall)
        else -> remainingText(at, wall)
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.padding(horizontal = 8.dp)) {
            val wide = maxWidth >= 560.dp && maxHeight < 480.dp
            val allowed = valid && (!specific || at != null)
            val hintColor = if (allowed) dawn.onSurfaceVariant else dawn.error
            Surface(Modifier.widthIn(max = if (wide) 600.dp else 360.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp), color = dawn.surface) {
                Column(Modifier.imePadding().padding(horizontal = 12.dp, vertical = if (wide) 2.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!wide) Text(hint, Modifier.padding(vertical = 10.dp), fontSize = 15.sp, color = hintColor)
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        if (canMove && !onlyOnce) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (nextOnly in listOf(false, true)) FilterChip(once == nextOnly, {
                                if (once != nextOnly) {
                                    val previous = if (once) pending else alarm.minute
                                    if (value == previous || !valid) pick(if (nextOnly) pending else alarm.minute,
                                        if (nextOnly) initialShift else 0)
                                    else carry = if (nextOnly) initialShift else 0
                                    alternate = nextOnly
                                }
                            }, { Text(tr(if (nextOnly) R.string.q15_once else R.string.s16_fixed)) })
                        }
                        if (typing) {
                            Row(Modifier.widthIn(max = 336.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                NumberField(Modifier.weight(1f), tr(R.string.hour_field), hour, 2, if (format24) 0..23 else 1..12, true) { hour = it }
                                Text("∶", fontSize = 30.sp, color = dawn.primary)
                                NumberField(Modifier.weight(1f), tr(R.string.minute_field), minute, 2, 0..59, true) { minute = it }
                            }
                            if (!format24) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                FilterChip(!pm, { pm = false }, { Text(meridiem(false)) })
                                FilterChip(pm, { pm = true }, { Text(meridiem(true)) })
                            }
                        } else TimePicker(state = dial, layoutType = if (wide) TimePickerLayoutType.Horizontal
                            else TimePickerLayoutType.Vertical)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            for (step in listOf(-30, -15, 15, 30)) {
                                TextButton({ pick(value + step, if (specific) carry else 0) }, enabled = valid,
                                    contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text((if (step > 0) "+" else "−") + kotlin.math.abs(step) + if (englishUi) "m" else " 分")
                                }
                            }
                        }
                        if (specific && at == active?.toInstant()?.toEpochMilli() && (skipOnce != null || clearOnce != null)) FlowRow {
                            if (skipOnce != null) TextButton(skipOnce) { Text(tr(R.string.skip_once)) }
                            if (clearOnce != null) TextButton(clearOnce) { Text(tr(R.string.clear_change)) }
                        }
                    }
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        IconButton({
                            if (typing) {
                                if (valid) {
                                    dial.hour = h
                                    dial.minute = m
                                }
                            } else {
                                pm = dial.hour >= 12
                                hour = inputHour(dial.hour, format24).toString().padStart(2, '0')
                                minute = dial.minute.toString().padStart(2, '0')
                            }
                            typing = !typing
                        }) {
                            if (typing) Icon(Icons.Rounded.Schedule, tr(R.string.dial_input))
                            else Icon(Icons.Rounded.Keyboard, tr(R.string.key_input))
                        }
                        if (canEnable) {
                            FilterChip(alternate, { alternate = !alternate }, {
                                Text(tr(if (canMove) R.string.q15_once else R.string.q15_enable_short), fontSize = 13.sp)
                            })
                        }
                        if (wide) Text(hint, Modifier.weight(1f).padding(horizontal = 10.dp),
                            fontSize = 14.sp, color = hintColor)
                        else Spacer(Modifier.weight(1f))
                        TextButton(dismiss) { Text(tr(R.string.cancel)) }
                        Button({ confirm(if (specific) offset else value, alternate) }, enabled = allowed, contentPadding = PaddingValues(horizontal = 16.dp)) {
                            Text(tr(if (quick) R.string.save else R.string.ok))
                        }
                    }
                }
            }
        }
    }
}
