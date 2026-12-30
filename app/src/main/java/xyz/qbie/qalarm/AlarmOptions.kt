package xyz.qbie.qalarm

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.delay

@Composable
internal fun UndoBanner(store: ClockStore, modifier: Modifier) {
    val notice = store.pendingUndo ?: return
    LaunchedEffect(notice) {
        delay((notice.until - SystemClock.elapsedRealtime()).coerceAtLeast(0))
        store.finishUndo(notice, false)
    }
    if (notice.until > SystemClock.elapsedRealtime()) {
        Snackbar(modifier.widthIn(max = 520.dp).padding(12.dp),
            shape = MaterialTheme.shapes.large, containerColor = dawn.surfaceContainerHighest,
            contentColor = dawn.onSurface, action = {
            TextButton({ store.finishUndo(notice, true) }) {
                Text(tr(R.string.undo), color = dawn.primary)
            }
        }) { Text(notice.text) }
    }
}

internal fun ringTimes(times: List<Long>, from: Long): String {
    val day = from.atZoneOf().toLocalDate()
    return times.joinToString(if (englishUi) ", " else "、") { at ->
        val clock = at.atZoneOf()
        if (clock.toLocalDate() == day) clock.format(hm) else whenText(at, day)
    }
}

internal fun Signal.stillRings(from: Long): String =
    tr(R.string.q15_keep, listOf(ringTimes(listOf(at), from), title).filter { it.isNotBlank() }.joinToString(" "))

@Composable
internal fun AlarmOptions(store: ClockStore, id: String, close: () -> Unit, requireNotices: () -> Unit,
    issues: List<SystemIssue>, resolve: (SystemIssue) -> Unit, duplicate: (String) -> Unit) {
    val data = store.state
    val alarm = data.book.alarm(id)
    val tools = id.isEmpty()
    val current = if (tools) data.nextAlarm() else data.slots.firstOrNull { it.alarm == id }?.let(data::signalFor)
    // Pin the selected occurrence. If the next alarm changes, reject the stale action.
    var page by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Signal?>(null) }
    val target = selected
    when {
        page == "agenda" -> Agenda(store, close, requireNotices)
        page == "check" -> BedtimeCheck(store, issues, resolve, close)
        page == "history" -> AlarmHistory(close)
        page == "nap" -> NapPicker { minutes ->
            close()
            if (minutes != null) {
                store.action(tr(R.string.q15_nap_set, whenText(System.currentTimeMillis() + minutes * MINUTE))) { d, wall ->
                    d.withNap(minutes, wall, tr(R.string.q15_nap))
                }
                requireNotices()
            }
        }
        target != null -> {
            val linked = remember(target, data) {
                if (page == "awake") data.linkedBackups(target, target.at) else emptyList()
            }
            val keep = data.keepAfter(target, linked)
            AlertDialog(onDismissRequest = close, title = {
                Text(tr(if (page == "awake") R.string.q15_awake else R.string.skip_once))
            }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr(R.string.q15_skip_list), color = dawn.onSurfaceVariant)
                    for (s in listOf(target) + linked.mapNotNull(data::signalFor)) {
                        Text(whenText(s.at) + "  ·  " + s.displayTitle, color = dawn.primary)
                    }
                    if (keep != null) Text(keep.stillRings(target.at))
                }
            }, dismissButton = { TextButton(close) { Text(tr(R.string.cancel)) } },
                confirmButton = {
                    Button({
                        close()
                        store.action(tr(R.string.q15_skip_time, whenText(target.at))) { d, wall ->
                            d.skipUpcoming(target, linked, wall)
                        }
                    }) { Text(tr(R.string.skip)) }
                })
        }
        page == "delete" && alarm != null -> Confirm(tr(R.string.confirm_delete_alarm), clockText(alarm.minute),
            tr(R.string.delete), close) {
            store.editBook(tr(R.string.q15_deleted)) { b -> b.copy(alarms = b.alarms.filterNot { it.id == id }) }
        }
        else -> AlertDialog(onDismissRequest = close,
            title = { Text(if (alarm == null) tr(R.string.q15_actions) else clockText(alarm.minute)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (tools) {
                        if (current != null && current.alarm.isNotBlank()) {
                            OptionRow(tr(R.string.q15_awake)) { selected = current; page = "awake" }
                        }
                        OptionRow(tr(R.string.q15_nap)) { page = "nap" }
                        OptionRow(tr(R.string.q15_agenda)) { page = "agenda" }
                        OptionRow(tr(R.string.check16_bedtime)) { page = "check" }
                        OptionRow(tr(R.string.check16_history)) { page = "history" }
                        ToggleRow(tr(R.string.s16_offlast), store.offLast) { store.sortOffLast(it) }
                    } else if (alarm != null) {
                        if (current != null) OptionRow(tr(R.string.skip_once)) { selected = current; page = "skip" }
                        if (data.book.alarms.size < ALARM_LIMIT) OptionRow(tr(R.string.q15_copy)) {
                            close()
                            duplicate(id)
                        }
                        OptionRow(tr(R.string.delete_alarm), danger = true) { page = "delete" }
                    }
                }
            }, confirmButton = { TextButton(close) { Text(tr(R.string.cancel)) } })
    }
}

