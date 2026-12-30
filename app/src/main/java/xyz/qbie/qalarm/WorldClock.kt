package xyz.qbie.qalarm

import android.app.DatePickerDialog as AndroidDatePicker
import android.app.TimePickerDialog as AndroidTimePicker
import android.icu.text.TimeZoneNames
import android.icu.util.TimeZone
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

private val names by lazy { TimeZoneNames.getInstance(Locale.TAIWAN) }
private val englishNames by lazy { TimeZoneNames.getInstance(Locale.US) }
private fun zoneKey(id: String) = TimeZone.getCanonicalID(id) ?: id
private fun localName(id: String) = names.getExemplarLocationName(zoneKey(id))
private fun englishName(id: String) = englishNames.getExemplarLocationName(zoneKey(id))
private fun city(id: String) = worldCity(id, localName(id), englishName(id))
private fun cityName(id: String) = city(id).name
private val catalog by lazy { worldCatalog(ZoneId.getAvailableZoneIds(), ::englishName, ::localName) }

private fun dayLabel(days: Long) = when (days) {
    -2L -> tr(R.string.tools14_two_ago)
    -1L -> tr(R.string.tools14_yesterday)
    1L -> tr(R.string.tools14_tomorrow)
    2L -> tr(R.string.tools14_two_later)
    else -> ""
}

private fun differenceLabel(seconds: Int) = if (seconds == 0) tr(R.string.tools14_same) else
    tr(if (seconds < 0) R.string.tools14_behind else R.string.tools14_ahead,
        presetText(abs(seconds), short = true))

@Composable
internal fun WorldClock(cities: List<String>, onCities: (List<String>) -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by rememberSaveable { mutableStateOf<Long?>(null) }
    var base by rememberSaveable { mutableStateOf("") }
    var minute by remember { mutableLongStateOf(System.currentTimeMillis() / 60_000) }
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            zone = ZoneId.systemDefault()
            minute = now / 60_000
            delay(minOf(5_000L, 60_000L - now % 60_000))
        }
    }
    val instant = Instant.ofEpochMilli(preview ?: minute * 60_000)
    val local = instant.atZone(zone)
    val localCity = remember(zone, englishUi) { cityName(zone.id) }
    val selected = remember(cities) { cities.map(::city) }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ReorderableCityList(list, cities, onCities, ::cityName) { rowModifier ->
            item {
                LocalClock(
                    local, localCity, if (preview != null) cityName(base) else null,
                    onEdit = { editing = if (preview != null) base else zone.id },
                    onReset = { preview = null },
                    copyText = { worldReport(instant, base, zone.id, cities, ::zoneKey, ::cityName) },
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr(R.string.tools14_cities), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        if (selected.size > 1) {
                            Text(tr(R.string.tools16_reorder), color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    FilledTonalButton(onClick = { adding = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("＋", fontSize = 19.sp)
                        Spacer(Modifier.width(5.dp))
                        Text(tr(R.string.tools14_add_city), fontWeight = FontWeight.SemiBold)
                    }
                }
                if (selected.isEmpty()) {
                    Text(tr(R.string.tools14_no_cities), color = colors.onSurfaceVariant)
                }
            }
            itemsIndexed(selected, key = { _, city -> city.id }) { index, city ->
                CityRow(
                    city, instant.atZone(ZoneId.of(city.id)), local,
                    first = index == 0, last = index == selected.lastIndex,
                    modifier = rowModifier(index),
                    onEdit = { editing = city.id },
                    onMove = { step -> onCities(moveWorldCity(cities, index, step)) },
                    onRemove = {
                        if (base == city.id) preview = null
                        onCities(cities - city.id)
                    },
                )
                if (index < selected.lastIndex) HorizontalDivider(color = colors.outlineVariant)
            }
        }
    }
    if (adding) {
        CitySearch(cities, onDismiss = { adding = false }) { city ->
            val updated = addWorldCity(cities, city.id, ::zoneKey)
            if (updated != cities) {
                onCities(updated)
                adding = false
                scope.launch { list.scrollToItem(updated.size + 1) }
            }
        }
    }
    editing?.let { id ->
        WorldConverter(
            source = id,
            instant = instant,
            locations = (listOf(zone.id) + cities).distinct(),
            onDismiss = { editing = null },
        ) { source, whenSelected ->
            base = source
            preview = whenSelected.toEpochMilli()
            editing = null
            scope.launch { list.scrollToItem(0) }
        }
    }
}

@Composable
private fun LocalClock(
    time: ZonedDateTime,
    city: String,
    source: String?,
    onEdit: () -> Unit,
    onReset: () -> Unit,
    copyText: () -> String,
) {
    val colors = MaterialTheme.colorScheme
    val sun = colors.primary
    Surface(shape = RoundedCornerShape(24.dp), color = colors.surface, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.drawBehind {
                val center = Offset(size.width * .89f, size.height * .98f)
                val r = size.height * .56f
                drawCircle(Brush.radialGradient(listOf(sun.copy(.18f), sun.copy(0f)), center, r * 1.6f), r * 1.6f, center)
                for (i in 1..3) drawCircle(sun.copy(.11f), r * i / 2, center, style = Stroke(1.dp.toPx()))
            }.padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.tools14_local_time, city), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                TextButton(onClick = if (source == null) onEdit else onReset) {
                    Text(tr(if (source == null) R.string.tools14_convert_time else R.string.tools14_back_now))
                }
            }
            Text(
                worldTime(time), color = sun,
                style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                maxLines = 1, autoSize = TextAutoSize.StepBased(24.sp, 56.sp),
                fontWeight = FontWeight.Medium,
            )
            Text(
                "${worldDate(time, includeYear = true)}  ·  ${worldOffset(time.offset)}" +
                    if (isSummerTime(time)) "  " + tr(R.string.tools14_dst) else "",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
            )
            if (source != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.tools14_reference, source), Modifier.weight(1f), color = sun)
                    CopyClockButton(tr(R.string.tools16_copy_conversion), copyText)
                    TextButton(onClick = onEdit) { Text(tr(R.string.tools14_convert_time)) }
                }
            }
        }
    }
}

