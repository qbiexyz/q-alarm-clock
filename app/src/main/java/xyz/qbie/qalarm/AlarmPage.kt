package xyz.qbie.qalarm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

internal val weekNames = listOf("一", "二", "三", "四", "五", "六", "日")

internal fun repeatTitle(days: Int, taiwan: Boolean) = when {
    days == 0 -> "單次"
    taiwan -> "台灣上班日"
    days == ALL_DAYS -> "每天"
    days == MON_FRI -> "週一至週五"
    days == 96 -> "週末"
    else -> "週" + weekNames.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString("、")
}

internal fun remainingText(time: Long, now: Long): String {
    val minutes = (time - now + MINUTE - 1) / MINUTE
    val parts = buildList {
        if (minutes >= 1440) add("${minutes / 1440} 天")
        if (minutes / 60 % 24 > 0) add("${minutes / 60 % 24} 小時")
        if (minutes % 60 > 0) add("${minutes % 60} 分")
    }
    return if (parts.isEmpty()) "即將響鈴" else parts.joinToString(" ") + "後"
}

@Composable
private fun NextCard(next: Signal?) {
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
        .padding(start = 22.dp, top = 20.dp, bottom = 20.dp, end = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1.4f)) {
                val title = if (next?.snoozed == true) "貪睡" else "下一個鬧鐘"
                val label = next?.title?.takeIf { it != "鬧鐘" }
                Text(if (label == null) title else "$title · $label", fontSize = 14.sp, color = dawn.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                if (time == null) {
                    Text("尚未設定", Modifier.padding(top = 6.dp), fontWeight = FontWeight.Medium,
                        autoSize = TextAutoSize.StepBased(16.sp, 24.sp), maxLines = 1)
                } else {
                    Text(time.atZoneOf().format(hm), lineHeight = 54.sp,
                        autoSize = TextAutoSize.StepBased(22.sp, 44.sp),
                        fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
            Sunrise(false, Modifier.weight(1f).height(76.dp))
        }
        if (time != null) {
            if (next.note.isNotBlank()) Text(next.note, Modifier.padding(bottom = 4.dp, end = 10.dp),
                fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(whenText(time).substringBefore(" ") + "  ·  " + remainingText(time, now),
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
    var folded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val grouped = remember(book.alarms) { book.alarms.sortedBy { it.minute }.groupBy { it.group } }
    val today = LocalDate.now().toEpochDay()
    fun editAlarm(id: String = "", group: String = "") {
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
            item("next") { key(data.savedWall) { NextCard(data.nextAlarm()) } }
            if (warning != null) item("alert") {
                AlertRow(warning.message) { resolve(warning) }
            }
            if (data.warning.isNotEmpty()) item("warning") {
                AlertRow(data.warning, true) { store.warn("") }
            }
            if (unknown) item("calendar") {
                Text("2025–2027 年以外暫依週一至週五", color = dawn.error, fontSize = 14.sp)
            }
            items(data.naps, key = { "nap" + it.key }) { nap ->
                Panel {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("貪睡至 ${nap.at.atZoneOf().format(hm)}  ·  ${nap.title}",
                            Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton({ store.cancelNap(nap.key) }) { Text("取消貪睡") }
                    }
                }
            }
            item("create") {
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ editAlarm() }, Modifier.weight(1f).heightIn(min = 52.dp),
                        enabled = book.alarms.size < ALARM_LIMIT, contentPadding = PaddingValues(8.dp)) {
                        Icon(Icons.Rounded.Add, null)
                        Text("新增鬧鐘", fontSize = 16.sp)
                    }
                    FilledTonalButton({ groupId = "" }, Modifier.weight(1f).heightIn(min = 52.dp),
                        enabled = book.groups.size < GROUP_LIMIT, contentPadding = PaddingValues(8.dp)) {
                        Icon(Icons.Rounded.CreateNewFolder, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("新增群組", fontSize = 16.sp)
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
                                folded = if (id in folded) folded - id else folded + id
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (id in folded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                    if (id in folded) "展開" else "收合", tint = dawn.onSurfaceVariant)
                                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                                    Text(group.name + "  ·  " + entries.size, fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val desc = when {
                                        !group.enabled -> "整組已關閉"
                                        group.mutedDay == today -> "今天不再響"
                                        today in group.rules.forces -> "今天指定響鈴"
                                        group.rules.paused(today) -> "暫停中"
                                        group.taiwan -> "台灣上班日"
                                        else -> ""
                                    }
                                    if (desc.isNotEmpty()) Text(desc, fontSize = 12.sp, color = dawn.onSurfaceVariant)
                                }
                            }
                            IconButton({ editAlarm(group = id) }, enabled = book.alarms.size < ALARM_LIMIT) {
                                Icon(Icons.Rounded.Add, "在${group.name}新增鬧鐘", tint = dawn.primary)
                            }
                            IconButton({ groupId = id }) {
                                Icon(Icons.Rounded.Edit, "編輯${group.name}", Modifier.size(19.dp),
                                    tint = dawn.onSurfaceVariant)
                            }
                            Switch(group.enabled, { enabled ->
                                store.changeBook { current ->
                                    current.copy(groups = current.groups.map {
                                        if (it.id == id) it.copy(enabled = enabled) else it
                                    })
                                }
                                if (enabled) requireNotices()
                            }, Modifier.semantics { contentDescription = "開關${group.name}群組" })
                        }
                    }
                } else if (entries.isNotEmpty() && book.groups.isNotEmpty()) item("ungrouped") {
                    Text("未分組", Modifier.padding(6.dp, 10.dp), fontWeight = FontWeight.SemiBold)
                }
                if (id !in folded) items(entries, key = { "alarm" + it.id }) { a ->
                    val skip = data.skipped.firstOrNull { it.alarm == a.id && it.at > System.currentTimeMillis() }
                    AlarmCard(a, group, data.slots.firstOrNull { it.alarm == a.id }, today, skip,
                        { editAlarm(a.id) }, { quickTime = a.id }, {
                            if (skip != null && !store.restoreSkipped(skip)) context.message("時間已過或排程已變更")
                        }) { on ->
                        store.changeBook(setOf(a.id)) { current ->
                            current.copy(alarms = current.alarms.map {
                                if (it.id != a.id) it else if (on) it.rearmed() else it.copy(enabled = false)
                            })
                        }
                        if (on) requireNotices()
                    }
                }
            }
        }
    }
    quickTime?.let { id ->
        book.alarm(id)?.let { alarm ->
            AlarmDial(alarm, book.group(alarm.group), data.skipped, { quickTime = null }) { minute ->
                quickTime = null
                if (minute != alarm.minute) {
                    store.changeBook { current ->
                        current.copy(alarms = current.alarms.map { a ->
                            if (a.id != id) a else a.withTime(minute, java.time.ZonedDateTime.now())
                        })
                    }
                    if (alarm.enabled) requireNotices()
                }
            }
        }
    }
    alarmId?.let { id ->
        AlarmEditor(store, book.alarm(id), initialGroup, { alarmId = null }, requireNotices)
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
            if (dismiss) "關閉提醒" else null, tint = dawn.onSurfaceVariant)
    }
}

