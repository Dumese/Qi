package com.dumese.qi.feature.downloads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.clip
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.chromeCardShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.download.DownloadManager
import com.dumese.qi.core.model.DownloadStatus
import com.dumese.qi.core.model.DownloadTask
import com.dumese.qi.core.model.NewDownloadRequest
import com.dumese.qi.core.ui.component.QiEmptyState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

@Serializable
data object DownloadsNavKey : NavKey

fun EntryProviderScope<NavKey>.downloadsEntries(
    onBack: () -> Unit = {},
) {
    entry<DownloadsNavKey> {
        DownloadsRoute(onBack = onBack)
    }
}

data class DownloadsUiState(
    val showCompleted: Boolean = false,
    val activeCount: Int = 0,
    val completedCount: Int = 0,
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val items: List<DownloadTask> = emptyList(),
)

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadManager: DownloadManager,
) : ViewModel() {

    private val showCompleted = MutableStateFlow(false)
    private val searchQuery = MutableStateFlow("")
    private val isSearching = MutableStateFlow(false)

    val uiState: StateFlow<DownloadsUiState> = combine(
        downloadManager.tasks,
        showCompleted,
        searchQuery,
        isSearching,
    ) { all, completedTab, query, searching ->
        val active = all.filter { it.isInProgressTab }
        val completed = all.filter { it.status == DownloadStatus.Completed }
        val tabItems = if (completedTab) completed else active
        val filtered = if (searching && query.isNotBlank()) {
            val q = query.trim().lowercase()
            tabItems.filter { it.fileName.lowercase().contains(q) || it.url.lowercase().contains(q) }
        } else {
            tabItems
        }
        DownloadsUiState(
            showCompleted = completedTab,
            activeCount = active.size,
            completedCount = completed.size,
            searchQuery = query,
            isSearching = searching,
            items = filtered,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DownloadsUiState(),
    )

    fun setTab(completed: Boolean) {
        showCompleted.value = completed
    }

    fun startSearch() {
        isSearching.value = true
    }

    fun closeSearch() {
        isSearching.value = false
        searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun addManualDownload(url: String, threads: Int) {
        if (url.isBlank()) return
        viewModelScope.launch {
            downloadManager.enqueue(
                NewDownloadRequest(
                    url = url.trim(),
                    threadCount = threads,
                ),
            )
        }
    }

    fun pause(id: Long) = downloadManager.pause(id)
    fun resume(id: Long) = downloadManager.resume(id)
    fun cancel(id: Long) = downloadManager.cancel(id)
    fun retry(id: Long) = downloadManager.retry(id)
    fun delete(id: Long, deleteFile: Boolean) = downloadManager.delete(id, deleteFile)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadsRoute(
    onBack: () -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showAddDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<DownloadTask?>(null) }

    val copiedText = stringResource(R.string.downloads_link_copied)
    val openErrorText = stringResource(R.string.downloads_open_error)

    fun openFile(task: DownloadTask) {
        val uriStr = task.destUri ?: return
        val uri = Uri.parse(uriStr)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, task.mime.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, null)) }
            .onFailure { scope.launch { snackbarHostState.showSnackbar(openErrorText) } }
    }

    fun shareFile(task: DownloadTask) {
        val uriStr = task.destUri
        val intent = if (uriStr != null) {
            Intent(Intent.ACTION_SEND).apply {
                type = task.mime.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, Uri.parse(uriStr))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, task.url)
            }
        }
        runCatching { context.startActivity(Intent.createChooser(intent, null)) }
    }

    fun copyUrl(url: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Download URL", url))
        scope.launch { snackbarHostState.showSnackbar(copiedText) }
    }

    val pageBackground = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        containerColor = pageBackground,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBackground,
                    scrolledContainerColor = pageBackground,
                ),
                title = {
                    AnimatedContent(
                        targetState = uiState.isSearching,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                        label = "downloads_search_title",
                    ) { searching ->
                        if (searching) {
                            TextField(
                                value = uiState.searchQuery,
                                onValueChange = viewModel::updateSearchQuery,
                                placeholder = { Text(stringResource(R.string.downloads_title)) },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(stringResource(R.string.downloads_title))
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (uiState.isSearching) viewModel.closeSearch() else onBack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.downloads_back),
                        )
                    }
                },
                actions = {
                    if (uiState.isSearching) {
                        IconButton(onClick = viewModel::closeSearch) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                        }
                    } else {
                        IconButton(onClick = viewModel::startSearch) {
                            Icon(Icons.Rounded.Search, contentDescription = null)
                        }
                        IconButton(onClick = { showAddDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.downloads_add),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !uiState.showCompleted,
                    onClick = { viewModel.setTab(false) },
                    label = { Text(stringResource(R.string.downloads_tab_active, uiState.activeCount)) },
                )
                FilterChip(
                    selected = uiState.showCompleted,
                    onClick = { viewModel.setTab(true) },
                    label = { Text(stringResource(R.string.downloads_tab_completed)) },
                )
            }

            AnimatedContent(
                targetState = uiState.showCompleted to uiState.items,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
                contentKey = { it.first },
                modifier = Modifier.fillMaxSize(),
                label = "downloads_tab_content",
            ) { (showCompleted, itemsSnapshot) ->
                if (itemsSnapshot.isEmpty()) {
                    QiEmptyState(
                        title = if (showCompleted) {
                            stringResource(R.string.downloads_empty_completed)
                        } else {
                            stringResource(R.string.downloads_empty_active)
                        },
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(items = itemsSnapshot, key = { _, task -> task.id }) { idx, task ->
                            val position = chromeCardPosition(idx, itemsSnapshot.size)
                            Box(modifier = Modifier.animateItem()) {
                                if (showCompleted) {
                                    CompletedDownloadCard(
                                        position = position,
                                        task = task,
                                        onOpen = { openFile(task) },
                                        onShare = { shareFile(task) },
                                        onCopyUrl = { copyUrl(task.url) },
                                        onDelete = { deleteCandidate = task },
                                    )
                                } else {
                                    ActiveDownloadCard(
                                        position = position,
                                        task = task,
                                        onPause = { viewModel.pause(task.id) },
                                        onResume = { viewModel.resume(task.id) },
                                        onRetry = { viewModel.retry(task.id) },
                                        onCancel = { viewModel.cancel(task.id) },
                                        onCopyUrl = { copyUrl(task.url) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var url by remember { mutableStateOf("") }
        var threads by remember { mutableIntStateOf(4) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(stringResource(R.string.downloads_add)) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.downloads_url_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.downloads_threads, threads),
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Slider(
                        value = threads.toFloat(),
                        onValueChange = { threads = it.roundToInt().coerceIn(1, 16) },
                        valueRange = 1f..16f,
                        steps = 14,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addManualDownload(url, threads)
                        showAddDialog = false
                    },
                    enabled = url.trim().startsWith("http://") || url.trim().startsWith("https://"),
                ) {
                    Text(stringResource(R.string.downloads_start))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(stringResource(R.string.downloads_cancel))
                }
            },
        )
    }

    deleteCandidate?.let { task ->
        var alsoDeleteFile by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.downloads_delete_title)) },
            text = {
                Column {
                    Text(task.fileName)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { alsoDeleteFile = !alsoDeleteFile }
                            .padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = alsoDeleteFile,
                            onCheckedChange = { alsoDeleteFile = it },
                        )
                        Text(
                            text = stringResource(R.string.downloads_also_delete_file),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(task.id, alsoDeleteFile)
                        deleteCandidate = null
                    },
                ) {
                    Text(stringResource(R.string.downloads_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(stringResource(R.string.downloads_cancel))
                }
            },
        )
    }
}

