package xyz.qbie.qalarm

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal val dawn = darkColorScheme(
    background = Color(0xFF0C1220),
    surface = Color(0xFF161F30),
    onSurface = Color(0xFFF8F6F2),
    surfaceVariant = Color(0xFF222F46),
    surfaceContainer = Color(0xFF161F30),
    surfaceContainerLow = Color(0xFF10192A),
    surfaceContainerHigh = Color(0xFF202C41),
    surfaceContainerHighest = Color(0xFF2B3850),
    primaryContainer = Color(0xFF55391E),
    onPrimaryContainer = Color(0xFFFFDDBA),
    secondary = Color(0xFFFFD6AB),
    outline = Color(0xFF8592A8),
    onBackground = Color(0xFFF8F6F2),
    primary = Color(0xFFFFBC78),
    onPrimary = Color(0xFF311900),
    secondaryContainer = Color(0xFF222F46),
    onSecondaryContainer = Color(0xFFE0EAFF),
    onSurfaceVariant = Color(0xFFB1BDD2),
    outlineVariant = Color(0xFF2C394F),
    error = Color(0xFFFFB1A6),
    onError = Color(0xFF4F0A04),
)

@Composable
internal fun TestScreen(
    state: TestState,
    onBack: () -> Unit,
    onNow: () -> Unit,
    onSchedule: () -> Unit,
    onStop: () -> Unit,
    onFix: () -> Unit,
    onVolume: (Int) -> Unit,
) {
    val scroll = rememberScrollState()
    val active = state.running || state.secondsLeft >= 0
    LaunchedEffect(state.running, active) {
        // The alarm can start while the user is looking at a previous result.
        if (active) scroll.scrollTo(0)
    }
    MaterialTheme(colorScheme = dawn) {
        Surface(color = dawn.background, modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                val wide = maxWidth >= 660.dp
                val short = maxHeight < 630.dp
                val gutter = if (maxWidth < 360.dp) 18.dp else 24.dp
                Column(
                    Modifier.widthIn(max = if (wide) 960.dp else 520.dp)
                        .fillMaxWidth()
                        .verticalScroll(scroll)
                        .padding(horizontal = gutter)
                        .padding(top = 12.dp, bottom = 24.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.back)) }
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = dawn.primary)) { append("Q") }
                                append(tr(R.string.app_name).removePrefix("Q"))
                            },
                            fontSize = 21.sp, fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(tr(R.string.speaker_test), fontSize = 14.sp, color = dawn.onSurfaceVariant)
                    }
                    if (wide) {
                        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                            Column(Modifier.weight(1f)) {
                                TestControls(state, short, onNow, onSchedule, onStop)
                            }
                            Column(Modifier.weight(1f)) {
                                TestDetails(state, active, onFix, onVolume)
                            }
                        }
                    } else {
                        TestControls(state, short, onNow, onSchedule, onStop)
                        Spacer(Modifier.height(24.dp))
                        TestDetails(state, active, onFix, onVolume)
                    }
                }
            }
        }
    }
}