@Composable
private fun NapPicker(pick: (Int?) -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MINUTE - System.currentTimeMillis() % MINUTE + 50)
            now = System.currentTimeMillis()
        }
    }
    AlertDialog(onDismissRequest = { pick(null) }, title = { Text(tr(R.string.q15_nap)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            for (n in listOf(15, 20, 30, 60)) {
                OptionRow(tr(R.string.duration_minutes, n), (now + n * MINUTE).atZoneOf().format(hm)) { pick(n) }
            }
        }
    }, confirmButton = { TextButton({ pick(null) }) { Text(tr(R.string.cancel)) } })
}

@Composable
private fun Agenda(store: ClockStore, close: () -> Unit, requireNotices: () -> Unit) {
    val data = store.state
    var showSkipped by rememberSaveable { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Slot?>(null) }
    edit?.let { slot ->
        data.book.alarm(slot.alarm)?.let { a ->
            QuickEdit(store, a, { edit = null }, requireNotices, slot)
            return
        }
    }
    var tomorrow by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()
    val pending = remember(data, today) { data.adjustments(System.currentTimeMillis()).filter { it.skipping } }
    val hidden = remember(pending) { pending.flatMap { c -> c.entries.map { it to c } }.toMap() }
    val dates = remember(data, today, showSkipped) {
        val extra = if (showSkipped) hidden.keys.filter {
            it.at.atZoneOf().toLocalDate() < today.plusDays(7)
        }.mapNotNull(data::signalFor) else emptyList()
        (data.agenda(System.currentTimeMillis()) + extra).sortedBy { it.at }.groupBy { it.at.atZoneOf().toLocalDate() }
    }
    val days = dates.filterKeys { !tomorrow || it == today.plusDays(1) }
    AlertDialog(onDismissRequest = close, title = { Text(tr(R.string.q15_agenda)) }, text = {
        Column {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!tomorrow, { tomorrow = false }, { Text(tr(R.string.q15_weekly)) })
                FilterChip(tomorrow, { tomorrow = true }, { Text(tr(R.string.tomorrow)) })
            }
            if (hidden.isNotEmpty()) ToggleRow(tr(R.string.s16_show), showSkipped) { showSkipped = it }
            if (days.isEmpty()) Text(tr(R.string.q15_no_schedule), Modifier.padding(vertical = 24.dp))
            LazyColumn(Modifier.weight(1f, fill = false)) {
                for ((day, rows) in days) {
                    item { Text(widgetDate(day, true), Modifier.padding(top = 12.dp, bottom = 6.dp),
                        color = dawn.primary, fontWeight = FontWeight.Medium) }
                    items(rows) { s ->
                        val a = data.book.alarm(s.alarm)
                        val source = s.groupDay + (a?.carry ?: 0)
                        val omitted = if (s.snoozed) null else hidden.entries.firstOrNull {
                            it.key.alarm == s.alarm && it.key.at == s.at && it.key.day == source
                        }?.value
                        val status = when {
                            omitted != null -> tr(R.string.skip)
                            s.alarm.isBlank() -> null
                            s.snoozed -> tr(R.string.snooze)
                            data.restored.any { it.alarm == s.alarm && it.day == source } -> tr(R.string.q15_restored)
                            a?.skipIfStopped == true -> tr(R.string.backup)
                            a?.rules?.offset(source) != null || data.book.group(s.group)?.rules?.offset(s.groupDay) != null ->
                                tr(R.string.q15_shifted)
                            else -> null
                        }
                        val interactive = if (a == null || s.snoozed || omitted != null) Modifier
                            else Modifier.clickable(onClickLabel = tr(R.string.change_time)) {
                                edit = Slot(a.id, source, s.at)
                            }
                        Row(Modifier.fillMaxWidth().then(interactive).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s.at.atZoneOf().format(hm), color = if (omitted != null) dawn.primary else dawn.onSurface,
                                fontSize = 16.sp, textDecoration = if (omitted == null) null else
                                    androidx.compose.ui.text.style.TextDecoration.LineThrough)
                            Text(listOfNotNull(s.displayTitle, status).distinct().joinToString(" · "),
                                Modifier.weight(1f).padding(start = 16.dp), color = dawn.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val showRestore = omitted != null && (!omitted.group || omitted.entries.firstOrNull {
                                it.at.atZoneOf().toLocalDate() == day
                            }?.alarm == s.alarm)
                            if (showRestore) TextButton({ store.cancelAdjustment(omitted) }) {
                                Text(tr(if (omitted.group) R.string.s16_restore_group else R.string.s16_restore))
                            }
                        }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(close) { Text(tr(R.string.done)) } })
}
