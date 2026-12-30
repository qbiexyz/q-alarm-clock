package xyz.qbie.qalarm

import android.content.ClipData
import android.content.ClipboardManager
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
internal fun CopyClockButton(label: String, text: () -> String) {
    val context = LocalContext.current
    IconButton(onClick = {
        // Android 13+ supplies its own confirmation. Only report an error here.
        runCatching {
            val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text()))
        }.onFailure { context.message(tr(R.string.tools16_copy_failed)) }
    }) {
        Icon(Icons.Rounded.ContentCopy, label, modifier = Modifier.size(20.dp))
    }
}

private fun lapLabel(rank: LapRank) = when (rank) {
    LapRank.FASTEST -> tr(R.string.tools14_fastest)
    LapRank.SLOWEST -> tr(R.string.tools14_slowest)
    LapRank.NORMAL -> ""
}

@Composable
internal fun StopwatchPage(watch: Watch, onChange: (Watch) -> Unit) {
    val running = watch.start != 0L
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val results = remember(watch.laps) { LapResults(watch) }
    val splits = results.splits
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val sideBySide = maxHeight < 380.dp && maxWidth >= 500.dp
        val dialSize = if (sideBySide) (maxHeight - 24.dp).coerceIn(156.dp, minOf(264.dp, maxWidth * .4f))
            else (maxHeight * .49f).coerceIn(210.dp, 320.dp)
                .coerceAtMost((maxWidth - 40.dp).coerceAtLeast(120.dp))
        Row(Modifier.widthIn(max = if (sideBySide) 840.dp else 560.dp).fillMaxWidth().fillMaxHeight(),
            verticalAlignment = if (sideBySide) Alignment.CenterVertically else Alignment.Top) {
            if (sideBySide) WatchDial(watch, Modifier.padding(start = 20.dp).size(dialSize))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    if (!sideBySide) {
                        WatchDial(watch, Modifier.size(dialSize))
                        Spacer(Modifier.height(24.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilledTonalButton(
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            enabled = if (running) splits.size < MAX_LAPS else watch.elapsed > 0,
                            onClick = {
                                when {
                                    running -> onChange(watch.lap(SystemClock.elapsedRealtime()))
                                    splits.isNotEmpty() -> confirmReset = true
                                    else -> onChange(Watch())
                                }
                            },
                        ) {
                            Text(tr(if (running) R.string.tools14_lap else R.string.tools14_reset), fontSize = 17.sp)
                        }
                        Button(
                            onClick = { onChange(watch.toggle(SystemClock.elapsedRealtime())) },
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(
                                tr(when {
                                    running -> R.string.tools14_pause
                                    watch.elapsed > 0 -> R.string.tools14_resume
                                    else -> R.string.tools14_start
                                }),
                                fontSize = 17.sp,
                            )
                        }
                    }
                    if (splits.size >= MAX_LAPS) {
                        Text(tr(R.string.tools14_lap_limit, MAX_LAPS), Modifier.padding(top = 16.dp))
                    }
                }
                if (splits.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(Modifier.weight(.8f), verticalAlignment = Alignment.CenterVertically) {
                                Text(tr(R.string.tools14_lap), Modifier.weight(1f, fill = false))
                                CopyClockButton(tr(R.string.tools16_copy_laps)) {
                                    results.report(tr(R.string.tools14_lap), tr(R.string.tools14_lap_time),
                                        tr(R.string.tools14_total), ::lapLabel)
                                }
                            }
                            Text(tr(R.string.tools14_lap_time), Modifier.weight(1f), textAlign = TextAlign.End)
                            Text(tr(R.string.tools14_total), Modifier.weight(1f), textAlign = TextAlign.End)
                        }
                    }
                    items(splits.size, key = { "lap-${splits.size - it}" }) { offset ->
                        val index = splits.lastIndex - offset
                        val colors = MaterialTheme.colorScheme
                        val rank = results.rank(index)
                        val color = when (rank) {
                            LapRank.FASTEST -> colors.primary
                            LapRank.SLOWEST -> colors.error
                            LapRank.NORMAL -> colors.onBackground
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(.8f)) {
                                Text((index + 1).toString(), color = color)
                                if (rank != LapRank.NORMAL) {
                                    Text(lapLabel(rank), color = color, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            LapTime(splits[index], Modifier.weight(1f), color)
                            LapTime(watch.laps[index], Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    if (confirmReset) {
        ConfirmRemoval(tr(R.string.tools14_reset_stopwatch), tr(R.string.tools14_clear_laps, splits.size),
            tr(R.string.tools14_reset),
            onCancel = { confirmReset = false },
            onConfirm = { confirmReset = false; onChange(Watch()) },
        )
    }
}

@Composable
private fun LapTime(ms: Long, modifier: Modifier, color: Color) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterEnd) {
        val digits = stopwatchDigits(ms)
        val size = with(LocalDensity.current) {
            minOf(16.sp.toDp(), maxWidth / (digits.length * .64f)).toSp()
        }
        Text(digits, fontFamily = FontFamily.Monospace, fontSize = size, letterSpacing = 0.sp, color = color)
    }
}

@Composable
private fun WatchDial(watch: Watch, modifier: Modifier) {
    var now by remember(watch.start) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(watch.start) {
        if (watch.start > 0) {
            while (true) withFrameMillis { now = SystemClock.elapsedRealtime() }
        }
    }
    val elapsed = watch.elapsedAt(now)
    val digits = stopwatchDigits(elapsed)
    // Only the elapsed digits and hand are frame-driven. Localized text can
    // be reused until the user takes a lap, pauses or switches language.
    val status = remember(watch.start, watch.elapsed, englishUi) {
        tr(when {
            watch.start > 0 -> R.string.tools14_running
            watch.elapsed > 0 -> R.string.tools14_paused
            else -> R.string.tools14_ready
        })
    }
    val currentLap = remember(watch.laps.size, englishUi) {
        if (watch.laps.size in 1 until MAX_LAPS) tr(R.string.tools14_current_lap, watch.laps.size + 1)
        else null
    }
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val rail = MaterialTheme.colorScheme.outlineVariant
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 4.dp.toPx()
            val top = Offset(stroke, stroke)
            val bounds = Size(size.width - stroke * 2, size.height - stroke * 2)
            val angle = (elapsed % 60_000L) * .006f
            drawArc(rail, -90f, 360f, false, top, bounds, style = Stroke(stroke))
            drawArc(accent, -90f, angle, false, top, bounds, style = Stroke(stroke, cap = StrokeCap.Round))
            repeat(60) { i ->
                val major = i % 5 == 0
                rotate(i * 6f) {
                    drawLine(
                        if (major) muted else rail, Offset(center.x, 12.dp.toPx()),
                        Offset(center.x, (if (major) 22.dp else 17.dp).toPx()),
                        if (major) 2.dp.toPx() else 1.dp.toPx(), StrokeCap.Round,
                    )
                }
            }
            rotate(angle) { drawCircle(accent, 4.dp.toPx(), Offset(center.x, stroke)) }
        }
        // Fit the dial in physical space, then use Android's nonlinear font conversion.
        val density = LocalDensity.current
        val font = (maxWidth - 58.dp).coerceAtLeast(20.dp) / ((digits.length - .8f) * .62f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(status, color = muted, style = MaterialTheme.typography.labelLarge)
            Text(
                buildAnnotatedString {
                    append(digits.dropLast(3))
                    withStyle(SpanStyle(color = accent, fontSize = with(density) { (font * .66f).toSp() })) {
                        append(digits.takeLast(3))
                    }
                },
                fontFamily = FontFamily.Monospace, fontSize = with(density) { font.toSp() },
                lineHeight = with(density) { (font * 1.2f).toSp() },
                letterSpacing = 0.sp, maxLines = 1,
            )
            if (currentLap != null) Text(currentLap, color = muted, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun TimerPage(
    timers: List<TimerItem>,
    presets: List<TimerPreset>,
    canSchedule: Boolean,
    onTimers: (List<TimerItem>) -> Unit,
    onPresets: (List<TimerPreset>) -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val showEditor = adding || timers.isEmpty()
    val scroll = rememberLazyListState()
    val focus = LocalFocusManager.current
    fun start(label: String, seconds: Int) {
        if (!canSchedule || timers.size >= MAX_TIMERS) return
        focus.clearFocus()
        val timer = TimerItem.start(label, seconds, SystemClock.elapsedRealtime())
        onTimers(listOf(timer) + timers)
        adding = false
        scroll.requestScrollToItem(0)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = scroll,
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().imePadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (showEditor) {
                item(key = "editor") {
                    TimerEditor(
                        presets, onPresets, canSchedule, onStart = ::start,
                        onClose = if (timers.isEmpty()) null else ({ adding = false }),
                    )
                }
            } else {
                item(key = "add") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            pluralStringResource(R.plurals.tools14_timer_count, timers.size, timers.size),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        FilledTonalButton(
                            onClick = { adding = true }, enabled = timers.size < MAX_TIMERS,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(if (timers.size >= MAX_TIMERS) tr(R.string.tools14_timer_limit, MAX_TIMERS)
                                else tr(R.string.tools14_add_timer))
                        }
                    }
                }
            }
            if (showEditor) {
                item(key = "presets") {
                    TimerPresets(presets, onPresets, canStart = canSchedule && timers.size < MAX_TIMERS) {
                        start(it.label, it.seconds)
                    }
                }
            }
            items(timers, key = { it.id }) { timer ->
                TimerRow(timer, canSchedule, onChange = { replacement ->
                    if (replacement != timer) onTimers(timers.map { if (it.id == timer.id) replacement else it })
                }, onDelete = { deleteId = timer.id })
            }
            if (!showEditor) {
                item(key = "presets") {
                    TimerPresets(presets, onPresets, canStart = canSchedule && timers.size < MAX_TIMERS) {
                        start(it.label, it.seconds)
                    }
                }
            }
        }
    }
    val target = timers.find { it.id == deleteId }
    if (target != null) {
        ConfirmRemoval(tr(R.string.tools14_delete_timer),
            tr(R.string.tools14_remove_timer, target.label.ifBlank { tr(R.string.tools14_timer) }),
            tr(R.string.tools14_delete),
            onCancel = { deleteId = null },
            onConfirm = { deleteId = null; onTimers(timers.filterNot { it.id == target.id }) },
        )
    }
}

@Composable
private fun TimerEditor(
    presets: List<TimerPreset>,
    onPresets: (List<TimerPreset>) -> Unit,
    canSchedule: Boolean,
    onStart: (String, Int) -> Unit,
    onClose: (() -> Unit)?,
) {
    var hour by rememberSaveable { mutableStateOf("") }
    var minute by rememberSaveable { mutableStateOf("") }
    var second by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    val seconds = inputSeconds(hour, minute, second)
    val invalidPart = (minute.toIntOrNull() ?: 0) > 59 || (second.toIntOrNull() ?: 0) > 59
    val preset = seconds?.let { TimerPreset(it, name.trim()) }
    val saved = preset != null && preset in presets
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (onClose != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.tools14_add_timer), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onClose) { Text(tr(R.string.tools14_cancel)) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TimeField(tr(R.string.tools14_hours), hour, 99, Modifier.weight(1f)) { hour = it }
            TimeField(tr(R.string.tools14_minutes), minute, 59, Modifier.weight(1f)) { minute = it }
            TimeField(tr(R.string.tools14_seconds), second, 59, Modifier.weight(1f)) { second = it }
        }
        if (invalidPart) {
            Text(tr(R.string.tools14_invalid_time), color = MaterialTheme.colorScheme.error)
        }
        OutlinedTextField(
            value = name, onValueChange = {
                if (it.length <= MAX_TIMER_NAME) name = it.filterNot(Char::isISOControl)
            },
            label = { Text(tr(R.string.tools14_timer_name)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
                enabled = preset != null && !saved && presets.size < MAX_PRESETS,
                onClick = { if (preset != null) onPresets((presets + preset).sortedBy { it.seconds }) },
                modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text(tr(when {
                    saved -> R.string.tools14_saved
                    presets.size >= MAX_PRESETS -> R.string.tools14_full
                    else -> R.string.tools14_save
                }))
            }
            Button(
                enabled = canSchedule && seconds != null, onClick = { if (seconds != null) onStart(name, seconds) },
                modifier = Modifier.weight(1.25f).heightIn(min = 54.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) { Text(tr(R.string.tools14_start_timer), fontSize = 17.sp) }
        }
    }
}

@Composable
private fun TimeField(label: String, value: String, max: Int, modifier: Modifier, change: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) change(it) },
        singleLine = true,
        label = { Text(label, maxLines = 1, autoSize = TextAutoSize.StepBased(10.sp, 15.sp)) },
        placeholder = { Text("00") },
        isError = (value.toIntOrNull() ?: 0) > max,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        modifier = modifier, shape = RoundedCornerShape(16.dp),
        textStyle = MaterialTheme.typography.headlineMedium.copy(
            fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center,
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimerPresets(
    presets: List<TimerPreset>, onPresets: (List<TimerPreset>) -> Unit,
    canStart: Boolean, start: (TimerPreset) -> Unit,
) {
    if (presets.isEmpty()) return
    var editing by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.tools14_presets), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { editing = !editing }) {
                Text(tr(if (editing) R.string.tools14_done else R.string.tools14_edit))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { preset ->
                val duration = presetText(preset.seconds)
                val label = if (preset.label.isEmpty()) duration else "${preset.label} · $duration"
                FilledTonalButton(
                    enabled = editing || canStart,
                    onClick = { if (editing) onPresets(presets - preset) else start(preset) },
                    modifier = Modifier.heightIn(min = 48.dp).semantics {
                        contentDescription = tr(if (editing) R.string.tools14_remove_preset
                            else R.string.tools14_start_preset, label)
                    },
                    shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = if (editing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    ),
                ) { Text(if (editing) "$label  ×" else label) }
            }
        }
    }
}

