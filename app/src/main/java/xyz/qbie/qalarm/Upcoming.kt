package xyz.qbie.qalarm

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZonedDateTime

internal fun ClockStore.cancelAdjustment(c: OccurrenceChange) {
    action(tr(R.string.s16_restored)) { current, wall -> current.revert(c, wall) }
}

internal fun ClockStore.toggleSchedule(id: String, group: Boolean, on: Boolean) {
    val label = if (group) {
        if (on) R.string.q15_group_on else R.string.q15_group_off
    } else if (on) R.string.q15_on else R.string.q15_off
    editBook(tr(label), if (group) emptySet() else setOf(id)) { b ->
        if (group) b.copy(groups = b.groups.map { if (it.id == id) it.copy(enabled = on) else it })
        else b.copy(alarms = b.alarms.map {
            if (it.id != id) it else if (on) it.rearmed() else it.copy(enabled = false)
        })
    }
}

private fun OccurrenceChange.actionLabel() = tr(when (kind) {
    Kind.SKIP, Kind.SINGLE, Kind.BATCH -> if (group) R.string.s16_restore_group else R.string.s16_restore
    Kind.PAUSE -> R.string.resume
    Kind.MUTE -> R.string.unmute_today
    Kind.MOVE -> R.string.clear_change
})

internal fun OccurrenceChange.caption(): String {
    val stamp = entries.firstOrNull()?.let { whenText(it.at) } ?: shortDay(LocalDate.ofEpochDay(day))
    return when {
        skipping -> tr(if (group) R.string.s16_batch else R.string.q15_skip_time, stamp)
        kind == Kind.PAUSE -> tr(R.string.vacation) + " · " + stamp + " – " + shortDay(LocalDate.ofEpochDay(end))
        kind == Kind.MUTE -> tr(R.string.muted_today)
        group -> tr(R.string.s16_moved_group, stamp)
        else -> tr(R.string.s16_moved, stamp)
    }
}

@Composable
internal fun ChangeLine(change: OccurrenceChange, store: ClockStore) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(change.caption(), Modifier.weight(1f), fontSize = 13.sp, lineHeight = 18.sp, color = dawn.primary)
        TextButton({ store.cancelAdjustment(change) }) { Text(change.actionLabel(), fontSize = 13.sp) }
    }
}

@Composable
internal fun ChangesDialog(store: ClockStore, changes: List<OccurrenceChange>, close: () -> Unit) {
    val book = store.state.book
    AlertDialog(onDismissRequest = close, title = { Text(tr(R.string.s16_recent)) }, text = {
        if (changes.isEmpty()) Text(tr(R.string.s16_empty))
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(changes) { c ->
                val a = book.alarm(c.id)
                val title = if (c.group) book.group(c.id)?.name else a?.let { clockText(it.minute) + " " + it.name }
                Column {
                    Text(title.orEmpty(), fontWeight = FontWeight.Medium)
                    if (c.group && c.entries.size > 1) {
                        Text(ringTimes(c.entries.map { it.at }, c.entries.first().at), fontSize = 13.sp)
                    }
                    ChangeLine(c, store)
                }
            }
        }
    }, confirmButton = { TextButton(close) { Text(tr(R.string.done)) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OffSheet(store: ClockStore, id: String, group: Boolean, changes: List<OccurrenceChange>, close: () -> Unit) {
    // Pin the displayed occurrence until confirmation, including an overnight batch.
    val data = remember { store.state }
    val wall = remember { System.currentTimeMillis() }
    val scheduled = data.slots.firstOrNull { if (group) data.book.alarm(it.alarm)?.group == id else it.alarm == id }
    val prior = remember { changes.firstOrNull {
        it.id == id && it.group == group && it.skipping &&
            it.entries.first().at < (scheduled?.at ?: Long.MAX_VALUE)
    } }
    val rows = remember {
        prior?.entries ?: if (group) data.nextBatch(id, wall) else data.slots.filter { it.alarm == id }
    }
    fun skip(d: ClockData, now: Long): ClockData? = when {
        group -> d.skipBatch(id, rows, now)
        else -> rows.singleOrNull()?.let { d.skipDate(it, now) }
    }
    val preview = remember { if (prior == null) skip(data, wall) else null }
    val next = preview?.slots?.firstOrNull { if (group) data.book.alarm(it.alarm)?.group == id else it.alarm == id }
    val retained = if (!group && prior == null) rows.firstOrNull()?.let(data::signalFor)?.let {
        data.keepAfter(it, emptyList())?.stillRings(it.at)
    } else null
    val title = if (group) data.book.group(id)?.name else null
    val sheet = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    ModalBottomSheet(onDismissRequest = close, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)
            .navigationBarsPadding().padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr(if (group) R.string.s16_turn_group else R.string.s16_turn_off) +
                if (title == null) "" else " · $title", fontSize = 21.sp, fontWeight = FontWeight.Medium)
            Column(Modifier.fillMaxWidth().heightIn(max = 210.dp).verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (s in rows) Text(whenText(s.at) + "  ·  " + data.signalFor(s)?.displayTitle.orEmpty())
            }
            if (prior != null) {
                Button({ close(); store.cancelAdjustment(prior) }, Modifier.fillMaxWidth()) { Text(prior.actionLabel()) }
            } else if (preview != null) {
                retained?.let { Text(it, fontSize = 14.sp, color = dawn.onSurfaceVariant) }
                if (next != null) Text(tr(R.string.s16_next, whenText(next.at)), color = dawn.onSurfaceVariant,
                    fontSize = 14.sp)
                Button({
                    close()
                    store.action(tr(if (group) R.string.s16_batch else R.string.q15_skip_time, whenText(rows.first().at))) { d, now ->
                        if (d.book != data.book || d.skipped != data.skipped) null else skip(d, now)
                    }
                }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(tr(if (group) R.string.s16_skip_group else R.string.s16_skip))
                }
            }
            OutlinedButton({ close(); store.toggleSchedule(id, group, false) },
                Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(tr(if (group) R.string.s16_indef_group else R.string.s16_indefinite))
            }
            TextButton(close, Modifier.fillMaxWidth()) { Text(tr(R.string.cancel)) }
        }
    }
}

@Composable
internal fun GroupCopy(store: ClockStore, source: Group, close: () -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    val book = store.state.book
    val allowed = book.groups.size < GROUP_LIMIT && book.alarms.size +
        book.alarms.count { it.group == source.id } <= ALARM_LIMIT
    TextButton({ show = true }, Modifier.fillMaxWidth(), enabled = allowed) { Text(tr(R.string.s16_copy)) }
    if (!show) return
    var name by rememberSaveable { mutableStateOf(tr(R.string.s16_copy_name, source.name.take(32))) }
    val duplicate = book.groups.any { it.name == name.trim() }
    AlertDialog(onDismissRequest = { show = false }, title = { Text(tr(R.string.s16_copy)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(name, { name = it.take(40) }, label = { Text(tr(R.string.group_name)) },
                singleLine = true, isError = duplicate)
            Text(tr(if (duplicate) R.string.group_duplicate else R.string.s16_copy_hint))
        }
    }, confirmButton = {
        Button({
            store.action(tr(R.string.s16_copy_done)) { data, wall ->
                data.book.cloneGroup(source.id, name, ZonedDateTime.now())?.let { data.updated(it, wall) }
            }
            close()
        }, enabled = !duplicate && name.isNotBlank()) { Text(tr(R.string.s16_copy)) }
    }, dismissButton = { TextButton({ show = false }) { Text(tr(R.string.cancel)) } })
}