@Composable
private fun CityRow(
    city: WorldCity, time: ZonedDateTime, local: ZonedDateTime, first: Boolean, last: Boolean,
    modifier: Modifier, onEdit: () -> Unit, onMove: (Int) -> Unit, onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val day = dayLabel(worldDay(time, local))
    val largeType = LocalDensity.current.fontScale > (if (is24h) 1.3f else 1.1f)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(onClickLabel = tr(R.string.tools14_convert_time), onClick = onEdit)
                .semantics {
                    customActions = buildList {
                        if (!first) add(CustomAccessibilityAction(tr(R.string.tools14_up)) { onMove(-1); true })
                        if (!last) add(CustomAccessibilityAction(tr(R.string.tools14_down)) { onMove(1); true })
                    }
                }
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(city.name, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                if (largeType) CityTime(time)
                Text(
                    listOf(worldDate(time), day).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = if (day.isBlank()) colors.onSurfaceVariant else colors.primary,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    differenceLabel(worldDifference(time, local)) +
                        if (isSummerTime(time)) " · " + tr(R.string.tools14_dst) else "",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!largeType) {
                Spacer(Modifier.width(8.dp))
                CityTime(time)
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.semantics {
                contentDescription = tr(R.string.tools14_options, city.name)
            }) {
                Canvas(Modifier.size(20.dp)) {
                    for (i in -1..1) drawCircle(
                        colors.onSurfaceVariant, 1.8.dp.toPx(), center + Offset(0f, 6.dp.toPx() * i),
                    )
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(tr(R.string.tools14_convert_time)) }, onClick = { menu = false; onEdit() })
                DropdownMenuItem(text = { Text(tr(R.string.tools14_up)) }, enabled = !first, onClick = { menu = false; onMove(-1) })
                DropdownMenuItem(text = { Text(tr(R.string.tools14_down)) }, enabled = !last, onClick = { menu = false; onMove(1) })
                DropdownMenuItem(text = { Text(tr(R.string.tools14_remove), color = colors.error) }, onClick = { menu = false; onRemove() })
            }
        }
    }
}

