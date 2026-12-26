package com.dumese.qi.feature.downloads

import android.app.DownloadManager as AndroidDownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.download.DownloadManager
import com.dumese.qi.core.model.DownloadStatus
import com.dumese.qi.core.model.DownloadTask
import com.dumese.qi.core.model.NewDownloadRequest
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.proxy.ProxyController
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.chromeCardPosition
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data object DownloadsNavKey : NavKey

fun EntryProviderScope<NavKey>.downloadsEntries(
    onBack: () -> Unit = {},
) {
    entry<DownloadsNavKey> {
        DownloadsRoute(onBack = onBack)
    }
}

enum class DownloadsTab {
    Active,
    Completed,
    Cancelled,
}

data class DownloadsUiState(
    val selectedTab: DownloadsTab = DownloadsTab.Active,
    val activeCount: Int = 0,
    val completedCount: Int = 0,
    val cancelledCount: Int = 0,
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val defaultThreads: Int = 4,
    val isProxyActive: Boolean = false,
    val items: List<DownloadTask> = emptyList(),
)

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadManager: DownloadManager,
    userSettingsRepository: UserSettingsRepository,
    proxyController: ProxyController,
) : ViewModel() {

    private val selectedTab = MutableStateFlow(DownloadsTab.Active)
    private val searchQuery = MutableStateFlow("")
    private val isSearching = MutableStateFlow(false)

    val uiState: StateFlow<DownloadsUiState> = combine(
        combine(downloadManager.tasks, selectedTab, searchQuery, isSearching) { all, tab, query, searching ->
            Tuple(all, tab, query, searching)
        },
        userSettingsRepository.userSettings,
        proxyController.status,
    ) { tuple, settings, proxyStatus ->
        val active = tuple.all.filter { it.isInProgressTab }
        val completed = tuple.all.filter { it.status == DownloadStatus.Completed }
        val cancelled = tuple.all.filter { it.status == DownloadStatus.Cancelled }
        val tabItems = when (tuple.tab) {
            DownloadsTab.Active -> active
            DownloadsTab.Completed -> completed
            DownloadsTab.Cancelled -> cancelled
        }
        val filtered = if (tuple.searching && tuple.query.isNotBlank()) {
            val q = tuple.query.trim().lowercase()
            tabItems.filter { it.fileName.lowercase().contains(q) || it.url.lowercase().contains(q) }
        } else {
            tabItems
        }
        val proxyActive = proxyStatus.runtimeState == ProxyRuntimeState.Running &&
            proxyStatus.mode != ProxyMode.Direct
        DownloadsUiState(
            selectedTab = tuple.tab,
            activeCount = active.size,
            completedCount = completed.size,
            cancelledCount = cancelled.size,
            searchQuery = tuple.query,
            isSearching = tuple.searching,
            defaultThreads = settings.downloadThreads.coerceIn(1, 16),
            isProxyActive = proxyActive,
            items = filtered,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DownloadsUiState(),
    )

    private data class Tuple(
        val all: List<DownloadTask>,
        val tab: DownloadsTab,
        val query: String,
        val searching: Boolean,
    )

    fun setTab(tab: DownloadsTab) {
        selectedTab.value = tab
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

    fun addManualDownload(url: String, fileName: String, threads: Int) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        viewModelScope.launch {
            downloadManager.enqueue(
                NewDownloadRequest(
                    url = cleanUrl,
                    suggestedFileName = fileName.trim(),
                    threadCount = threads.coerceIn(1, 16),
                ),
            )
        }
    }

    fun pause(id: Long) = downloadManager.pause(id)
    fun resume(id: Long) = downloadManager.resume(id)
    fun cancel(id: Long) = downloadManager.cancel(id)
    fun retry(id: Long) = downloadManager.retry(id)
    fun delete(id: Long, deleteFile: Boolean) {
        viewModelScope.launch { downloadManager.delete(id, deleteFile) }
    }

    fun deleteMany(ids: Set<Long>, deleteFiles: Boolean) {
        viewModelScope.launch { downloadManager.deleteMany(ids.toList(), deleteFiles) }
    }

    fun clearCompletedRecords() {
        viewModelScope.launch { downloadManager.clearCompleted(sinceTimestamp = 0L) }
    }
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
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }

    var showAddDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<DownloadTask?>(null) }
    var cancelCandidate by remember { mutableStateOf<DownloadTask?>(null) }
    var selectedCompletedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
    var showClearCompletedConfirm by remember { mutableStateOf(false) }

    val inSelectionMode = selectedCompletedIds.isNotEmpty()
    val copiedText = stringResource(R.string.downloads_link_copied)
    val openErrorText = stringResource(R.string.downloads_open_error)

    BackHandler(enabled = inSelectionMode || uiState.isSearching) {
        when {
            inSelectionMode -> selectedCompletedIds = emptySet()
            uiState.isSearching -> viewModel.closeSearch()
        }
    }

    LaunchedEffect(uiState.isSearching) {
        if (uiState.isSearching) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(uiState.selectedTab) {
        if (uiState.selectedTab != DownloadsTab.Completed) selectedCompletedIds = emptySet()
    }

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

    fun openDownloadsFolder() {
        val intent = Intent(AndroidDownloadManager.ACTION_VIEW_DOWNLOADS)
        runCatching { context.startActivity(intent) }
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

    fun requestCancel(task: DownloadTask) {
        if (task.status == DownloadStatus.Merging) return
        if (task.downloadedBytes > 0L || task.status == DownloadStatus.Paused) {
            cancelCandidate = task
        } else {
            viewModel.cancel(task.id)
        }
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
                    if (inSelectionMode) {
                        Text(
                            text = stringResource(R.string.downloads_selected_count, selectedCompletedIds.size),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        AnimatedContent(
                            targetState = uiState.isSearching,
                            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                            label = "downloads_search_title",
                        ) { searching ->
                            if (searching) {
                                TextField(
                                    value = uiState.searchQuery,
                                    onValueChange = viewModel::updateSearchQuery,
                                    placeholder = { Text(stringResource(R.string.downloads_search_hint)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester),
                                )
                            } else {
                                Text(stringResource(R.string.downloads_title))
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            when {
                                inSelectionMode -> selectedCompletedIds = emptySet()
                                uiState.isSearching -> viewModel.closeSearch()
                                else -> onBack()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (inSelectionMode) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.downloads_back),
                        )
                    }
                },
                actions = {
                    when {
                        inSelectionMode -> {
                            IconButton(
                                onClick = {
                                    val allIds = uiState.items.map { it.id }.toSet()
                                    selectedCompletedIds = if (selectedCompletedIds.size == allIds.size) emptySet() else allIds
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SelectAll,
                                    contentDescription = stringResource(R.string.downloads_select_all),
                                )
                            }
                            IconButton(onClick = { showBatchDeleteDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.downloads_delete),
                                )
                            }
                        }
                        uiState.isSearching -> {
                            IconButton(
                                onClick = {
                                    if (uiState.searchQuery.isNotEmpty()) {
                                        viewModel.updateSearchQuery("")
                                    } else {
                                        viewModel.closeSearch()
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.downloads_close_search),
                                )
                            }
                        }
                        else -> {
                            IconButton(onClick = viewModel::startSearch) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = stringResource(R.string.downloads_search),
                                )
                            }
                            IconButton(onClick = { showAddDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.downloads_add),
                                )
                            }
                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = stringResource(R.string.downloads_more_options),
                                    )
                                }
                                ChromePopupMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false },
                                    minWidth = 210.dp,
                                ) {
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.downloads_open_folder),
                                        leadingIcon = Icons.Rounded.FolderOpen,
                                        onClick = {
                                            showOverflowMenu = false
                                            openDownloadsFolder()
                                        },
                                    )
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.downloads_clear_completed),
                                        leadingIcon = Icons.Rounded.DeleteSweep,
                                        enabled = uiState.completedCount > 0,
                                        onClick = {
                                            showOverflowMenu = false
                                            showClearCompletedConfirm = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
        ) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = uiState.selectedTab == DownloadsTab.Active,
                        onClick = { viewModel.setTab(DownloadsTab.Active) },
                        label = { Text(stringResource(R.string.downloads_tab_active, uiState.activeCount)) },
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.selectedTab == DownloadsTab.Completed,
                        onClick = { viewModel.setTab(DownloadsTab.Completed) },
                        label = {
                            Text(
                                if (uiState.completedCount > 0) {
                                    stringResource(R.string.downloads_tab_completed_count, uiState.completedCount)
                                } else {
                                    stringResource(R.string.downloads_tab_completed)
                                },
                            )
                        },
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.selectedTab == DownloadsTab.Cancelled,
                        onClick = { viewModel.setTab(DownloadsTab.Cancelled) },
                        label = {
                            Text(
                                if (uiState.cancelledCount > 0) {
                                    stringResource(R.string.downloads_tab_cancelled_count, uiState.cancelledCount)
                                } else {
                                    stringResource(R.string.downloads_tab_cancelled)
                                },
                            )
                        },
                    )
                }
            }

            // 仅绑定 Tab 状态，避免下载进度每秒更新触发 AnimatedContent 过渡状态重建
            AnimatedContent(
                targetState = uiState.selectedTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
                modifier = Modifier.fillMaxSize(),
                label = "downloads_tab_content",
            ) { selectedTab ->
                val itemsSnapshot = uiState.items
                if (itemsSnapshot.isEmpty()) {
                    QiEmptyState(
                        title = if (uiState.isSearching) {
                            stringResource(R.string.downloads_no_results)
                        } else {
                            when (selectedTab) {
                                DownloadsTab.Active -> stringResource(R.string.downloads_empty_active)
                                DownloadsTab.Completed -> stringResource(R.string.downloads_empty_completed)
                                DownloadsTab.Cancelled -> stringResource(R.string.downloads_empty_cancelled)
                            }
                        },
                        icon = if (uiState.isSearching) Icons.Rounded.Search else Icons.Rounded.Download,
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
                                if (selectedTab == DownloadsTab.Completed) {
                                    val isSelected = task.id in selectedCompletedIds
                                    CompletedDownloadCard(
                                        position = position,
                                        task = task,
                                        isSelected = isSelected,
                                        inSelectionMode = inSelectionMode,
                                        onOpen = {
                                            if (inSelectionMode) {
                                                selectedCompletedIds = if (isSelected) {
                                                    selectedCompletedIds - task.id
                                                } else {
                                                    selectedCompletedIds + task.id
                                                }
                                            } else {
                                                openFile(task)
                                            }
                                        },
                                        onLongClick = {
                                            selectedCompletedIds = if (isSelected) {
                                                selectedCompletedIds - task.id
                                            } else {
                                                selectedCompletedIds + task.id
                                            }
                                        },
                                        onOpenFolder = { openDownloadsFolder() },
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
                                        onCancel = { requestCancel(task) },
                                        onCopyUrl = { copyUrl(task.url) },
                                        onDelete = { deleteCandidate = task },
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
        AddDownloadDialog(
            defaultThreads = uiState.defaultThreads,
            isProxyActive = uiState.isProxyActive,
            onConfirm = { url, fileName, threads ->
                viewModel.addManualDownload(url, fileName, threads)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }

    cancelCandidate?.let { task ->
        CancelDownloadDialog(
            task = task,
            onConfirm = {
                viewModel.cancel(task.id)
                cancelCandidate = null
            },
            onDismiss = { cancelCandidate = null },
        )
    }

    deleteCandidate?.let { task ->
        DeleteDownloadDialog(
            task = task,
            onConfirm = { alsoDeleteFile ->
                viewModel.delete(task.id, alsoDeleteFile)
                deleteCandidate = null
            },
            onDismiss = { deleteCandidate = null },
        )
    }

    if (showBatchDeleteDialog) {
        BatchDeleteDownloadsDialog(
            count = selectedCompletedIds.size,
            onConfirm = { alsoDeleteFile ->
                viewModel.deleteMany(selectedCompletedIds, alsoDeleteFile)
                selectedCompletedIds = emptySet()
                showBatchDeleteDialog = false
            },
            onDismiss = { showBatchDeleteDialog = false },
        )
    }

    if (showClearCompletedConfirm) {
        ClearCompletedConfirmDialog(
            onConfirm = {
                viewModel.clearCompletedRecords()
                showClearCompletedConfirm = false
            },
            onDismiss = { showClearCompletedConfirm = false },
        )
    }
}
