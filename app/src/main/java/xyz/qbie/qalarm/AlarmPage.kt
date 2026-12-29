package xyz.qbie.qalarm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.delay

internal val weekNames get() = List(7) { dayName(it) }

internal fun repeatTitle(days: Int, taiwan: Boolean) = when {
    days == 0 -> tr(R.string.once)
    taiwan -> tr(R.string.taiwan_workdays)
    days == ALL_DAYS -> tr(R.string.daily)
    days == MON_FRI -> tr(R.string.mon_fri)
    days == 96 -> tr(R.string.weekend)
    else -> (if (englishUi) "" else "週") + weekNames.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(if (englishUi) ", " else "、")
}

internal fun remainingText(time: Long, now: Long): String {
    val minutes = (time - now + MINUTE - 1) / MINUTE
    val parts = buildList {
        if (minutes >= 1440) add(tr(R.string.duration_days, minutes / 1440))
        if (minutes / 60 % 24 > 0) add(tr(R.string.duration_hours, minutes / 60 % 24))
        if (minutes % 60 > 0) add(tr(R.string.duration_minutes, minutes % 60))
    }
    return if (parts.isEmpty()) tr(R.string.soon) else tr(R.string.remaining, parts.joinToString(" "))
}

@Composable
private fun NextCard(next: Signal?, adjust: () -> Unit, edit: () -> Unit, tools: () -> Unit) {
    val time = next?.at
    var now by remember(time) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(time) {
        while (time != null) {
            delay(MINUTE - System.currentTimeMillis() % MINUTE + 50)
            now = System.currentTimeMillis()
        }
    }
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(
        listOf(Color(0xFF23314A), Color(0xFF1A2337), Color(0xFF2D2634))), RoundedCornerShape(28.dp))
        .combinedClickable(onClick = edit, onLongClickLabel = tr(R.string.q15_more), onLongClick = tools)
        .padding(start = 20.dp, top = 14.dp, bottom = 16.dp, end = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1.4f)) {
                val title = if (next?.snoozed == true && next.alarm.isNotBlank()) tr(R.string.snooze) else tr(R.string.next_alarm)
                val label = next?.takeIf { it.title.isNotBlank() || it.quickNap }?.displayTitle
                Text(if (label == null) title else "$title · $label", color = dawn.primary,
                    autoSize = TextAutoSize.StepBased(12.sp, 14.sp), lineHeight = 19.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                if (time == null) {
                    Text(tr(R.string.no_alarm), Modifier.padding(top = 6.dp), fontWeight = FontWeight.Medium,
                        autoSize = TextAutoSize.StepBased(16.sp, 24.sp), maxLines = 1)
                } else {
                    Text(time.atZoneOf().format(hm), Modifier.combinedClickable(
                        onClickLabel = tr(if (next.snoozed) R.string.q15_more else R.string.change_time),
                        onClick = adjust, onLongClick = tools).heightIn(min = 48.dp), lineHeight = 54.sp,
                        autoSize = TextAutoSize.StepBased(22.sp, 44.sp),
                        fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
            Sunrise(false, Modifier.weight(.67f).padding(start = 6.dp).height(62.dp))
            IconButton(tools, Modifier.align(Alignment.Top)) {
                Icon(Icons.Rounded.MoreVert, tr(R.string.q15_more), tint = dawn.onSurfaceVariant)
            }
        }
        if (time != null) {
            if (next.note.isNotBlank()) Text(next.note, Modifier.padding(bottom = 4.dp, end = 10.dp),
                fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(dayCaption(time) + "  ·  " + remainingText(time, now),
                color = dawn.onSurfaceVariant, fontSize = 13.sp, lineHeight = 20.sp,
                style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Paragraph))
        }
    }
}

@Composable
internal fun AlarmPage(store: ClockStore, issues: List<SystemIssue>, resolve: (SystemIssue) -> Unit,
    requireNotices: () -> Unit) {
    val data = store.state
    val book = data.book
    var quickTime by rememberSaveable { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var alarmId by rememberSaveable { mutableStateOf<String?>(null) }
    var initialGroup by rememberSaveable { mutableStateOf("") }
    var groupId by rememberSaveable { mutableStateOf<String?>(null) }
    val folded = store.folded
    var menu by rememberSaveable { mutableStateOf<String?>(null) }
    var copyFrom by rememberSaveable { mutableStateOf<String?>(null) }
    val grouped = remember(book.alarms) { book.alarms.sortedBy { it.minute }.groupBy { it.group } }
    val today = LocalDate.now().toEpochDay()
    fun editAlarm(id: String = "", group: String = "") {
        copyFrom = null
        initialGroup = group
        alarmId = id
    }
    val warning = issues.firstOrNull {
        it != SystemIssue.LIVE && (it != SystemIssue.NOTICES || data.nextWall() != null)
    }
    val unknown = data.slots.any {
        val a = book.alarm(it.alarm)
        a != null && a.days != 0 && book.group(a.group)?.taiwan == true &&
            LocalDate.ofEpochDay(it.day - a.carry).year !in TaiwanCalendar.years
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxWidth(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item("next") {
                val next = data.nextAlarm()
                val regular = next?.takeUnless { it.snoozed }?.alarm
                val tools = { menu = "" }
                key(data.savedWall) {
                    NextCard(next, {
                        if (regular == null) tools() else quickTime = regular
                    }, {
                        if (regular == null) tools() else editAlarm(regular)
                    }, tools)
                }
            }
            if (warning != null) item("alert") {
                AlertRow(warning.message) { resolve(warning) }
            }
            if (data.warning.isNotEmpty()) item("warning") {
                AlertRow(warningText(data.warning), true) { store.warn("") }
            }
            if (unknown) item("calendar") {
                Text(tr(R.string.unknown_calendar), color = dawn.error, fontSize = 14.sp)
            }
            items(data.naps, key = { "nap" + it.key }) { nap ->
                Panel {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        val shortNap = nap.alarm.isEmpty()
                        Text(if (shortNap) tr(R.string.q15_nap_set, nap.at.atZoneOf().format(hm))
                            else tr(R.string.snoozed_until, nap.at.atZoneOf().format(hm), nap.displayTitle),
                            Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton({ store.cancelNap(nap.key) }) { Text(tr(if (shortNap) R.string.cancel else R.string.cancel_snooze)) }
                    }
                }
            }
            item("create") {
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ editAlarm() }, Modifier.weight(1f).heightIn(min = 52.dp),
                        enabled = book.alarms.size < ALARM_LIMIT, contentPadding = PaddingValues(8.dp)) {
                        Icon(Icons.Rounded.Add, null)
                        Text(tr(R.string.add_alarm), maxLines = 1, autoSize = TextAutoSize.StepBased(12.sp, 16.sp))
                    }
                    FilledTonalButton({ groupId = "" }, Modifier.weight(1f).heightIn(min = 52.dp),
                        enabled = book.groups.size < GROUP_LIMIT, contentPadding = PaddingValues(8.dp)) {
                        Icon(Icons.Rounded.CreateNewFolder, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr(R.string.add_group), maxLines = 1, autoSize = TextAutoSize.StepBased(12.sp, 16.sp))
                    }
                }
            }
            for (group in book.groups + listOf(null)) {
                val id = group?.id.orEmpty()
                val entries = grouped[id].orEmpty()
                if (group != null) item("group$id") {
                    Column {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).heightIn(min = 54.dp).clickable {
                                store.fold(id)
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (id in folded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                    if (id in folded) tr(R.string.expand) else tr(R.string.collapse), tint = dawn.onSurfaceVariant)
                                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                                    val active = if (group.enabled) entries.count { it.enabled } else 0
                                    Text(group.name + "  ·  " + active + "/" + entries.size, fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val desc = when {
                                        !group.enabled -> tr(R.string.group_off)
                                        group.mutedDay == today -> tr(R.string.muted_today)
                                        today in group.rules.forces -> tr(R.string.forced_today)
                                        group.rules.paused(today) -> tr(R.string.paused)
                                        group.taiwan -> tr(R.string.taiwan_workdays)
                                        else -> ""
                                    }
                                    val summary = buildList {
                                        if (desc.isNotEmpty()) add(desc)
                                        if (group.enabled && id in folded) {
                                            val first = data.slots.firstOrNull { book.alarm(it.alarm)?.group == id }
                                            val nap = data.naps.filter { it.group == id }.minOfOrNull { it.at }
                                            listOfNotNull(first?.at, nap).minOrNull()?.let { add(whenText(it)) }
                                            val backups = entries.count { it.enabled && it.skipIfStopped }
                                            if (backups > 0) add(tr(R.string.q15_backups, backups))
                                        }
                                    }
                                    if (summary.isNotEmpty()) Text(summary.joinToString(" · "), fontSize = 12.sp,
                                        lineHeight = 16.sp, color = dawn.onSurfaceVariant)
                                }
                            }
                            IconButton({ editAlarm(group = id) }, enabled = book.alarms.size < ALARM_LIMIT) {
                                Icon(Icons.Rounded.Add, tr(R.string.add_to_group, group.name), tint = dawn.primary)
                            }
                            IconButton({ groupId = id }) {
                                Icon(Icons.Rounded.Edit, tr(R.string.edit_named_group, group.name), Modifier.size(19.dp),
                                    tint = dawn.onSurfaceVariant)
                            }
                            Switch(group.enabled, { enabled ->
                                store.editBook(tr(if (enabled) R.string.q15_group_on else R.string.q15_group_off)) { current ->
                                    current.copy(groups = current.groups.map {
                                        if (it.id == id) it.copy(enabled = enabled) else it
                                    })
                                }
                                if (enabled) requireNotices()
                            }, Modifier.semantics { contentDescription = tr(R.string.toggle_group, group.name) })
                        }
                    }
                } else if (entries.isNotEmpty() && book.groups.isNotEmpty()) item("ungrouped") {
                    Text(tr(R.string.ungrouped), Modifier.padding(6.dp, 10.dp), fontWeight = FontWeight.SemiBold)
                }
                if (id !in folded) items(entries, key = { "alarm" + it.id }) { a ->
                    val skip = data.skipped.firstOrNull { it.alarm == a.id && it.at > System.currentTimeMillis() }
                    AlarmCard(a, group, data.slots.firstOrNull { it.alarm == a.id }, today, skip,
                        { editAlarm(a.id) }, { quickTime = a.id }, { menu = a.id }, {
                            if (skip != null && !store.restoreSkipped(skip)) context.message(tr(R.string.restore_error))
                        }) { on ->
                        store.editBook(tr(if (on) R.string.q15_on else R.string.q15_off), setOf(a.id)) { current ->
                            current.copy(alarms = current.alarms.map {
                                if (it.id != a.id) it else if (on) it.rearmed() else it.copy(enabled = false)
                            })
                        }
                        if (on) requireNotices()
                    }
                }
            }
        }
        UndoBanner(store, Modifier.align(Alignment.BottomCenter))
    }
    menu?.let { id ->
        AlarmOptions(store, id, { menu = null }, requireNotices) { source ->
            editAlarm()
            copyFrom = source
        }
    }
    quickTime?.let { id ->
        book.alarm(id)?.let { alarm -> QuickEdit(store, alarm, { quickTime = null }, requireNotices) }
    }
    alarmId?.let { id ->
        AlarmEditor(store, book.alarm(id), initialGroup, { alarmId = null }, requireNotices, copyFrom?.let(book::alarm))
    }
    groupId?.let { id ->
        GroupEditor(store, book.group(id), { groupId = null }) { added ->
            if (added != null) editAlarm(group = added)
        }
    }
}

