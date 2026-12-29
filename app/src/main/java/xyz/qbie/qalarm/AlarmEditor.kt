package xyz.qbie.qalarm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZonedDateTime

@Composable
internal fun NumberField(
    modifier: Modifier, label: String, value: String, digits: Int, range: IntRange,
    large: Boolean = false, set: (String) -> Unit,
) {
    // The default clock fields are already full. Select once on focus so the
    // first digit replaces the value and subsequent taps can position the caret.
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) field = field.copy(selection = TextRange(0, field.text.length))
    }
    LaunchedEffect(focused, keyboardVisible) {
        if (editing && focused && !keyboardVisible) focusManager.clearFocus()
        editing = focused && keyboardVisible
    }
    OutlinedTextField(field.copy(text = value), { next ->
        if (next.text.length <= digits && next.text.all(Char::isDigit)) {
            field = next
            set(next.text)
        }
    },
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        isError = (value.toIntOrNull() ?: -1) !in range,
        singleLine = true, label = { Text(label) }, shape = RoundedCornerShape(18.dp),
        textStyle = TextStyle(textAlign = TextAlign.Center, fontSize = if (large) 39.sp else 18.sp,
            fontWeight = FontWeight.Medium),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
private fun RepeatPicker(days: Int, taiwan: Boolean, pick: (Int) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(days == 0, { pick(0) }, { Text("單次") })
            if (taiwan) FilterChip(days != 0, { pick(MON_FRI) }, { Text("台灣上班日") })
            else {
                FilterChip(days == MON_FRI, { pick(MON_FRI) }, { Text("平日") })
                FilterChip(days == ALL_DAYS, { pick(ALL_DAYS) }, { Text("每天") })
            }
        }
        if (!taiwan) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            weekNames.forEachIndexed { i, day ->
                val selected = days and (1 shl i) != 0
                Surface(selected = selected, onClick = { pick(days xor (1 shl i)) },
                    modifier = Modifier.weight(1f).aspectRatio(1f).semantics { contentDescription = "週$day" },
                    color = if (selected) dawn.primary else dawn.secondaryContainer, shape = CircleShape) {
                    Box(contentAlignment = Alignment.Center) { Text(day, fontSize = 15.sp) }
                }
            }
        }
    }
}

