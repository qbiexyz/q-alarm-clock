package xyz.qbie.qalarm

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsPage(store: ClockStore, issues: List<SystemIssue>, resolve: (SystemIssue) -> Unit,
    requireNotices: () -> Unit) {
    val book = store.state.book
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf("") }
    var restore by remember { mutableStateOf<Book?>(null) }
    val audio = remember { requireNotNull(context.getSystemService(AudioManager::class.java)) }
    var level by remember { mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_ALARM)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1200)
            level = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = book.exportSettings().toByteArray()
                    require(bytes.size <= MAX_BACKUP)
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                }.isSuccess
            }
            context.message(if (success) "已匯出設定" else "匯出失敗，請換個位置")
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
            if (data == null) context.message("備份無效，已保留原設定")
            else restore = data
        }
    }
    val fadeOptions = listOf(0, 10, 30, 60)
    fun fadeTitle(value: Int) = if (value == 0) "關閉" else "$value 秒"
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val warnings = issues.filterNot { it == SystemIssue.VOLUME }
            if (warnings.isNotEmpty()) Panel {
                warnings.forEach { item -> OptionRow(item.message, danger = true) { resolve(item) } }
            }
            Panel {
                ToneRow(book.tone, "預設鈴聲") { tone -> store.changeBook { it.copy(tone = tone ?: Tone()) } }
                val muted = SystemIssue.VOLUME in issues
                OptionRow("系統鬧鐘音量", if (muted) "靜音" else "$level / ${audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)}",
                    danger = muted) { resolve(SystemIssue.VOLUME) }
                OptionRow("漸強", fadeTitle(book.fade)) { dialog = "fade" }
                OptionRow("貪睡", "${book.snooze} 分鐘") { dialog = "snooze" }
            }
            Panel {
                OptionRow("外放測試", icon = Icons.AutoMirrored.Rounded.VolumeUp) {
                    context.startActivity(Intent(context, ProbeActivity::class.java))
                }
                OptionRow("桌面天氣", icon = Icons.Rounded.WbSunny) {
                    context.startActivity(Intent(context, WeatherActivity::class.java))
                }
                OptionRow("加入時鐘桌面小工具", "4 × 2", Icons.Rounded.Widgets) {
                    val widgets = AppWidgetManager.getInstance(context)
                    val sent = runCatching {
                        widgets.isRequestPinAppWidgetSupported && widgets.requestPinAppWidget(
                            ComponentName(context, MorningWidget::class.java), null, null)
                    }.getOrDefault(false)
                    if (!sent) context.message("請長按桌面，從小工具選擇 Q晨響")
                }
            }
            Panel {
                OptionRow("匯出設定", icon = Icons.Rounded.FileUpload) { export.launch("Q-Alarm.json") }
                OptionRow("匯入設定", icon = Icons.Rounded.FileDownload) {
                    load.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                }
                OptionRow("上班日日曆", "2025–2027", Icons.Rounded.Event) { dialog = "calendar" }
            }
            Text("Q晨響  1.1.0", Modifier.align(Alignment.CenterHorizontally),
                color = dawn.onSurfaceVariant, fontSize = 13.sp)
        }
    }
    val close = { dialog = "" }
    when (dialog) {
        "fade" -> PickOne("漸強", fadeOptions.map { fadeTitle(it) }, fadeOptions.indexOf(book.fade), close) { i ->
            store.changeBook { it.copy(fade = fadeOptions[i]) }
        }
        "snooze" -> {
            var input by rememberSaveable { mutableStateOf(book.snooze.toString()) }
            val amount = input.toIntOrNull() ?: 0
            AlertDialog(onDismissRequest = close, title = { Text("貪睡時間") },
                text = {
                    OutlinedTextField(input, { if (it.length <= 2 && it.all(Char::isDigit)) input = it },
                        label = { Text("分鐘（1–60）") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }, confirmButton = {
                    TextButton({
                        store.changeBook { it.copy(snooze = amount) }
                        close()
                    }, enabled = amount in 1..60) { Text("儲存") }
                }, dismissButton = { TextButton(close) { Text("取消") } })
        }
        "calendar" -> AlertDialog(onDismissRequest = close, title = { Text("台灣上班日") },
            text = { Text(TaiwanCalendar.attribution + "\n\n其他年份暫依週一至週五。") },
            confirmButton = { TextButton(close) { Text("知道了") } })
    }
    restore?.let { incoming ->
        Confirm("取代目前設定？",
            "匯入 ${incoming.groups.size} 個群組、${incoming.alarms.size} 個鬧鐘，並清除貪睡。鈴聲檔案需另行保留。", "匯入",
            { restore = null }) {
            store.changeBook(store.state.book.alarms.map { it.id }.toSet()) { incoming }
            requireNotices()
            context.message("已匯入設定")
        }
    }
}