@Composable
private fun TimerRow(timer: TimerItem, canSchedule: Boolean, onChange: (TimerItem) -> Unit, onDelete: () -> Unit) {
    // Reading a deadline prevents accumulated drift when the UI is suspended.
    var left by remember(timer) { mutableLongStateOf(timer.leftAt(SystemClock.elapsedRealtime())) }
    LaunchedEffect(timer) {
        while (timer.end > 0 && left > 0) {
            delay((left - 1) % 1_000 + 1)
            left = timer.leftAt(SystemClock.elapsedRealtime())
        }
    }
    val running = timer.end > 0
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(timer.label.ifBlank { tr(R.string.tools14_timer) }, Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = onDelete, enabled = left > 0,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(tr(R.string.tools14_delete)) }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val digits = countdownDigits(left)
                val size = with(LocalDensity.current) {
                    minOf(44.sp.toDp(), maxWidth / (digits.length * .64f)).toSp()
                }
                Text(
                    digits, fontFamily = FontFamily.Monospace, letterSpacing = 0.sp,
                    fontSize = size, lineHeight = size * 1.2f, fontWeight = FontWeight.Medium,
                    color = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                tr(when {
                    left == 0L -> R.string.tools14_expired
                    timer.idle -> R.string.tools14_ready
                    !running -> R.string.tools14_paused
                    else -> R.string.tools14_counting
                }) + "  ·  " + presetText((timer.duration / 1_000).toInt()),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            )
            LinearProgressIndicator(
                progress = { (left.toFloat() / timer.duration.coerceAtLeast(1L)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val action = Modifier.weight(1f).heightIn(min = 48.dp)
                Button(
                    onClick = { onChange(timer.toggle(SystemClock.elapsedRealtime())) },
                    modifier = action, enabled = left > 0 && (running || canSchedule),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                ) {
                    Text(tr(when {
                        running -> R.string.tools14_pause
                        timer.idle -> R.string.tools14_start
                        else -> R.string.tools14_resume
                    }))
                }
                TextButton(
                    onClick = { onChange(timer.addMinute(SystemClock.elapsedRealtime())) },
                    modifier = action, enabled = (!running || canSchedule) && left in 1L..(MAX_TIMER_MS - 60_000L),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) { Text(tr(R.string.tools14_plus_minute)) }
                TextButton(
                    onClick = { onChange(timer.reset(SystemClock.elapsedRealtime())) },
                    enabled = left > 0 && (!timer.idle || left != timer.duration),
                    modifier = action, contentPadding = PaddingValues(horizontal = 4.dp),
                ) { Text(tr(R.string.tools14_reset)) }
            }
        }
    }
}

@Composable
private fun ConfirmRemoval(
    title: String, message: String, action: String, onCancel: () -> Unit, onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(action, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(tr(R.string.tools14_cancel)) } },
    )
}