@Composable
internal fun AlarmEditor(store: ClockStore, old: Alarm?, initialGroup: String, close: () -> Unit,
    requireNotices: () -> Unit) {
    val context = LocalContext.current
    val book = store.state.book
    var item by formState {
        old ?: Alarm(minute = 420, group = initialGroup,
            days = if (book.group(initialGroup)?.taiwan == true) MON_FRI else 0)
    }
    var time by rememberSaveable { mutableIntStateOf(item.minute) }
    var explicitDate by rememberSaveable { mutableLongStateOf(0L) }
    var multiple by rememberSaveable { mutableStateOf(false) }
    var backups by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("3") }
    var step by rememberSaveable { mutableStateOf("5") }
    var mode by rememberSaveable { mutableStateOf("") }
    val group = book.group(item.group)
    val current = ZonedDateTime.now()
    val count = if (multiple) amount.toIntOrNull() ?: 0 else 1
    val interval = if (multiple) step.toIntOrNull() ?: 0 else 1
    val correctBatch = count in (if (multiple) 2..48 else 1..1) && interval in 1..720 &&
        (count - 1) * interval < 1440 && book.alarms.size + count - (if (old == null) 0 else 1) <= ALARM_LIMIT
    val date = if (old != null && item.days == 0 && explicitDate == 0L && time != old.minute)
        maxOf(old.date, nextDate(time, current)) else editDate(old, time, item.days, explicitDate, current)
    val changedTime = old == null || time != old.minute || date != old.date || item.days != old.days
    val ready = item.copy(name = item.name.trim(), note = item.note.trim(), minute = time, date = date,
        skipIfStopped = group != null && !multiple && item.skipIfStopped,
        enabled = item.enabled || changedTime, lastDay = if (changedTime) 0 else item.lastDay,
        carry = if (old != null && old.group != item.group) 0 else item.carry)
    val preview = if (correctBatch) adjustment(ready.copy(enabled = true),
        group?.copy(enabled = true), false, current.toInstant().toEpochMilli(), current.zone,
        skipped = store.state.skipped) else null
    val validDate = !ready.enabled || ready.days != 0 || date >= nextDate(time, current) || preview != null
    val valid = correctBatch && validDate
    val save: () -> Unit = {
        val now = ZonedDateTime.now()
        if (ready.enabled && ready.days == 0 && date < nextDate(time, now) &&
            nextSlot(ready, group?.copy(enabled = true), now.toInstant().toEpochMilli(), now.zone) == null) {
            context.message("時間已過，請重新選擇")
        } else {
            val added = batch(ready, count, interval, now).mapIndexed { index, a ->
                if (index > 0 && group != null && backups) a.copy(skipIfStopped = true) else a
            }
            store.changeBook { b ->
                if (old == null) b.copy(alarms = b.alarms + added)
                else b.copy(alarms = b.alarms.map {
                    // A ring may have been handled while the editor was open.
                    when {
                        it.id != ready.id -> it
                        changedTime -> ready
                        else -> ready.copy(enabled = it.enabled, lastDay = it.lastDay)
                    }
                })
            }
            close()
            if (ready.enabled) requireNotices()
            if (multiple) context.message("已新增 $count 個鬧鐘")
        }
    }
    Editor(if (old == null) "新增鬧鐘" else "編輯鬧鐘", valid, close, save) {
        Row(Modifier.fillMaxWidth().clickable { mode = "time" }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(clockText(time), fontSize = 52.sp, lineHeight = 62.sp, fontWeight = FontWeight.Medium,
                color = dawn.primary)
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Rounded.Schedule, "選擇時間", tint = dawn.primary, modifier = Modifier.size(24.dp))
        }
        RepeatPicker(item.days, group?.taiwan == true) { item = item.copy(days = it) }
        Panel {
            if (item.days == 0) DateRow("日期", date) { explicitDate = it }
            OptionRow("群組", group?.name ?: "未分組") { mode = "groups" }
            if (group != null && !multiple) ToggleRow("前面鬧鐘已停止時略過", item.skipIfStopped) {
                item = item.copy(skipIfStopped = it)
            }
            if (old == null) ToggleRow("批次新增", multiple) { multiple = it }
            if (group != null && multiple) ToggleRow("第二個起設為備用鬧鐘", backups) { backups = it }
        }
        if (!validDate) Text("請選擇未來的日期或時間", color = dawn.error)
        if (multiple) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(Modifier.weight(1f), "間隔（分鐘）", step, 3, 1..720) { step = it }
                NumberField(Modifier.weight(1f), "次數", amount, 2, 2..48) { amount = it }
            }
            if (correctBatch) {
                Text(List(count) {
                    val total = time + it * interval
                    (if (total >= 1440) "隔天 " else "") + clockText(total % 1440)
                }.joinToString("　"),
                    fontSize = 15.sp, color = dawn.primary)
            } else if (!correctBatch) Text("可新增 2–48 次，間隔 1–720 分，總長需小於一天且總數不超過 256。",
                fontSize = 14.sp, color = dawn.error)
        }
        OutlinedTextField(item.name, { item = item.copy(name = it.take(64)) }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("名稱（選填）") }, shape = RoundedCornerShape(16.dp))
        OutlinedTextField(item.note, { item = item.copy(note = it.take(200)) }, Modifier.fillMaxWidth(),
            maxLines = 4, label = { Text("備註（選填）") }, shape = RoundedCornerShape(16.dp),
            supportingText = if (item.note.isBlank()) null else ({
                Text("響鈴與通知會顯示　${item.note.length}/200")
            }))
        Panel {
            ToneRow(item.tone, inherit = if (group?.tone != null) "跟隨群組" else "跟隨預設") {
                item = item.copy(tone = it)
            }
            ToggleRow("震動", item.vibrate) { item = item.copy(vibrate = it) }
        }
        if (old != null) {
            RuleFields(item.rules, preview, item.days != 0) { item = item.copy(rules = it) }
            TextButton({ mode = "delete" }, Modifier.fillMaxWidth()) { Text("刪除鬧鐘", color = dawn.error) }
        }
    }
    when (mode) {
        "time" -> AlarmDial(ready, group, store.state.skipped, { mode = "" }, fixedDate = explicitDate != 0L) {
            time = it
            mode = ""
        }
        "groups" -> {
            val options = listOf("未分組") + book.groups.map { it.name } +
                if (book.groups.size < GROUP_LIMIT) listOf("＋ 新增群組") else emptyList()
            PickOne("群組", options, book.groups.indexOf(group) + 1, { mode = "" }) { index ->
                if (index > book.groups.size) mode = "newgroup"
                else {
                    val picked = book.groups.getOrNull(index - 1)
                    item = item.copy(group = picked?.id.orEmpty())
                }
            }
        }
        "newgroup" -> GroupEditor(store, null, { mode = "" }) { id ->
            if (id != null) item = item.copy(group = id)
        }
        "delete" -> Confirm("刪除鬧鐘？", clockText(item.minute), "刪除", { mode = "" }) {
            store.changeBook { b -> b.copy(alarms = b.alarms.filterNot { it.id == item.id }) }
            close()
        }
    }
}

