package xyz.qbie.qalarm

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// Use the measured row and its stable key. Font scaling, wrapping and the
// converter card can all change row heights and the viewport's starting point.
private fun LazyListState.cityIndex(ids: List<String>, y: Float, nearest: Boolean): Int {
    val layout = layoutInfo
    val position = y + layout.viewportStartOffset
    var last = -1
    for (item in layout.visibleItemsInfo) {
        val id = item.key as? String ?: continue
        if (position < item.offset) return if (nearest) ids.indexOf(id) else -1
        if (position < item.offset + item.size) return ids.indexOf(id)
        last = ids.indexOf(id)
    }
    return if (nearest) last else -1
}

@Composable
internal fun ReorderableCityList(
    list: LazyListState, ids: List<String>, onCities: (List<String>) -> Unit,
    name: (String) -> String, content: LazyListScope.((Int) -> Modifier) -> Unit,
) {
    val save by rememberUpdatedState(onCities)
    var from by remember(ids) { mutableIntStateOf(-1) }
    var finger by remember(ids) { mutableFloatStateOf(0f) }
    var moving by remember(ids) { mutableStateOf(false) }
    val target by remember(ids, list) {
        derivedStateOf { if (moving) list.cityIndex(ids, finger, nearest = true) else -1 }
    }
    val edge = with(LocalDensity.current) { 56.dp.toPx() }
    val accent = MaterialTheme.colorScheme.primary
    LaunchedEffect(moving, ids, list, edge) {
        if (!moving) return@LaunchedEffect
        while (true) {
            val height = list.layoutInfo.viewportSize.height
            val distance = when {
                finger < edge -> finger - edge
                finger > height - edge -> finger - (height - edge)
                else -> 0f
            }
            if (distance != 0f) list.scrollBy(distance.coerceIn(-edge, edge) * .2f)
            delay(16)
        }
    }
    // Capture the gesture on the list so recycling the origin row during
    // auto-scroll never cancels the drag. Persist once, on a successful drop.
    Box(Modifier.widthIn(max = 640.dp).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 24.dp),
            modifier = Modifier.fillMaxWidth().pointerInput(list, ids) {
                if (ids.size < 2) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        finger = it.y
                        from = list.cityIndex(ids, finger, nearest = false)
                    },
                    onDrag = { change, _ ->
                        if (from >= 0) {
                            change.consume()
                            finger = change.position.y
                            moving = true
                        }
                    },
                    onDragCancel = { from = -1; moving = false },
                    onDragEnd = {
                        val next = moveWorldCity(ids, from, target - from)
                        from = -1
                        moving = false
                        if (next != ids) save(next)
                    },
                )
            },
        ) {
            content { index ->
                when (index) {
                    from -> Modifier.alpha(.35f)
                    target -> {
                        val below = index > from
                        Modifier.drawBehind {
                            val y = if (below) size.height else 0f
                            drawLine(accent, Offset(0f, y), Offset(size.width, y), 3.dp.toPx())
                        }
                    }
                    else -> Modifier
                }
            }
        }
        if (from in ids.indices) {
            Surface(
                modifier = Modifier.offset {
                    IntOffset(0, (finger.roundToInt() - 24.dp.roundToPx()).coerceAtLeast(0))
                },
                shape = RoundedCornerShape(18.dp), shadowElevation = 4.dp,
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(name(ids[from]), Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