@Composable
private fun TestControls(
    state: TestState,
    short: Boolean,
    onNow: () -> Unit,
    onSchedule: () -> Unit,
    onStop: () -> Unit,
) {
    val waiting = !state.running && state.secondsLeft >= 0
    val seconds = state.secondsLeft.coerceAtLeast(0)
    val title = when {
        state.running -> tr(R.string.ringing)
        waiting -> "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
        else -> ""
    }
    val hint = when {
        state.running -> tr(R.string.stop_after)
        waiting -> tr(R.string.may_lock)
        else -> tr(R.string.remove_headphones)
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!short || !state.running) {
            Sunrise(state.running, Modifier.fillMaxWidth().height(if (short) 64.dp else 104.dp))
        }
        if (title.isNotEmpty()) Text(
            title,
            modifier = Modifier.semantics { heading() }.padding(top = 4.dp),
            style = if (waiting) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium,
            fontWeight = if (waiting) FontWeight.Medium else FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            hint, Modifier.padding(top = 6.dp, bottom = 20.dp),
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = dawn.onSurfaceVariant,
        )
        val button = Modifier.fillMaxWidth().heightIn(min = if (state.running) 72.dp else 56.dp)
        val shape = RoundedCornerShape(18.dp)
        if (state.running || waiting) {
            Button(
                onClick = onStop, modifier = button, shape = shape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.running) dawn.error else dawn.primary,
                    contentColor = if (state.running) dawn.onError else dawn.onPrimary,
                ),
            ) {
                ActionIcon(if (state.running) Action.Stop else Action.Cancel)
                Text(
                    if (state.running) tr(R.string.stop_test) else tr(R.string.cancel_probe),
                    fontWeight = FontWeight.Bold, fontSize = if (state.running) 20.sp else 17.sp,
                )
            }
        } else {
            Button(onClick = onNow, modifier = button, shape = shape) {
                ActionIcon(Action.Play)
                Text(tr(R.string.test_now), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = onSchedule, modifier = button, shape = shape) {
                ActionIcon(Action.Clock)
                Text(tr(R.string.test_later), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun TestDetails(state: TestState, active: Boolean, onFix: () -> Unit, onVolume: (Int) -> Unit) {
    if (state.issue.isNotBlank()) {
        Row(
            Modifier.fillMaxWidth().background(dawn.error.copy(alpha = .09f), RoundedCornerShape(14.dp))
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(state.issue, Modifier.weight(1f), color = dawn.error, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onFix) {
                Text(tr(R.string.open_settings), color = dawn.error, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(R.string.test_volume), fontWeight = FontWeight.SemiBold)
        Text(
            tr(R.string.system_volume, state.volume, state.volumeMax),
            Modifier.weight(1f).padding(start = 12.dp),
            style = MaterialTheme.typography.bodySmall, color = dawn.onSurfaceVariant,
        )
        Text("${state.level}%", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = dawn.primary)
    }
    val slider = rememberSliderState(state.level.toFloat(), 0, 10f..100f)
    Slider(
        state = slider,
        enabled = !active,
        onValueChange = { slider.value = it; onVolume(it.roundToInt()) },
        modifier = Modifier.semantics {
            contentDescription = tr(R.string.test_volume)
            stateDescription = "${state.level}%"
        },
        colors = SliderDefaults.colors(inactiveTrackColor = dawn.outlineVariant),
    )
    Spacer(Modifier.padding(vertical = 16.dp).fillMaxWidth().height(1.dp).background(dawn.outlineVariant))
    OutputRow(tr(R.string.connected), state.connected)
    Spacer(Modifier.height(14.dp))
    OutputRow(if (state.running) tr(R.string.live_output) else tr(R.string.last_output), state.route)
    if (state.detail.isNotBlank() && state.secondsLeft < 0) {
        Text(
            state.detail, Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.bodyMedium, color = dawn.onSurfaceVariant,
        )
    }
}

@Composable
private fun OutputRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, color = dawn.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(16.dp))
        Text(value, Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = FontWeight.Medium)
    }
}

private enum class Action { Play, Stop, Clock, Cancel }

@Composable
private fun ActionIcon(action: Action) {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(20.dp)) {
        val u = size.width / 20
        when (action) {
            Action.Play -> drawPath(Path().apply {
                moveTo(5 * u, 2 * u)
                lineTo(18 * u, 10 * u)
                lineTo(5 * u, 18 * u)
                close()
            }, ink)
            Action.Stop -> drawRect(ink, Offset(3 * u, 3 * u), Size(14 * u, 14 * u))
            Action.Clock -> {
                drawCircle(ink, 8.4f * u, style = Stroke(1.7f * u))
                drawLine(ink, Offset(10 * u, 5 * u), center, 1.7f * u, StrokeCap.Round)
                drawLine(ink, center, Offset(13 * u, 12 * u), 1.7f * u, StrokeCap.Round)
            }
            Action.Cancel -> {
                drawLine(ink, Offset(4 * u, 4 * u), Offset(16 * u, 16 * u), 2 * u, StrokeCap.Round)
                drawLine(ink, Offset(16 * u, 4 * u), Offset(4 * u, 16 * u), 2 * u, StrokeCap.Round)
            }
        }
    }
    Spacer(Modifier.width(10.dp))
}

// A decorative waveform, independent of microphone input or output measurements.
@Composable
internal fun Sunrise(ringing: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val u = minOf(size.width / 320f, size.height / 132f)
        val horizon = Offset(center.x, center.y + 16 * u)
        val radius = 43 * u
        val peach = dawn.primary
        val coral = Color(0xFFFF886E)
        drawCircle(
            Brush.radialGradient(listOf(coral.copy(alpha = .23f), Color.Transparent), horizon, 102 * u),
            102 * u, horizon,
        )
        for (i in 1..3) {
            val r = radius + i * 10 * u
            drawArc(
                peach.copy(alpha = .36f - i * .08f), 180f, 180f, false,
                horizon - Offset(r, r), Size(r * 2, r * 2), style = Stroke(1.2f * u),
            )
        }
        drawArc(
            Brush.verticalGradient(listOf(Color(0xFFFFE6A5), peach, coral), horizon.y - radius, horizon.y),
            180f, 180f, true, horizon - Offset(radius, radius), Size(2 * radius, 2 * radius),
        )
        val peaks = intArrayOf(2, 6, 9, 5, 3, 10, 17, 10, 6, 11, 6, 3, 5, 2, 1)
        for (sign in listOf(-1, 1)) {
            peaks.forEachIndexed { i, height ->
                val x = horizon.x + sign * (51 + i * 7) * u
                val half = height * u * if (ringing) 1.8f else 1f
                drawLine(
                    peach.copy(alpha = 1f - i * .045f), Offset(x, horizon.y - half),
                    Offset(x, horizon.y + half), 3.4f * u, StrokeCap.Round,
                )
            }
        }
        for (i in 0..3) {
            val half = (38 - i * 9) * u
            val y = horizon.y + (6 + i * 7) * u
            drawLine(
                coral.copy(alpha = .85f - i * .19f), Offset(center.x - half, y),
                Offset(center.x + half, y), 3f * u, StrokeCap.Round,
            )
        }
    }
}
