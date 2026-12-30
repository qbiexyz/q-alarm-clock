package xyz.qbie.qalarm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@Composable
internal fun AlarmHistory(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var rows by remember { mutableStateOf<List<AlarmEntry>?>(null) }
    var error by remember { mutableStateOf(false) }
    var clear by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            historyRevision.collect {
                rows = context.readAlarmHistory()
                error = rows == null
            }
        }
    }
    val days = remember(rows) { rows.orEmpty().groupBy { it.time.atZoneOf().toLocalDate() } }
    val clock = remember(is24h, englishUi) {
        DateTimeFormatter.ofPattern(when {
            is24h -> "HH:mm:ss"
            englishUi -> "h:mm:ss a"
            else -> "a h:mm:ss"
        }, uiLocale)
    }
    CheckPage(tr(R.string.check16_history), close, {
        if (days.isNotEmpty()) IconButton({ clear = true }) {
            Icon(Icons.Rounded.DeleteOutline, tr(R.string.check16_clear))
        }
    }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(tr(R.string.check16_history_hint), Modifier.padding(bottom = 8.dp), fontSize = 14.sp,
                    lineHeight = 21.sp, color = dawn.onSurfaceVariant)
            }
            if (days.isEmpty()) item {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    when {
                        error -> Text(tr(R.string.check16_read_error), color = dawn.error)
                        rows == null -> CircularProgressIndicator()
                        else -> Text(tr(R.string.check16_empty), color = dawn.onSurfaceVariant)
                    }
                }
            }
            for ((day, entries) in days) {
                item {
                    Text(widgetDate(day, true), Modifier.padding(vertical = 6.dp).semantics { heading() },
                        color = dawn.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                items(entries) { entry ->
                    Panel {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(tr(entry.event.label), Modifier.weight(1f).padding(end = 10.dp),
                                    fontWeight = FontWeight.Medium, fontSize = 16.sp)
                                Text(entry.time.atZoneOf().format(clock), fontSize = 14.sp, color = dawn.onSurfaceVariant)
                            }
                            val title = if (entry.quickNap) tr(R.string.q15_nap) else entry.title.ifBlank { tr(R.string.alarm) }
                            val original = ringTimes(listOf(entry.scheduled), entry.time)
                            Text("$original  ·  $title", fontSize = 14.sp, color = dawn.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (entry.event == AlarmEvent.RING) {
                                val output = if (entry.route.isBlank()) tr(R.string.check16_unavailable)
                                    else localizedRoute(entry.route).takeUnless { it == tr(R.string.test_retry) }
                                        ?: tr(R.string.check16_other)
                                Text(tr(R.string.check16_output, output), fontSize = 14.sp, color = dawn.primary)
                            }
                        }
                    }
                }
            }
        }
    }
    if (clear) Confirm(tr(R.string.check16_clear_title), tr(R.string.check16_clear_hint),
        tr(R.string.delete), { clear = false }) {
        scope.launch {
            if (!context.clearAlarmHistory()) context.message(tr(R.string.check16_clear_error))
        }
    }
}
