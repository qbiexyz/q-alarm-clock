package xyz.qbie.qalarm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import java.util.Locale

@Composable
internal fun WeatherCityPicker(
    current: String, selected: WeatherCity?, dismiss: () -> Unit, open: (String) -> Unit,
    choose: (String, WeatherCity?) -> Unit,
) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        val scope = rememberCoroutineScope()
        val focus = LocalFocusManager.current
        var query by rememberSaveable { mutableStateOf("") }
        var task by remember { mutableStateOf<Job?>(null) }
        var results by remember { mutableStateOf<List<WeatherCity>?>(null) }
        var feedback by remember { mutableIntStateOf(0) }
        val english = englishUi
        fun edit(text: String) {
            if (text.length > 80 || text.any(Char::isISOControl)) return
            task?.cancel()
            task = null
            query = text
            results = null
            feedback = 0
        }
        fun search() {
            val term = query.trim()
            if (term.codePointCount(0, term.length) < 2) {
                feedback = R.string.weather14_short_query
                return
            }
            if (task != null) return
            focus.clearFocus()
            feedback = 0
            results = null
            task = scope.launch {
                try {
                    val matches = withContext(Dispatchers.IO) { searchWeatherCities(term, english) }
                    results = matches
                    if (matches.isEmpty()) feedback = R.string.weather14_no_results
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    if (isActive) feedback = R.string.weather14_search_failed
                } finally {
                    if (isActive) task = null
                }
            }
        }
        Surface(Modifier.fillMaxSize(), color = dawn.background) {
            Column(Modifier.safeDrawingPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(8.dp, 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(dismiss) { Icon(Icons.Rounded.Close, tr(R.string.weather14_close)) }
                    Text(tr(R.string.weather14_choose), fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(horizontal = 18.dp)) {
                    OutlinedTextField(query, ::edit, Modifier.fillMaxWidth(), singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        label = { Text(tr(R.string.weather14_search_label)) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (query.isNotEmpty()) IconButton({ edit("") }) {
                                    Icon(Icons.Rounded.Clear, tr(R.string.weather14_clear))
                                }
                                IconButton(::search, enabled = task == null) {
                                    Icon(Icons.Rounded.Search, tr(R.string.weather14_search_action), tint = dawn.primary)
                                }
                            }
                        })
                    val matches = results.orEmpty()
                    key(query.isBlank(), results, feedback) {
                        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
                            item {
                                val hint = when {
                                    task != null -> R.string.weather14_searching
                                    feedback != 0 -> feedback
                                    matches.isEmpty() -> R.string.weather14_search_hint
                                    else -> R.string.weather14_world
                                }
                                Text(tr(hint), Modifier.padding(start = 6.dp, top = 10.dp),
                                    fontSize = 14.sp, color = if (feedback == 0) dawn.onSurfaceVariant else dawn.error)
                                Row {
                                    TextButton({ open(CITY_CREDITS) }) { Text("Open-Meteo") }
                                    TextButton({ open(GEONAMES_SITE) }) { Text("GeoNames") }
                                }
                            }
                            items(matches, key = { it.key }) { city ->
                                val region = city.subtitle(english)
                                val duplicate = matches.count { it.name == city.name && it.subtitle(english) == region } > 1
                                val detail = if (duplicate) {
                                    val point = String.format(Locale.ROOT, "%.2f°, %.2f°", city.latitude, city.longitude)
                                    "$region · $point"
                                } else region
                                CityRow(city.name, detail, current == city.key) { choose(city.key, city) }
                            }
                            if (matches.isEmpty() && task == null) {
                                if (selected != null) item {
                                    CityRow(selected.name, selected.subtitle(english), true) { dismiss() }
                                }
                                item {
                                    Text(tr(R.string.weather14_taiwan), Modifier.padding(6.dp, 8.dp),
                                        fontSize = 14.sp, color = dawn.primary)
                                }
                                items(weatherCities, key = { it.name }) { place ->
                                    CityRow(place.label(english), "", current == place.name) { choose(place.name, null) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CityRow(name: String, detail: String, chosen: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = choose).heightIn(min = 52.dp)
        .padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 17.sp, color = if (chosen) dawn.primary else dawn.onSurface)
            if (detail.isNotBlank()) Text(detail, fontSize = 14.sp, color = dawn.onSurfaceVariant)
        }
        if (chosen) Icon(Icons.Rounded.Check, tr(R.string.weather14_selected), tint = dawn.primary)
    }
}
