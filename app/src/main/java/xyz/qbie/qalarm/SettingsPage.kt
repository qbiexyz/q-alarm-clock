package xyz.qbie.qalarm

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Panel {
        Text(title, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 2.dp)
            .semantics { heading() }, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = dawn.primary)
        content()
    }
}

@Composable
internal fun SettingsPage(store: ClockStore, issues: List<SystemIssue>, resolve: (SystemIssue) -> Unit,
    requireNotices: () -> Unit, weatherSettings: () -> Unit) {
    val book = store.state.book
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf("") }
    var restore by remember { mutableStateOf<Book?>(null) }
    val level = currentAlarmLevel()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = book.exportSettings().toByteArray()
                    require(bytes.size <= MAX_BACKUP)
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                }.isSuccess
            }
            context.message(if (success) tr(R.string.exported) else tr(R.string.export_error))
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val data = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use {
                        it.readNBytes(MAX_BACKUP + 1)
                    }
                    require(bytes.size <= MAX_BACKUP)
                    importSettings(bytes.decodeToString(throwOnInvalidSequence = true))
                }.getOrNull()
            }
            if (data == null) context.message(tr(R.string.backup_invalid))
            else restore = data
        }
    }
    val locales = requireNotNull(context.getSystemService(android.app.LocaleManager::class.java))
    val languages = listOf(tr(R.string.system_default), "繁體中文", "English")
    val selected = when (locales.applicationLocales[0]?.language) {
        "zh" -> 1
        "en" -> 2
        else -> 0
    }
    val fadeOptions = listOf(0, 10, 30, 60)
    fun fadeTitle(value: Int) = if (value == 0) tr(R.string.off) else tr(R.string.seconds_count, value)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsSection(tr(R.string.alarm_tab)) {
                issues.filterNot { it == SystemIssue.VOLUME }.forEach { item ->
                    OptionRow(item.message, danger = true) { resolve(item) }
                }
                OptionRow(tr(R.string.check16_bedtime), icon = Icons.Rounded.Bedtime) { dialog = "bedtime" }
                OptionRow(tr(R.string.snooze), tr(R.string.minutes_count, book.snooze)) { dialog = "snooze" }
                OptionRow(tr(R.string.work_calendar), "2025–2027", Icons.Rounded.Event) { dialog = "calendar" }
            }
            SettingsSection(tr(R.string.check16_speaker)) {
                OptionRow(tr(R.string.speaker_test), icon = Icons.AutoMirrored.Rounded.VolumeUp) {
                    context.startActivity(Intent(context, ProbeActivity::class.java))
                }
                OptionRow(tr(R.string.alarm_volume),
                    if (level.muted) tr(R.string.muted) else "${level.volume} / ${level.max}",
                    danger = level.muted) { resolve(SystemIssue.VOLUME) }
                ToneRow(book.tone, tr(R.string.default_sound)) { tone -> store.changeBook { it.copy(tone = tone ?: Tone()) } }
                OptionRow(tr(R.string.fade_in), fadeTitle(book.fade)) { dialog = "fade" }
            }
            SettingsSection(tr(R.string.check16_display)) {
                OptionRow(tr(R.string.language), languages[selected], Icons.Rounded.Language) { dialog = "language" }
                OptionRow(tr(R.string.weather_widget), icon = Icons.Rounded.WbSunny, onClick = weatherSettings)
                OptionRow(tr(R.string.add_widget), "4 × 2", Icons.Rounded.Widgets) {
                    val widgets = AppWidgetManager.getInstance(context)
                    val sent = runCatching {
                        widgets.isRequestPinAppWidgetSupported && widgets.requestPinAppWidget(
                            ComponentName(context, MorningWidget::class.java), null, null)
                    }.getOrDefault(false)
                    if (!sent) context.message(tr(R.string.pin_manually))
                }
            }
            SettingsSection(tr(R.string.check16_data)) {
                OptionRow(tr(R.string.check16_history), icon = Icons.Rounded.History) { dialog = "history" }
                OptionRow(tr(R.string.export_settings), icon = Icons.Rounded.FileUpload) { export.launch("Q-Alarm.json") }
                OptionRow(tr(R.string.import_settings), icon = Icons.Rounded.FileDownload) {
                    load.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                }
            }
            Text(tr(R.string.app_name) + "  " + BuildConfig.VERSION_NAME, Modifier.align(Alignment.CenterHorizontally),
                color = dawn.onSurfaceVariant, fontSize = 13.sp)
        }
    }
    val close = { dialog = "" }
    when (dialog) {
        "bedtime" -> BedtimeCheck(store, issues, resolve, close)
        "history" -> AlarmHistory(close)
        "language" -> PickOne(tr(R.string.language), languages, selected, close) { index ->
            locales.applicationLocales = android.os.LocaleList.forLanguageTags(listOf("", "zh-TW", "en")[index])
            (context.applicationContext as ClockApp).syncDisplay()
        }
        "fade" -> PickOne(tr(R.string.fade_in), fadeOptions.map { fadeTitle(it) }, fadeOptions.indexOf(book.fade), close) { i ->
            store.changeBook { it.copy(fade = fadeOptions[i]) }
        }
        "snooze" -> {
            var input by rememberSaveable { mutableStateOf(book.snooze.toString()) }
            val amount = input.toIntOrNull() ?: 0
            AlertDialog(onDismissRequest = close, title = { Text(tr(R.string.snooze_duration)) },
                text = {
                    OutlinedTextField(input, { if (it.length <= 2 && it.all(Char::isDigit)) input = it },
                        label = { Text(tr(R.string.snooze_minutes)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }, confirmButton = {
                    TextButton({
                        store.changeBook { it.copy(snooze = amount) }
                        close()
                    }, enabled = amount in 1..60) { Text(tr(R.string.save)) }
                }, dismissButton = { TextButton(close) { Text(tr(R.string.cancel)) } })
        }
        "calendar" -> AlertDialog(onDismissRequest = close, title = { Text(tr(R.string.taiwan_workdays)) },
            text = { Text(TaiwanCalendar.attribution + "\n\n" + tr(R.string.calendar_other_years)) },
            confirmButton = { TextButton(close) { Text(tr(R.string.got_it)) } })
    }
    restore?.let { incoming ->
        Confirm(tr(R.string.replace_title),
            tr(R.string.replace_message, incoming.groups.size, incoming.alarms.size), tr(R.string.import_action),
            { restore = null }) {
            store.changeBook(store.state.book.alarms.map { it.id }.toSet(), logChanges = false) { incoming }
            requireNotices()
            context.message(tr(R.string.imported))
        }
    }
}
