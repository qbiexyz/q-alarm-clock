package xyz.qbie.qalarm

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class RingingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        clock.notices.track(this)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val data = clock.state
            val head = data.queue.firstOrNull()
            if (head == null) {
                LaunchedEffect(Unit) { finishAndRemoveTask() }
            } else key(head.key) {
                MaterialTheme(colorScheme = dawn) {
                    Surface(Modifier.fillMaxSize(), color = dawn.background) {
                        RingPage(head, data, clock.output) { answer, method ->
                            val command = reply(head.key, answer)
                            if (method != null) command.putExtra(STOP_METHOD, method.name)
                            startService(command)
                        }
                    }
                }
            }
        }
    }

    private fun volumeKey(code: Int) = code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (volumeKey(keyCode)) {
            val head = clock.state.queue.firstOrNull()
            if (event.repeatCount == 0 && head != null) {
                startService(reply(head.key, Answer.STOP).putExtra(STOP_METHOD, StopMethod.VOLUME.name))
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        volumeKey(keyCode) || super.onKeyUp(keyCode, event)
}

@Composable
private fun RingPage(signal: Signal, data: ClockData, output: String, onAnswer: (Answer, StopMethod?) -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val group = data.book.group(signal.group)
    val links = remember(data, signal, now / MINUTE) { data.linkedBackups(signal, now) }
    val keep = remember(data, signal, links) { data.keepAfter(signal, links) }
    val readout: @Composable (Boolean) -> Unit = { compact ->
        val label = if (signal.timer) tr(R.string.timer_done)
            else if (signal.snoozed && signal.alarm.isNotEmpty()) tr(R.string.snoozed_alarm) else tr(R.string.alarm)
        Text(queueLabel(label, data.queue.size),
            color = dawn.primary, fontSize = 17.sp)
        if (!compact) Sunrise(true, Modifier.fillMaxWidth().height(116.dp))
        Text(now.atZoneOf().format(hm), fontWeight = FontWeight.Medium, maxLines = 1,
            autoSize = TextAutoSize.StepBased(30.sp, if (compact) 64.sp else 76.sp),
            lineHeight = if (compact) 74.sp else 86.sp)
        if (signal.title.isNotBlank() && signal.displayTitle != label) Text(signal.displayTitle, fontSize = 25.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (signal.note.isNotBlank()) Text(signal.note, Modifier.padding(top = 6.dp),
            fontSize = 17.sp, lineHeight = 23.sp, textAlign = TextAlign.Center,
            color = dawn.onSurfaceVariant, maxLines = if (compact) 2 else 4, overflow = TextOverflow.Ellipsis)
        Text(output, color = dawn.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        if (links.isNotEmpty()) {
            Column(Modifier.padding(top = 10.dp).heightIn(max = 104.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr(R.string.q15_stop_skips, ringTimes(links.map { it.at }, signal.at)),
                    color = dawn.primary, fontSize = 15.sp, textAlign = TextAlign.Center)
                if (keep != null) Text(keep.stillRings(signal.at), fontSize = 14.sp, textAlign = TextAlign.Center)
            }
        }
    }
    val controls: @Composable () -> Unit = {
        if (!signal.timer) {
            Button({ onAnswer(Answer.NAP, null) }, Modifier.fillMaxWidth().height(66.dp)) {
                Text(tr(R.string.snooze_for, data.book.snooze), maxLines = 1, fontWeight = FontWeight.Bold,
                    autoSize = TextAutoSize.StepBased(12.sp, 21.sp))
            }
            Spacer(Modifier.height(16.dp))
            SlideStop { onAnswer(Answer.STOP, it) }
        } else Button({ onAnswer(Answer.STOP, null) }, Modifier.fillMaxWidth().height(66.dp)) {
            Text(tr(R.string.stop), fontSize = 21.sp)
        }
        if (group != null) TextButton({ confirming = true }, Modifier.padding(top = 16.dp)) {
            Text(tr(R.string.dismiss_group), fontSize = 16.sp)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        if (maxWidth >= 540.dp && maxHeight < 520.dp) {
            Row(Modifier.widthIn(max = 860.dp).fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) { readout(true) }
                Column(Modifier.weight(1.12f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) { controls() }
            }
        } else {
            Column(Modifier.widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(28.dp, 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                readout(false)
                Spacer(Modifier.height(44.dp))
                controls()
            }
        }
    }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text(tr(R.string.confirm_mute)) },
        text = { Text(tr(R.string.mute_info, group?.name.orEmpty())) },
        confirmButton = { TextButton({ onAnswer(Answer.GROUP, null) }) { Text(tr(R.string.mute_today)) } },
        dismissButton = { TextButton({ confirming = false }) { Text(tr(R.string.cancel)) } }
    )
}

@Composable
private fun SlideStop(stop: (StopMethod?) -> Unit) {
    val latest by rememberUpdatedState(stop)
    var value by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(Modifier.fillMaxWidth().height(66.dp).background(dawn.secondaryContainer, CircleShape)
        .semantics(mergeDescendants = true) {
            role = Role.Button
            onClick(tr(R.string.dismiss_now)) { latest(null); true }
        }
        .pointerInput(Unit) {
            val travel = (size.width - size.height).coerceAtLeast(1).toFloat()
            detectHorizontalDragGestures(
                onDragCancel = { value = 0f },
                onDragEnd = {
                    if (value >= 0.82f) latest(StopMethod.SLIDE)
                    value = 0f
                }
            ) { change, dx ->
                change.consume()
                value = (value + dx / travel).coerceIn(0f, 1f)
            }
        }, contentAlignment = Alignment.CenterStart) {
        Text(tr(R.string.swipe_dismiss), Modifier.align(Alignment.Center).padding(horizontal = 62.dp), maxLines = 1,
            autoSize = TextAutoSize.StepBased(10.sp, 18.sp))
        val distance = maxWidth - 66.dp
        Box(Modifier.offset { IntOffset((distance * value).roundToPx(), 0) }.padding(5.dp).size(56.dp)
            .background(dawn.onSecondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.KeyboardDoubleArrowRight, null, tint = dawn.secondaryContainer)
        }
    }
}
