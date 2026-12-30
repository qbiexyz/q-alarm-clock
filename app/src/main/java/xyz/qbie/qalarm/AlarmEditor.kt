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
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(days == 0, { pick(0) }, { Text(tr(R.string.once)) })
            if (taiwan) FilterChip(days != 0, { pick(MON_FRI) }, { Text(tr(R.string.taiwan_workdays)) })
            else {
                FilterChip(days == MON_FRI, { pick(MON_FRI) }, { Text(tr(R.string.weekdays)) })
                FilterChip(days == ALL_DAYS, { pick(ALL_DAYS) }, { Text(tr(R.string.daily)) })
            }
        }
        if (!taiwan) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            weekNames.forEachIndexed { i, day ->
                val selected = days and (1 shl i) != 0
                Surface(selected = selected, onClick = { pick(days xor (1 shl i)) },
                    modifier = Modifier.weight(1f).aspectRatio(1f).semantics { contentDescription = dayName(i, long = true) },
                    color = if (selected) dawn.primary else dawn.secondaryContainer, shape = CircleShape) {
                    Box(contentAlignment = Alignment.Center) { Text(if (englishUi) day.take(2) else day, fontSize = 15.sp) }
                }
            }
        }
    }
}

@Composable
internal fun AlarmEditor(store: ClockStore, old: Alarm?, initialGroup: String, close: () -> Unit,
    requireNotices: () -> Unit, template: Alarm? = null) {
    val context = LocalContext.current
    val book = store.state.book
    var item by formState {
        old ?: template?.duplicate(ZonedDateTime.now()) ?: Alarm(minute = 420, group = initialGroup,
            days = if (book.group(initialGroup)?.taiwan == true) MON_FRI else 0)
    }
    val initialItem by formState { item }
    var skipDay by rememberSaveable { mutableLongStateOf(0L) }
    var time by rememberSaveable { mutableIntStateOf(item.minute) }
    var explicitDate by rememberSaveable { mutableLongStateOf(if (template != null) item.date else 0L) }
    var enable by rememberSaveable { mutableStateOf(false) }
    var review by remember { mutableStateOf<TimeChange?>(null) }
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
    val date = if (old != null && item.days == 0 && explicitDate == 0L && (time != old.minute || enable))
        maxOf(old.date, nextDate(time, current)) else editDate(old, time, item.days, explicitDate, current)
    val changedTime = old == null || time != old.minute || date != old.date || item.days != old.days
    val ready = item.edited(time, date, enable, old).copy(
        skipIfStopped = group != null && !multiple && item.skipIfStopped)
    val preview = if (correctBatch) adjustment(ready.copy(enabled = true),
        group?.copy(enabled = true), false, current.toInstant().toEpochMilli(), current.zone,
        skipped = store.state.skipped) else null
    val validDate = !ready.enabled || ready.days != 0 || date >= nextDate(time, current) || preview != null
    val valid = correctBatch && validDate
    fun commit(change: TimeChange?, together: Boolean) {
        val now = ZonedDateTime.now()
        if (ready.enabled && ready.days == 0 && date < nextDate(time, now) &&
            nextSlot(ready, group?.copy(enabled = true), now.toInstant().toEpochMilli(), now.zone) == null) {
            context.message(tr(R.string.time_passed))
        } else {
            val added = batch(ready, count, interval, now).mapIndexed { index, a ->
                if (index > 0 && group != null && backups) a.copy(skipIfStopped = true) else a
            }
            if (old == null) {
                store.changeBook { b -> b.copy(alarms = b.alarms + added) }
            } else {
                store.action(tr(R.string.q15_saved)) { currentData, wall ->
                    val b = currentData.book
                    val existing = b.alarm(ready.id)
                    if (existing == null || change?.early?.any { it.at <= wall } == true) null
                    else {
                        val edited = if (changedTime || enable) ready
                            else ready.copy(enabled = existing.enabled, lastDay = existing.lastDay)
                        val updated = (change ?: TimeChange(edited, null)).applyTo(b, together)
                        if (!currentData.canClearMoves(updated, wall)) return@action null
                        val scheduled = currentData.updated(updated, wall)
                        if (skipDay == 0L) scheduled else {
                            val s = scheduled.slots.firstOrNull { it.alarm == ready.id } ?: return@action null
                            if (s.day != skipDay) null else scheduled.skipDate(s, wall)
                        }
                    }
                }
            }
            close()
            if (ready.enabled) requireNotices()
            if (multiple) context.message(tr(R.string.alarms_added, count))
        }
    }
    val save: () -> Unit = {
        val moved = old != null && old.rules.shifts() != ready.rules.shifts()
        val change = if (old != null && (changedTime || moved) && skipDay == 0L)
            store.state.timeChange(ready, !changedTime, ZonedDateTime.now()) else null
        if (change != null && change.early.isNotEmpty()) review = change else commit(change, false)
    }
    val dirty = skipDay != 0L || item != initialItem || enable || time != initialItem.minute || multiple ||
        explicitDate != (if (template != null) initialItem.date else 0L)
    Editor(if (old == null) tr(R.string.add_alarm) else tr(R.string.edit_alarm), valid, close, save, dirty) {
        Row(Modifier.fillMaxWidth().clickable { mode = "time" }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(clockText(time), fontSize = if (is24h) 52.sp else 40.sp, lineHeight = 62.sp, fontWeight = FontWeight.Medium,
                color = dawn.primary)
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Rounded.Schedule, tr(R.string.pick_time), tint = dawn.primary, modifier = Modifier.size(24.dp))
        }
        if (old?.enabled == false) ToggleRow(tr(R.string.q15_enable), enable) { enable = it }
        if (group?.enabled == false) Text(tr(R.string.group_off), color = dawn.primary)
        RepeatPicker(item.days, group?.taiwan == true) { item = item.copy(days = it) }
        if (item.days == 0) {
            val today = LocalDate.now().toEpochDay()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 1..2) FilterChip(date == today + i, { explicitDate = today + i }, {
                    Text(tr(if (i == 1) R.string.tomorrow else R.string.s16_after))
                })
            }
        }
        Panel {
            if (item.days == 0) DateRow(tr(R.string.date), date) { explicitDate = it }
            OptionRow(tr(R.string.group), group?.name ?: tr(R.string.ungrouped)) { mode = "groups" }
            if (group != null && !multiple) ToggleRow(tr(R.string.skip_after_dismiss), item.skipIfStopped) {
                item = item.copy(skipIfStopped = it)
            }
            if (old == null) ToggleRow(tr(R.string.create_batch), multiple) { multiple = it }
            if (group != null && multiple) ToggleRow(tr(R.string.batch_backups), backups) { backups = it }
        }
        if (!validDate) Text(tr(R.string.future_only), color = dawn.error)
        if (multiple) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(Modifier.weight(1f), tr(R.string.interval), step, 3, 1..720) { step = it }
                NumberField(Modifier.weight(1f), tr(R.string.count), amount, 2, 2..48) { amount = it }
            }
            if (correctBatch) {
                Text(List(count) {
                    val total = time + it * interval
                    val label = clockText(total % 1440)
                    if (total >= 1440) tr(R.string.next_day, label) else label
                }.joinToString("　"),
                    fontSize = 15.sp, color = dawn.primary)
            } else if (!correctBatch) Text(tr(R.string.batch_limits),
                fontSize = 14.sp, color = dawn.error)
        }
        OutlinedTextField(item.name, { item = item.copy(name = it.take(64)) }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text(tr(R.string.alarm_name)) }, shape = RoundedCornerShape(16.dp))
        OutlinedTextField(item.note, { item = item.copy(note = it.take(200)) }, Modifier.fillMaxWidth(),
            maxLines = 4, label = { Text(tr(R.string.alarm_note)) }, shape = RoundedCornerShape(16.dp),
            supportingText = if (item.note.isBlank()) null else ({
                Text(tr(R.string.note_visibility, item.note.length))
            }))
        Panel {
            ToneRow(item.tone, inherit = if (group?.tone != null) tr(R.string.group_sound_default) else tr(R.string.use_default)) {
                item = item.copy(tone = it)
            }
            TonePreview(store, ready)
            ToggleRow(tr(R.string.vibrate), item.vibrate) { item = item.copy(vibrate = it) }
        }
        if (old != null) {
            RuleFields(item.rules, preview, item.days != 0,
                if (item.days != 0 && ready.enabled && group?.enabled != false) ({ skipDay = it }) else null,
                skipDay != 0L) { item = item.copy(rules = it) }
            TextButton({ mode = "delete" }, Modifier.fillMaxWidth()) { Text(tr(R.string.delete_alarm), color = dawn.error) }
        }
    }
    review?.let { change -> ChangeReview(change, { review = null }) { commit(change, it) } }
    when (mode) {
        "time" -> AlarmDial(ready, group, store.state.skipped, { mode = "" }, fixedDate = explicitDate != 0L) { minute, _ ->
            time = minute
            mode = ""
        }
        "groups" -> {
            val options = listOf(tr(R.string.ungrouped)) + book.groups.map { it.name } +
                if (book.groups.size < GROUP_LIMIT) listOf("＋ " + tr(R.string.add_group)) else emptyList()
            PickOne(tr(R.string.group), options, book.groups.indexOf(group) + 1, { mode = "" }) { index ->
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
        "delete" -> Confirm(tr(R.string.confirm_delete_alarm), clockText(item.minute), tr(R.string.delete), { mode = "" }) {
            store.editBook(tr(R.string.q15_deleted)) { b -> b.copy(alarms = b.alarms.filterNot { it.id == item.id }) }
            close()
        }
    }
}

@Composable
internal fun GroupEditor(store: ClockStore, old: Group?, close: () -> Unit, saved: (String?) -> Unit) {
    val book = store.state.book
    var group by formState { old ?: Group(name = "") }
    val initialGroup by formState { group }
    var skipDay by rememberSaveable { mutableLongStateOf(0L) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val entries = book.alarms.filter { it.group == group.id }
    val next = entries.mapNotNull {
        adjustment(it, group.copy(enabled = true), true, System.currentTimeMillis(), skipped = store.state.skipped)
    }.minByOrNull { it.at }
    val today = LocalDate.now().toEpochDay()
    val duplicate = book.groups.any { it.id != group.id && it.name == group.name.trim() }
    val save: () -> Unit = {
        val ready = group.copy(name = group.name.trim())
        store.action(tr(R.string.s16_group_saved)) { data, wall ->
            val b = data.book
            val changed = b.copy(groups = if (old == null) b.groups + ready else b.groups.map { if (it.id == ready.id) ready else it })
            if (!data.canClearMoves(changed, wall)) return@action null
            val planned = data.updated(changed, wall)
            if (skipDay == 0L) planned else {
                val batch = planned.nextBatch(ready.id, wall)
                val first = batch.firstOrNull() ?: return@action null
                if (first.day - requireNotNull(b.alarm(first.alarm)).carry != skipDay) null
                else planned.skipBatch(ready.id, batch, wall)
            }
        }
        close()
        saved(if (old == null && book.alarms.size < ALARM_LIMIT) ready.id else null)
    }
    Editor(if (old == null) tr(R.string.add_group) else tr(R.string.edit_group), group.name.isNotBlank() && !duplicate, close, save, group != initialGroup || skipDay != 0L) {
        OutlinedTextField(group.name, { group = group.copy(name = it.take(40)) }, Modifier.fillMaxWidth(),
            label = { Text(tr(R.string.group_name)) }, singleLine = true, shape = RoundedCornerShape(16.dp))
        if (duplicate) Text(tr(R.string.group_duplicate), color = dawn.error)
        Panel {
            ToneRow(group.tone, tr(R.string.group_sound), tr(R.string.use_default)) { group = group.copy(tone = it) }
            ToggleRow(tr(R.string.taiwan_workdays), group.taiwan) { group = group.copy(taiwan = it) }
        }
        if (group.taiwan) Text(tr(R.string.calendar_rules), fontSize = 14.sp,
            color = dawn.onSurfaceVariant)
        RuleFields(group.rules, next, true, if (group.enabled) ({ skipDay = it }) else null,
            skipDay != 0L) { group = group.copy(rules = it) }
        if (group.mutedDay == today) TextButton({ group = group.copy(mutedDay = 0) }) { Text(tr(R.string.unmute_today)) }
        if (old != null && group == initialGroup && skipDay == 0L) GroupCopy(store, old, close)
        if (old != null) TextButton({ deleting = true }, Modifier.fillMaxWidth()) {
            Text(tr(R.string.delete_group), color = dawn.error)
        }
    }
    if (deleting) Confirm(tr(R.string.confirm_delete_group), tr(R.string.group_warning, group.name, entries.size), tr(R.string.delete_all),
        { deleting = false }) {
        store.editBook(tr(R.string.q15_deleted_group)) { b -> b.copy(groups = b.groups.filterNot { it.id == group.id },
            alarms = b.alarms.filterNot { it.group == group.id }) }
        close()
    }
}
