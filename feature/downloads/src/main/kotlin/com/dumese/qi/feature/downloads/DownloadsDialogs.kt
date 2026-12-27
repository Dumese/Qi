package com.dumese.qi.feature.downloads

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.model.DownloadTask
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.ui.component.QiAlertDialog
import com.dumese.qi.core.ui.component.QiModalBottomSheet
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddDownloadDialog(
    defaultThreads: Int,
    isProxyActive: Boolean,
    onConfirm: (url: String, fileName: String, threads: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var url by remember { mutableStateOf("") }
    var fileName by remember { mutableStateOf("") }
    val threadSliderState = remember(defaultThreads) {
        SliderState(
            value = defaultThreads.coerceIn(1, 16).toFloat(),
            steps = 14,
            trackRange = 1f..16f,
        )
    }
    val threads = threadSliderState.value.roundToInt().coerceIn(1, 16)
    val urlValid = url.trim().let {
        it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
    }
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
                text = stringResource(R.string.downloads_add),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(R.string.downloads_url_hint)) },
                singleLine = true,
                trailingIcon = {
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                            if (clip.isNotEmpty()) url = clip
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.downloads_paste),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text(stringResource(R.string.downloads_filename_optional)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.downloads_threads, threads),
                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                modifier = Modifier.padding(top = 4.dp),
            )
            Slider(
                state = threadSliderState,
                onValueChange = { threadSliderState.value = it },
            )
            if (isProxyActive) {
                Text(
                    text = stringResource(R.string.downloads_via_proxy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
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
                    Text(stringResource(R.string.downloads_cancel))
                }
                Button(
                    onClick = { onConfirm(url, fileName, threads) },
                    enabled = urlValid,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.downloads_start))
                }
            }
        }
    }
}

@Composable
internal fun CancelDownloadDialog(
    task: DownloadTask,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.downloads_cancel_confirm_title)) },
        text = { Text(stringResource(R.string.downloads_cancel_confirm_message, task.fileName)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.downloads_cancel_task),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.downloads_cancel))
            }
        },
    )
}

@Composable
internal fun DeleteDownloadDialog(
    task: DownloadTask,
    onConfirm: (alsoDeleteFile: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var alsoDeleteFile by remember { mutableStateOf(false) }
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.downloads_delete_title)) },
        text = {
            Column {
                Text(task.fileName)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = alsoDeleteFile,
                            onValueChange = { alsoDeleteFile = it },
                            role = Role.Checkbox,
                        )
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = alsoDeleteFile, onCheckedChange = null)
                    Text(
                        text = stringResource(R.string.downloads_also_delete_file),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(alsoDeleteFile) }) {
                Text(
                    text = stringResource(R.string.downloads_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.downloads_cancel))
            }
        },
    )
}

@Composable
internal fun BatchDeleteDownloadsDialog(
    count: Int,
    onConfirm: (alsoDeleteFile: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var alsoDeleteFile by remember { mutableStateOf(false) }
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.downloads_delete_title)) },
        text = {
            Column {
                Text(stringResource(R.string.downloads_delete_selected_message, count))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = alsoDeleteFile,
                            onValueChange = { alsoDeleteFile = it },
                            role = Role.Checkbox,
                        )
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = alsoDeleteFile, onCheckedChange = null)
                    Text(
                        text = stringResource(R.string.downloads_also_delete_file),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(alsoDeleteFile) }) {
                Text(
                    text = stringResource(R.string.downloads_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.downloads_cancel))
            }
        },
    )
}

@Composable
internal fun ClearCompletedConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.downloads_clear_completed)) },
        text = { Text(stringResource(R.string.downloads_clear_completed_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.downloads_clear_completed),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.downloads_cancel))
            }
        },
    )
}
