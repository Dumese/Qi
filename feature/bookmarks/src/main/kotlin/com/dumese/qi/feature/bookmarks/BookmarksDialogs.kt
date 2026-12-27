package com.dumese.qi.feature.bookmarks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.common.url.ResolvedInput
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.model.Bookmark
import com.dumese.qi.core.ui.component.QiAlertDialog
import com.dumese.qi.core.ui.component.QiModalBottomSheet

@Composable
internal fun CreateFolderDialog(
    onConfirm: (name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var folderName by remember { mutableStateOf("") }
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bookmarks_new_folder)) },
        text = {
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                label = { Text(stringResource(R.string.bookmarks_folder_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            FilledTonalButton(
                onClick = { onConfirm(folderName) },
                enabled = folderName.isNotBlank(),
            ) {
                Text(stringResource(R.string.bookmarks_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.bookmarks_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateBookmarkDialog(
    onConfirm: (title: String, url: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    val urlValid = UrlResolver.resolve(url) is ResolvedInput.Url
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
                text = stringResource(R.string.bookmarks_new_bookmark),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.bookmarks_field_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(R.string.bookmarks_field_url)) },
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
                    Text(stringResource(R.string.bookmarks_cancel))
                }
                Button(
                    onClick = { onConfirm(title, url) },
                    enabled = urlValid,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.bookmarks_save))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditBookmarkDialog(
    item: Bookmark,
    targetFolders: List<Bookmark>,
    rootLabel: String,
    onConfirm: (title: String, url: String, parentId: Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(item) { mutableStateOf(item.title) }
    var url by remember(item) { mutableStateOf(item.url) }
    var parentId by remember(item) { mutableStateOf(item.parentId) }
    val urlValid = item.isFolder || UrlResolver.resolve(url) is ResolvedInput.Url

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
                text = stringResource(R.string.bookmarks_edit),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.bookmarks_field_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!item.isFolder) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.bookmarks_field_url)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (targetFolders.isNotEmpty() || parentId != null) {
                Text(
                    text = stringResource(R.string.bookmarks_folder_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                FolderPickerRow(
                    label = rootLabel,
                    selected = parentId == null,
                    onClick = { parentId = null },
                )
                targetFolders.forEach { folder ->
                    FolderPickerRow(
                        label = folder.title,
                        selected = parentId == folder.id,
                        onClick = { parentId = folder.id },
                    )
                }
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
                    Text(stringResource(R.string.bookmarks_cancel))
                }
                Button(
                    onClick = { onConfirm(title, url, parentId) },
                    enabled = title.isNotBlank() && urlValid,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.bookmarks_save))
                }
            }
        }
    }
}

@Composable
internal fun MoveBookmarksDialog(
    idsToMove: Set<Long>,
    initialParentId: Long?,
    targetFolders: List<Bookmark>,
    rootLabel: String,
    onConfirm: (targetParentId: Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    var targetParentId by remember(idsToMove) { mutableStateOf(initialParentId) }
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bookmarks_move)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                FolderPickerRow(
                    label = rootLabel,
                    selected = targetParentId == null,
                    onClick = { targetParentId = null },
                )
                targetFolders.forEach { folder ->
                    FolderPickerRow(
                        label = folder.title,
                        selected = targetParentId == folder.id,
                        onClick = { targetParentId = folder.id },
                    )
                }
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = { onConfirm(targetParentId) }) {
                Text(stringResource(R.string.bookmarks_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.bookmarks_cancel))
            }
        },
    )
}

@Composable
internal fun DeleteFolderConfirmDialog(
    folder: Bookmark,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bookmarks_delete_folder_title)) },
        text = { Text(stringResource(R.string.bookmarks_delete_folder_message, folder.title)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.bookmarks_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.bookmarks_cancel))
            }
        },
    )
}

@Composable
internal fun DeleteSelectedBookmarksDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bookmarks_delete)) },
        text = { Text(stringResource(R.string.bookmarks_delete_selected_message, count)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.bookmarks_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.bookmarks_cancel))
            }
        },
    )
}

@Composable
private fun FolderPickerRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton,
            )
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