@Composable
private fun AlarmCard(a: Alarm, group: Group?, slot: Slot?, today: Long, skipped: Slot?,
    edit: () -> Unit, changeTime: () -> Unit, restore: () -> Unit, set: (Boolean) -> Unit) {
    val time = clockText(a.minute)
    val enabled = a.enabled && group?.enabled != false
    val desc = buildList {
        if (a.skipIfStopped && group != null) add("備用")
        add(if (a.days != 0 && group?.taiwan == true && a.carry == 1) "台灣上班日隔天"
            else repeatTitle(a.days, group?.taiwan == true))
        if (enabled && skipped == null) {
            if (slot == null) add("未排程")
            else if (a.days == 0 || slot.at.atZoneOf().format(hm) != time ||
                a.rules.pauseTo >= today) add(whenText(slot.at, LocalDate.ofEpochDay(today)))
        }
    }.joinToString("  ·  ")
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = dawn.surface) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClickLabel = "編輯鬧鐘", onClick = edit)
                .padding(top = 6.dp, end = 8.dp, bottom = 12.dp)
                .alpha(if (enabled) 1f else .72f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(time, modifier = Modifier.clickable(onClickLabel = "調整時間", onClick = changeTime)
                        .heightIn(min = 48.dp).padding(vertical = 4.dp), fontSize = 33.sp, lineHeight = 40.sp,
                        fontWeight = FontWeight.Medium, maxLines = 1)
                    if (a.name.isNotBlank()) Text(a.name, Modifier.padding(start = 12.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
                if (a.note.isNotBlank()) Text(a.note, Modifier.padding(bottom = 3.dp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                Text(desc, color = dawn.onSurfaceVariant, fontSize = 14.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (skipped != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("本次已略過", color = dawn.primary, fontSize = 14.sp)
                    TextButton(restore) { Text("復原") }
                }
            }
            Switch(a.enabled, set, Modifier.semantics { contentDescription = "開關$time 鬧鐘" },
                enabled = group?.enabled != false)
        }
    }
}
