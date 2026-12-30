package xyz.qbie.qalarm

import android.content.Context
import android.content.Intent
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal inline fun <reified T : Any> formState(crossinline create: () -> T): MutableState<T> {
    val saver = Saver<T, String>(
        save = { clockJson.encodeToString(it) },
        restore = { clockJson.decodeFromString<T>(it) }
    )
    return rememberSaveable(stateSaver = saver) { mutableStateOf(create()) }
}

internal fun Context.message(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = dawn.surface) {
        Column(Modifier.padding(vertical = 4.dp), content = content)
    }
}

@Composable
internal fun OptionRow(
    label: String,
    value: String = "",
    icon: ImageVector? = null,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = dawn.primary, modifier = Modifier.size(21.dp))
        Text(label, Modifier.weight(1f), fontSize = 16.sp, color = if (danger) dawn.error else dawn.onSurface)
        if (value.isNotBlank()) Text(value, Modifier.widthIn(max = 152.dp), maxLines = 1,
            overflow = TextOverflow.Ellipsis, color = dawn.onSurfaceVariant, fontSize = 14.sp)
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(19.dp), tint = dawn.onSurfaceVariant)
    }
}

@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 16.sp)
        Switch(checked, onCheckedChange = null, modifier = Modifier.heightIn(min = 48.dp))
    }
}

@Composable
internal fun Editor(
    title: String,
    enabled: Boolean,
    dismiss: () -> Unit,
    save: () -> Unit,
    dirty: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val exit: () -> Unit = {
        if (dirty) confirmDiscard = true else dismiss()
    }
    Dialog(onDismissRequest = exit, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        Surface(Modifier.fillMaxSize(), color = dawn.background) {
            Column(Modifier.safeDrawingPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.widthIn(max = 580.dp).fillMaxWidth().padding(10.dp, 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(exit) { Icon(Icons.Rounded.Close, tr(R.string.cancel)) }
                    Text(title, Modifier.weight(1f).semantics { heading() },
                        fontWeight = FontWeight.SemiBold, fontSize = 21.sp)
                    TextButton(save, enabled = enabled) { Text(tr(R.string.save), fontSize = 17.sp) }
                }
                Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
            }
        }
        if (confirmDiscard) {
            val keepEditing = { confirmDiscard = false }
            AlertDialog(onDismissRequest = keepEditing,
                title = { Text(tr(R.string.check16_discard_title)) },
                confirmButton = {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Button({
                            keepEditing()
                            save()
                        }, Modifier.fillMaxWidth(), enabled = enabled) { Text(tr(R.string.check16_save)) }
                        TextButton(keepEditing, Modifier.fillMaxWidth()) { Text(tr(R.string.check16_keep)) }
                        TextButton(dismiss, Modifier.fillMaxWidth()) {
                            Text(tr(R.string.check16_discard), color = dawn.error)
                        }
                    }
                })
        }
    }
}

@Composable
internal fun PickOne(title: String, options: List<String>, current: Int, close: () -> Unit, pick: (Int) -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
            options.forEachIndexed { index, text ->
                Row(Modifier.fillMaxWidth().selectable(index == current, role = Role.RadioButton) {
                    close()
                    pick(index)
                }.heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(index == current, null)
                    Text(text, Modifier.padding(start = 14.dp), fontSize = 16.sp)
                }
            }
        }
    }, confirmButton = { TextButton(close) { Text(tr(R.string.cancel)) } })
}

@Composable
internal fun Confirm(title: String, message: String, yes: String, close: () -> Unit, accept: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) },
        text = { Text(message) }, confirmButton = {
            TextButton({ close(); accept() }) { Text(yes, color = dawn.error) }
        }, dismissButton = { TextButton(close) { Text(tr(R.string.cancel)) } })
}

@Composable
internal fun ToneRow(
    tone: Tone?,
    label: String = tr(R.string.tone),
    inherit: String? = null,
    update: (Tone?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var show by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    require(uri.scheme == "content" && uri.toString().length <= 4096)
                    val resolver = context.contentResolver
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                        ?.trim()?.take(160).orEmpty().ifBlank { tr(R.string.custom_sound) }
                    Tone(uri.toString(), name)
                }.getOrNull()
            }
            if (result == null) context.message(tr(R.string.sound_permission))
            else update(result)
        }
    }
    val name = when {
        tone == null -> inherit ?: tr(R.string.default_chime)
        tone.uri.isBlank() -> tr(R.string.default_chime)
        !context.readableTone(tone) -> tr(R.string.choose_again)
        else -> tone.name
    }
    OptionRow(label, name) { show = true }
    if (show) {
        val options = listOfNotNull(inherit, tr(R.string.default_chime), tr(R.string.pick_sound))
        val selected = when {
            tone == null -> 0
            tone.uri.isEmpty() -> options.lastIndex - 1
            else -> options.lastIndex
        }
        PickOne(label, options, selected, { show = false }) {
            when (it) {
                options.lastIndex -> pick.launch(arrayOf("audio/*", "application/ogg", "application/x-flac"))
                options.lastIndex - 1 -> update(Tone())
                else -> update(null)
            }
        }
    }
}