@Composable
private fun CityTime(time: ZonedDateTime) {
    Text(
        worldTime(time), style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
        maxLines = 1, fontSize = if (is24h) 32.sp else 25.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun CitySearch(cities: List<String>, onDismiss: () -> Unit, onAdd: (WorldCity) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val choices by produceState<List<WorldCity>?>(null) { value = withContext(Dispatchers.Default) { catalog } }
    val existing = remember(cities) { cities.map(::zoneKey).toSet() }
    val results = remember(choices, query) { choices?.filter { it.matches(query) }.orEmpty() }
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    LaunchedEffect(query) { list.scrollToItem(0) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.imePadding().padding(16.dp).widthIn(max = 520.dp).fillMaxWidth().heightIn(max = 590.dp),
            shape = RoundedCornerShape(24.dp), color = colors.surface,
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.tools14_add_city), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text(tr(R.string.tools14_cancel)) }
                }
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), label = { Text(tr(R.string.tools14_search)) },
                    placeholder = { Text(tr(R.string.tools14_examples)) },
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
                    if (choices == null) {
                        item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    } else if (results.isEmpty()) {
                        item { Text(tr(R.string.tools14_empty), color = colors.onSurfaceVariant) }
                    }
                    items(results, key = { it.id }) { city ->
                        val added = remember(city.id, existing) { zoneKey(city.id) in existing }
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !added, onClickLabel = tr(R.string.tools14_add_city)) {
                                onAdd(city)
                            }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(city.name, fontWeight = FontWeight.Medium)
                                Text(city.id, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            if (added) Text(tr(R.string.tools14_added), color = colors.onSurfaceVariant)
                            else Text("＋", color = colors.primary, fontSize = 20.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorldConverter(
    source: String,
    instant: Instant,
    locations: List<String>,
    onDismiss: () -> Unit,
    onConvert: (String, Instant) -> Unit,
) {
    var id by rememberSaveable { mutableStateOf(source) }
    val zone = ZoneId.of(id)
    val initial = rememberSaveable { instant.toEpochMilli() }
    val seed = Instant.ofEpochMilli(initial).atZone(zone)
    var day by rememberSaveable { mutableLongStateOf(seed.toLocalDate().toEpochDay()) }
    var minute by rememberSaveable { mutableIntStateOf(seed.hour * 60 + seed.minute) }
    var showingZones by remember { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf("") }
    val date = LocalDate.ofEpochDay(day)
    val dateFormat = remember(englishUi) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(uiLocale) }
    val time = LocalTime.of(minute / 60, minute % 60)
    val options = worldInstants(date.atTime(time), zone)
    var chosen by rememberSaveable(id, day, minute) {
        mutableIntStateOf(options.indexOfFirst { it.atZone(zone).offset == seed.offset }.coerceAtLeast(0))
    }
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.tools14_convert_time)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { showingZones = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(tr(R.string.tools14_from, cityName(id)))
                    }
                    DropdownMenu(expanded = showingZones, onDismissRequest = { showingZones = false }) {
                        locations.forEach { location ->
                            DropdownMenuItem(
                                text = { Text(cityName(location)) },
                                onClick = { id = location; showingZones = false },
                            )
                        }
                    }
                }
                FilledTonalButton(onClick = { picker = "date" }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr(R.string.tools14_date, date.format(dateFormat)))
                }
                FilledTonalButton(onClick = { picker = "time" }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr(R.string.tools14_time, time.format(hm)), fontSize = 18.sp)
                }
                when (options.size) {
                    0 -> Text(tr(R.string.tools14_gap), color = colors.error)
                    1 -> Text(worldOffset(options.first().atZone(zone).offset), color = colors.onSurfaceVariant)
                    else -> {
                        Text(tr(R.string.tools14_overlap))
                        options.forEachIndexed { index, moment ->
                            Row(
                                Modifier.fillMaxWidth().clickable { chosen = index }.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = index == chosen, onClick = null)
                                Spacer(Modifier.width(10.dp))
                                Text(tr(R.string.tools14_occurrence, index + 1, worldOffset(moment.atZone(zone).offset)))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = chosen in options.indices, onClick = { onConvert(id, options[chosen]) }) {
                Text(tr(R.string.tools14_convert))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.tools14_cancel)) } },
    )
    val context = LocalContext.current
    if (picker.isNotEmpty()) {
        DisposableEffect(picker, context, is24h) {
            val dialog = if (picker == "date") {
                AndroidDatePicker(context, { _, y, m, d ->
                    day = LocalDate.of(y, m + 1, d).toEpochDay()
                }, date.year, date.monthValue - 1, date.dayOfMonth)
            } else {
                AndroidTimePicker(context, { _, h, m -> minute = h * 60 + m }, time.hour, time.minute, is24h)
            }
            dialog.setOnDismissListener { picker = "" }
            dialog.show()
            onDispose {
                dialog.setOnDismissListener(null)
                dialog.dismiss()
            }
        }
    }
}
