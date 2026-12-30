package xyz.qbie.qalarm

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.ZoneId
import kotlinx.coroutines.delay

@Composable
internal fun CheckPage(title: String, close: () -> Unit, action: @Composable () -> Unit = {},
    content: @Composable () -> Unit) {
    Dialog(onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = dawn.background) {
            Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(10.dp, 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.back)) }
                    Text(title, Modifier.weight(1f).semantics { heading() }, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, autoSize = TextAutoSize.StepBased(15.sp, 22.sp))
                    action()
                }
                Box(Modifier.widthIn(max = 580.dp).fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                    content()
                }
            }
        }
    }
}

internal data class Overnight(val until: Long, val alarms: List<Signal>, val skipped: List<Slot>)

internal fun ClockData.overnight(now: Long, zone: ZoneId = ZoneId.systemDefault()): Overnight {
    // After midnight check this morning, including DST and changes for just one date.
    val local = now.atZoneOf(zone)
    val date = if (local.hour < 12) local.toLocalDate() else local.toLocalDate().plusDays(1)
    val noon = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    return Overnight(noon, agenda(now, zone).filter { it.at < noon },
        pendingSkips(now, zone).values.filter { it.at < noon }.sortedBy { it.at })
}

@Composable
internal fun BedtimeCheck(store: ClockStore, issues: List<SystemIssue>, resolve: (SystemIssue) -> Unit,
    close: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(MINUTE - now % MINUTE + 50)
            }
        }
    }
    val data = store.state
    val schedule = remember(data, now) { data.overnight(now) }
    val first = schedule.alarms.firstOrNull()
    val level = currentAlarmLevel()
    val full = SystemIssue.FULL !in issues && store.notices.fullScreen
    var expanded by rememberSaveable { mutableStateOf(false) }
    CheckPage(tr(R.string.check16_bedtime), close) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Panel {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(tr(R.string.check16_until, whenText(schedule.until)), color = dawn.primary,
                            fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        if (first == null) {
                            Text(tr(R.string.q15_no_schedule), fontSize = 20.sp)
                            data.nextAlarm()?.takeIf { it.at >= schedule.until }?.let {
                                Text(tr(R.string.q15_set_at, whenText(it.at)), color = dawn.onSurfaceVariant)
                            }
                        } else {
                            Text(whenText(first.at), maxLines = 1, fontWeight = FontWeight.Medium,
                                autoSize = TextAutoSize.StepBased(18.sp, 30.sp))
                            Text(first.displayTitle + " · " + remainingText(first.at, now),
                                color = dawn.onSurfaceVariant, fontSize = 15.sp)
                        }
                        if (schedule.skipped.isNotEmpty()) {
                            Text(tr(R.string.q15_skip_time, ringTimes(schedule.skipped.map { it.at }, now)),
                                fontSize = 14.sp, color = dawn.onSurfaceVariant, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (schedule.alarms.size > 1) {
                        TextButton({ expanded = !expanded }, Modifier.padding(horizontal = 6.dp)) {
                            Text(if (expanded) tr(R.string.check16_less)
                                else tr(R.string.check16_more, schedule.alarms.size - 1))
                        }
                    }
                }
            }
            if (expanded) items(schedule.alarms.drop(1)) { item ->
                val backup = data.book.alarm(item.alarm)?.skipIfStopped == true && !item.snoozed
                val parts = listOfNotNull(whenText(item.at), item.displayTitle,
                    if (backup) tr(R.string.backup) else null)
                Text(parts.joinToString("  ·  "), Modifier.padding(horizontal = 12.dp),
                    color = dawn.onSurfaceVariant, fontSize = 15.sp)
            }
            item {
                Panel {
                    OptionRow(tr(R.string.alarm_volume),
                        if (level.muted) tr(R.string.muted) else "${level.volume} / ${level.max}",
                        danger = level.muted) { resolve(SystemIssue.VOLUME) }
                    if (store.scheduleFailed || SystemIssue.SCHEDULE in issues) {
                        OptionRow(SystemIssue.SCHEDULE.message, danger = true) { resolve(SystemIssue.SCHEDULE) }
                    }
                    PermissionCheck(tr(R.string.check16_exact), SystemIssue.EXACT.takeIf {
                        it in issues || !store.exact
                    }, resolve)
                    PermissionCheck(tr(R.string.check16_notifications),
                        issues.firstOrNull { it == SystemIssue.NOTICES || it == SystemIssue.PRIORITY }, resolve)
                    PermissionCheck(tr(R.string.check16_full), SystemIssue.FULL.takeUnless { full }, resolve)
                }
            }
            item {
                Panel {
                    if (first != null) {
                        // Snoozes retain their original tone even if the group sound has since changed.
                        TonePreview(store, Alarm(id = first.key, minute = 0, tone = first.tone))
                    }
                    OptionRow(tr(R.string.speaker_test), icon = Icons.AutoMirrored.Rounded.VolumeUp) {
                        context.startActivity(Intent(context, ProbeActivity::class.java))
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionCheck(label: String, issue: SystemIssue?, resolve: (SystemIssue) -> Unit) {
    if (issue != null) {
        OptionRow(issue.message, danger = true) { resolve(issue) }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 15.sp)
            Icon(Icons.Rounded.CheckCircle, tr(R.string.check16_allowed), Modifier.size(20.dp), tint = dawn.primary)
        }
    }
}