@Composable
internal fun GroupEditor(store: ClockStore, old: Group?, close: () -> Unit, saved: (String?) -> Unit) {
    val book = store.state.book
    var group by formState { old ?: Group(name = "") }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val entries = book.alarms.filter { it.group == group.id }
    val next = entries.mapNotNull {
        adjustment(it, group.copy(enabled = true), true, System.currentTimeMillis(), skipped = store.state.skipped)
    }.minByOrNull { it.at }
    val today = LocalDate.now().toEpochDay()
    val duplicate = book.groups.any { it.id != group.id && it.name == group.name.trim() }
    val save: () -> Unit = {
        val ready = group.copy(name = group.name.trim())
        store.changeBook { b ->
            b.copy(groups = if (old == null) b.groups + ready else b.groups.map { if (it.id == ready.id) ready else it })
        }
        close()
        saved(if (old == null && book.alarms.size < ALARM_LIMIT) ready.id else null)
    }
    Editor(if (old == null) "新增群組" else "編輯群組", group.name.isNotBlank() && !duplicate, close, save) {
        OutlinedTextField(group.name, { group = group.copy(name = it.take(40)) }, Modifier.fillMaxWidth(),
            label = { Text("群組名稱") }, singleLine = true, shape = RoundedCornerShape(16.dp))
        if (duplicate) Text("已有同名群組", color = dawn.error)
        Panel {
            ToneRow(group.tone, "群組鈴聲", "跟隨預設") { group = group.copy(tone = it) }
            ToggleRow("台灣上班日", group.taiwan) { group = group.copy(taiwan = it) }
        }
        if (group.taiwan) Text("重複鬧鐘依辦公日曆，單次鬧鐘保留指定日期。", fontSize = 14.sp,
            color = dawn.onSurfaceVariant)
        RuleFields(group.rules, next, true) { group = group.copy(rules = it) }
        if (group.mutedDay == today) TextButton({ group = group.copy(mutedDay = 0) }) { Text("恢復今天響鈴") }
        if (old != null) TextButton({ deleting = true }, Modifier.fillMaxWidth()) {
            Text("刪除群組", color = dawn.error)
        }
    }
    if (deleting) Confirm("刪除群組？", "「${group.name}」和其中 ${entries.size} 個鬧鐘都會刪除。", "全部刪除",
        { deleting = false }) {
        store.changeBook { b -> b.copy(groups = b.groups.filterNot { it.id == group.id },
            alarms = b.alarms.filterNot { it.group == group.id }) }
        close()
    }
}
