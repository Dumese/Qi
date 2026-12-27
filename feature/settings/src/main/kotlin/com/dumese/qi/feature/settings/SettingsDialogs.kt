package com.dumese.qi.feature.settings

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.ui.component.QiAlertDialog
import com.dumese.qi.core.ui.component.QiModalBottomSheet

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
    QiAlertDialog(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddSearchEngineDialog(
    onConfirm: (name: String, template: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var template by remember { mutableStateOf("https://") }
    val templateValid = template.contains("%s") &&
        (template.startsWith("http://", ignoreCase = true) || template.startsWith("https://", ignoreCase = true))
    QiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_custom_engine_add),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_cancel))
                }
                Button(
                    onClick = { onConfirm(name, template) },
                    enabled = name.isNotBlank() && templateValid,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_ok))
                }
            }
        }
    }
}

internal data class BrowsingStorageStats(
    val historyCount: Int = 0,
    val downloadCount: Int = 0,
    val cacheBytes: Long = 0L,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClearBrowsingDataDialog(
    storageStats: BrowsingStorageStats? = null,
    onConfirm: (ClearTimeRange, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var selectedRange by remember { mutableStateOf(ClearTimeRange.All) }
    var clearHistory by remember { mutableStateOf(true) }
    var clearCookies by remember { mutableStateOf(false) }
    var clearCache by remember { mutableStateOf(false) }
    var clearDownloads by remember { mutableStateOf(false) }
    val hasSelection = clearHistory || clearCookies || clearCache || clearDownloads
    QiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_clear_data),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 4.dp),
            )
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
            val historySuffix = storageStats?.let {
                " " + stringResource(R.string.settings_clear_stat_items, it.historyCount)
            }.orEmpty()
            val cacheSuffix = storageStats?.let {
                " " + stringResource(
                    R.string.settings_clear_stat_cache,
                    Formatter.formatShortFileSize(context, it.cacheBytes),
                )
            }.orEmpty()
            val downloadSuffix = storageStats?.let {
                " " + stringResource(R.string.settings_clear_stat_items, it.downloadCount)
            }.orEmpty()
            AccessibleCheckboxRow(
                label = stringResource(R.string.settings_clear_history) + historySuffix,
                checked = clearHistory,
                onCheckedChange = { clearHistory = it },
            )
            AccessibleCheckboxRow(
                label = stringResource(R.string.settings_clear_cookies),
                checked = clearCookies,
                onCheckedChange = { clearCookies = it },
            )
            AccessibleCheckboxRow(
                label = stringResource(R.string.settings_clear_cache) + cacheSuffix,
                checked = clearCache,
                onCheckedChange = { clearCache = it },
            )
            AccessibleCheckboxRow(
                label = stringResource(R.string.settings_clear_downloads) + downloadSuffix,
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_cancel))
                }
                Button(
                    enabled = hasSelection,
                    onClick = { onConfirm(selectedRange, clearHistory, clearCookies, clearCache, clearDownloads) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_clear_confirm))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClearOnExitDialog(
    initialSelection: Set<ClearDataType>,
    onConfirm: (Set<ClearDataType>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(initialSelection) { mutableStateOf(initialSelection) }
    QiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_clear_on_exit),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            ClearDataType.entries.forEach { type ->
                val checked = type in selected
                AccessibleCheckboxRow(
                    label = clearDataTypeLabel(type),
                    checked = checked,
                    onCheckedChange = { on -> selected = if (on) selected + type else selected - type },
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_cancel))
                }
                Button(
                    onClick = { onConfirm(selected) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_ok))
                }
            }
        }
    }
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
    QiAlertDialog(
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
                    ) {
                        Text(
                            text = stringResource(R.string.settings_clear_confirm),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        } else null,
        confirmButton = {
            FilledTonalButton(onClick = onDismiss) {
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
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_export_backup)) },
        text = { Text(stringResource(R.string.settings_backup_proxy_warning)) },
        confirmButton = {
            FilledTonalButton(onClick = onConfirm) { Text(stringResource(R.string.settings_ok)) }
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
    QiAlertDialog(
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
            FilledTonalButton(onClick = { onConfirm(replaceExisting) }) { Text(stringResource(R.string.settings_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextZoomDialog(
    initialZoom: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sliderState = remember(initialZoom) {
        SliderState(
            value = initialZoom.coerceIn(50, 200).toFloat(),
            steps = 14,
            trackRange = 50f..200f,
        )
    }
    val zoom = ((sliderState.value / 10f).roundToInt() * 10).coerceIn(50, 200)
    QiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_text_zoom),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.settings_text_zoom_value, zoom),
                style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
            Slider(
                state = sliderState,
                onValueChange = { raw -> sliderState.value = ((raw / 10f).roundToInt() * 10).toFloat() },
            )
            Text(
                text = stringResource(R.string.settings_text_zoom_preview),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = (14f * zoom / 100f).sp,
                    lineHeight = (20f * zoom / 100f).sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = { sliderState.value = 100f },
                enabled = zoom != 100,
            ) {
                Text(stringResource(R.string.settings_text_zoom_reset))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_cancel))
                }
                Button(
                    onClick = { onConfirm(zoom) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_ok))
                }
            }
        }
    }
}