@Composable
internal fun AlertRow(text: String, dismiss: Boolean = false, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = click).heightIn(min = 48.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Rounded.Info, null, tint = dawn.error, modifier = Modifier.size(20.dp))
        Text(text, Modifier.weight(1f), color = dawn.error, fontSize = 14.sp)
        Icon(if (dismiss) Icons.Rounded.Close else Icons.Rounded.ChevronRight,
            if (dismiss) tr(R.string.close_alert) else null, tint = dawn.onSurfaceVariant)
    }
}

@Composable
private fun AlarmCard(a: Alarm, group: Group?, slot: Slot?, today: Long, skipped: Slot?,
    edit: () -> Unit, changeTime: () -> Unit, more: () -> Unit, restore: () -> Unit, set: (Boolean) -> Unit) {
    val time = clockText(a.minute)
    val enabled = a.enabled && group?.enabled != false
    val desc = buildList {
        if (a.skipIfStopped && group != null && a.name != tr(R.string.backup)) add(tr(R.string.backup))
        add(if (a.days != 0 && group?.taiwan == true && a.carry == 1) tr(R.string.taiwan_next)
            else repeatTitle(a.days, group?.taiwan == true))
        if (enabled && skipped == null) {
            if (slot == null) add(tr(R.string.unscheduled))
            else if (a.days == 0 || slot.at.atZoneOf().format(hm) != time ||
                a.rules.pauseTo >= today) add(whenText(slot.at, LocalDate.ofEpochDay(today)))
        }
    }.joinToString("  ·  ")
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = dawn.surface) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).combinedClickable(onClickLabel = tr(R.string.edit_alarm),
                onClick = edit, onLongClickLabel = tr(R.string.q15_more), onLongClick = more)
                .padding(top = 6.dp, end = 8.dp, bottom = 12.dp)
                .alpha(if (enabled) 1f else .72f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(time, modifier = Modifier.combinedClickable(onClickLabel = tr(R.string.change_time),
                        onClick = changeTime, onLongClickLabel = tr(R.string.q15_more), onLongClick = more)
                        .heightIn(min = 48.dp).padding(vertical = 4.dp), fontSize = if (is24h) 33.sp else 27.sp, lineHeight = 40.sp,
                        fontWeight = FontWeight.Medium, maxLines = 1)
                    if (a.name.isNotBlank()) Text(a.name, Modifier.padding(start = 12.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
                if (a.note.isNotBlank()) Text(a.note, Modifier.padding(bottom = 3.dp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                Text(desc, color = dawn.onSurfaceVariant, fontSize = 14.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (skipped != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.q15_skip_time, whenText(skipped.at)), Modifier.weight(1f), color = dawn.primary, fontSize = 13.sp)
                    TextButton(restore) { Text(tr(R.string.undo)) }
                }
            }
            Switch(a.enabled, set, Modifier.semantics { contentDescription = tr(R.string.toggle_alarm, time) },
                enabled = group?.enabled != false)
        }
    }
}