@Composable
private fun ActiveDownloadCard(
    position: ChromeCardPosition,
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onCopyUrl: () -> Unit,
) {
    val shape = chromeCardShape(position)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(10.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (task.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { task.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    val statusLabel = when (task.status) {
                        DownloadStatus.Queued -> stringResource(R.string.downloads_status_queued)
                        DownloadStatus.Running -> stringResource(R.string.downloads_status_running)
                        DownloadStatus.Paused -> stringResource(R.string.downloads_status_paused)
                        DownloadStatus.Merging -> stringResource(R.string.downloads_status_merging)
                        DownloadStatus.Failed -> stringResource(R.string.downloads_status_failed)
                        else -> task.status.name
                    }
                    val meta = buildString {
                        append(statusLabel)
                        if (task.speedBytesPerSec > 0L) {
                            append(" · ${formatBytes(task.speedBytesPerSec)}/s")
                        }
                        append(" · ${formatBytes(task.downloadedBytes)}")
                        if (task.totalBytes > 0L) {
                            append(" / ${formatBytes(task.totalBytes)}")
                        }
                        if (task.speedBytesPerSec > 0L && task.totalBytes > task.downloadedBytes) {
                            val etaSec = (task.totalBytes - task.downloadedBytes) / task.speedBytesPerSec
                            append(" · ${formatEta(etaSec)}")
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when (task.status) {
                    DownloadStatus.Running, DownloadStatus.Queued -> IconButton(onClick = onPause) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = stringResource(R.string.downloads_pause),
                        )
                    }
                    DownloadStatus.Paused -> IconButton(onClick = onResume) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.downloads_resume),
                        )
                    }
                    DownloadStatus.Failed -> IconButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.downloads_retry),
                        )
                    }
                    else -> Unit
                }
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.Rounded.Cancel,
                        contentDescription = stringResource(R.string.downloads_cancel),
                    )
                }
            }
            if (!task.error.isNullOrBlank() && task.status == DownloadStatus.Failed) {
                Text(
                    text = task.error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 54.dp, end = 12.dp, top = 4.dp),
                )
            }
            if (!task.supportsRange && task.status == DownloadStatus.Running) {
                AssistChip(
                    onClick = onCopyUrl,
                    label = { Text(stringResource(R.string.downloads_non_resumable)) },
                    modifier = Modifier.padding(start = 54.dp, top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun CompletedDownloadCard(
    position: ChromeCardPosition,
    task: DownloadTask,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCopyUrl: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    var showMenu by remember { mutableStateOf(false) }
    val shape = chromeCardShape(position)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .clickable(onClick = onOpen),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(10.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.fileName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildString {
                    append(formatBytes(if (task.totalBytes > 0L) task.totalBytes else task.downloadedBytes))
                    task.completedAt?.let {
                        append(" · ${dateFormat.format(Date(it))}")
                    }
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.downloads_title),
                        modifier = Modifier.size(20.dp),
                    )
                }
                ChromePopupMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    minWidth = 180.dp,
                ) {
                    ChromePopupMenuItem(
                        text = stringResource(R.string.downloads_share),
                        leadingIcon = Icons.Rounded.Share,
                        onClick = {
                            showMenu = false
                            onShare()
                        },
                    )
                    ChromePopupMenuItem(
                        text = stringResource(R.string.downloads_copy_link),
                        leadingIcon = Icons.Rounded.ContentCopy,
                        onClick = {
                            showMenu = false
                            onCopyUrl()
                        },
                    )
                    ChromePopupMenuItem(
                        text = stringResource(R.string.downloads_delete),
                        leadingIcon = Icons.Rounded.Delete,
                        onClick = {
                            showMenu = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024f * 1024f * 1024f))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024f * 1024f))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024f)
    else -> "$bytes B"
}

private fun formatEta(seconds: Long): String = when {
    seconds >= 3600L -> "${seconds / 3600L}h ${(seconds % 3600L) / 60L}m"
    seconds >= 60L -> "${seconds / 60L}m ${seconds % 60L}s"
    else -> "${seconds}s"
}
