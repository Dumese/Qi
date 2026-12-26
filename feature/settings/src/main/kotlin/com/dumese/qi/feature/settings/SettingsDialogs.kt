package com.dumese.qi.feature.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.dumese.qi.core.common.crash.CrashLogger
import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.ClearDataType
import com.dumese.qi.core.model.ClearTimeRange
import com.dumese.qi.core.model.SearchEngine

private const val MAX_CRASH_LOG_SHARE_CHARS = 100_000

@Composable
internal fun SearchEnginePickerDialog(
    searchEngines: List<SearchEngine>,
    currentId: Long,
    onSelect: (Long) -> Unit,
    onAddCustom: () -> Unit,
    onDeleteCustom: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_search_engine)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                searchEngines.forEach { engine ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = engine.id == currentId,
                                onClick = { onSelect(engine.id) },
                                role = Role.RadioButton,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = engine.id == currentId, onClick = null)
                        Text(engine.name, modifier = Modifier.weight(1f).padding(start = 8.dp))
                        if (!engine.builtIn) {
                            IconButton(onClick = { onDeleteCustom(engine.id) }) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.settings_delete),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
        dismissButton = {
            TextButton(onClick = onAddCustom) {
                Text(stringResource(R.string.settings_custom_engine_add))
            }
        },
    )
}

@Composable
internal fun AddSearchEngineDialog(
    onConfirm: (name: String, template: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var template by remember { mutableStateOf("https://") }
    val templateValid = template.contains("%s") &&
        (template.startsWith("http://", ignoreCase = true) || template.startsWith("https://", ignoreCase = true))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_custom_engine_add)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.settings_custom_engine_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = template,
                    onValueChange = { template = it },
                    label = { Text(stringResource(R.string.settings_custom_engine_template)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, template) },
                enabled = name.isNotBlank() && templateValid,
            ) { Text(stringResource(R.string.settings_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
internal fun ClearBrowsingDataDialog(
    onConfirm: (ClearTimeRange, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedRange by remember { mutableStateOf(ClearTimeRange.All) }
    var clearHistory by remember { mutableStateOf(true) }
    var clearCookies by remember { mutableStateOf(false) }
    var clearCache by remember { mutableStateOf(false) }
    var clearDownloads by remember { mutableStateOf(false) }
    val hasSelection = clearHistory || clearCookies || clearCache || clearDownloads
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_clear_data)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                ClearTimeRange.entries.forEach { range ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selectedRange == range,
                                onClick = { selectedRange = range },
                                role = Role.RadioButton,
                            ),
                    ) {
                        RadioButton(selected = selectedRange == range, onClick = null)
                        Text(clearTimeRangeLabel(range), modifier = Modifier.padding(start = 8.dp))
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                AccessibleCheckboxRow(
                    label = stringResource(R.string.settings_clear_history),
                    checked = clearHistory,
                    onCheckedChange = { clearHistory = it },
                )
                AccessibleCheckboxRow(
                    label = stringResource(R.string.settings_clear_cookies),
                    checked = clearCookies,
                    onCheckedChange = { clearCookies = it },
                )
                AccessibleCheckboxRow(
                    label = stringResource(R.string.settings_clear_cache),
                    checked = clearCache,
                    onCheckedChange = { clearCache = it },
                )
                AccessibleCheckboxRow(
                    label = stringResource(R.string.settings_clear_downloads),
                    checked = clearDownloads,
                    onCheckedChange = { clearDownloads = it },
                )
                if (selectedRange != ClearTimeRange.All && (clearCookies || clearCache)) {
                    Text(
                        text = stringResource(R.string.settings_clear_cookies_all_time_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = hasSelection,
                onClick = { onConfirm(selectedRange, clearHistory, clearCookies, clearCache, clearDownloads) },
            ) {
                Text(stringResource(R.string.settings_clear_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_cancel))
            }
        },
    )
}

@Composable
internal fun ClearOnExitDialog(
    initialSelection: Set<ClearDataType>,
    onConfirm: (Set<ClearDataType>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(initialSelection) { mutableStateOf(initialSelection) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_clear_on_exit)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                ClearDataType.entries.forEach { type ->
                    val checked = type in selected
                    AccessibleCheckboxRow(
                        label = clearDataTypeLabel(type),
                        checked = checked,
                        onCheckedChange = { on -> selected = if (on) selected + type else selected - type },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected) }) { Text(stringResource(R.string.settings_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
internal fun AboutQiDialog(
    context: Context,
    appVersion: String,
    onDismiss: () -> Unit,
) {
    val crashLogs = remember {
        CrashLogger.listLogs(context).sortedByDescending { it.lastModified() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_about_title)) },
        text = {
            Text(
                text = stringResource(R.string.settings_about_body, appVersion, crashLogs.size),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        dismissButton = if (crashLogs.isNotEmpty()) {
            {
                Row {
                    TextButton(
                        onClick = {
                            val text = runCatching {
                                crashLogs.first().readText().takeLast(MAX_CRASH_LOG_SHARE_CHARS)
                            }.getOrDefault("")
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(share, null))
                        },
                    ) { Text(stringResource(R.string.settings_export_crash_log)) }
                    TextButton(
                        onClick = {
                            CrashLogger.clearLogs(context)
                            onDismiss()
                        },
                    ) { Text(stringResource(R.string.settings_clear_confirm)) }
                }
            }
        } else null,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_ok))
            }
        },
    )
}

@Composable
internal fun ProxyExportWarningDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_export_backup)) },
        text = { Text(stringResource(R.string.settings_backup_proxy_warning)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.settings_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
internal fun ImportBackupSummaryDialog(
    payload: BackupPayload,
    onConfirm: (replaceExisting: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var replaceExisting by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_import_backup)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    stringResource(
                        R.string.settings_backup_summary,
                        payload.schemaVersion,
                        payload.customSearchEngines.size,
                        payload.siteSettings.size,
                        payload.filterLists.size,
                        payload.proxySubscriptions.size,
                        payload.proxyNodes.size,
                        payload.locationProfiles.size,
                    ),
                )
                AccessibleCheckboxRow(
                    label = stringResource(R.string.settings_backup_replace),
                    checked = replaceExisting,
                    onCheckedChange = { replaceExisting = it },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(replaceExisting) }) { Text(stringResource(R.string.settings_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
internal fun TextZoomDialog(
    initialZoom: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var zoom by remember { mutableIntStateOf(initialZoom.coerceIn(50, 200)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_text_zoom)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.settings_text_zoom_value, zoom),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Slider(
                    value = zoom.toFloat(),
                    onValueChange = { raw -> zoom = (raw / 10f).roundToInt() * 10 },
                    valueRange = 50f..200f,
                    steps = 14,
                )
                Text(
                    text = stringResource(R.string.settings_text_zoom_preview),
                    fontSize = (14f * zoom / 100f).sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = { zoom = 100 },
                    enabled = zoom != 100,
                ) {
                    Text(stringResource(R.string.settings_text_zoom_reset))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(zoom) }) { Text(stringResource(R.string.settings_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}
