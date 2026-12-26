package com.dumese.qi.feature.history

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.data.repository.HistoryRepository
import com.dumese.qi.core.model.ClearTimeRange
import com.dumese.qi.core.model.HistoryEntry
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.SiteFavicon
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.chromeCardShape
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@Serializable
data object HistoryNavKey : NavKey

fun EntryProviderScope<NavKey>.historyEntries(
    onBack: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
    onOpenUrlInNewTab: (url: String, incognito: Boolean) -> Unit = { url, _ -> onOpenUrl(url) },
) {
    entry<HistoryNavKey> {
        HistoryRoute(
            onBack = onBack,
            onOpenUrl = onOpenUrl,
            onOpenUrlInNewTab = onOpenUrlInNewTab,
        )
    }
}

sealed interface HistoryDateGroupKey {
    data object Today : HistoryDateGroupKey
    data object Yesterday : HistoryDateGroupKey
    data class SpecificDate(val formatted: String) : HistoryDateGroupKey
}

data class HistoryGroup(
    val key: HistoryDateGroupKey,
    val entries: List<HistoryEntry>,
)

data class HistoryUiState(
    val groups: List<HistoryGroup> = emptyList(),
    val searchQuery: String = "",
    val isSearching: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val historyRepository: HistoryRepository,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val isSearching = MutableStateFlow(false)

    // 搜索态走 Room FTS 全表检索；非搜索态展示完整历史，不做静默截断
    private val entriesFlow = combine(
        searchQuery.debounce(150L),
        isSearching,
    ) { query, searching ->
        if (searching && query.isNotBlank()) query.trim() else ""
    }.flatMapLatest { trimmedQuery ->
        if (trimmedQuery.isNotEmpty()) {
            flow { emit(historyRepository.search(trimmedQuery, limit = 200)) }
        } else {
            historyRepository.observeRecent()
        }
    }

    val uiState: StateFlow<HistoryUiState> = combine(
        entriesFlow,
        searchQuery,
        isSearching,
    ) { entries, query, searching ->
        HistoryUiState(
            groups = groupHistoryByDate(entries),
            searchQuery = query,
            isSearching = searching,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiState(),
    )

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

    fun deleteEntry(id: Long) {
        viewModelScope.launch {
            historyRepository.deleteById(id)
        }
    }

    fun deleteEntries(ids: Set<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { id -> historyRepository.deleteById(id) }
        }
    }

    fun restoreEntry(entry: HistoryEntry) {
        viewModelScope.launch {
            historyRepository.restore(entry)
        }
    }

    fun clearHistory(range: ClearTimeRange, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            historyRepository.clear(range)
            onDone()
        }
    }
}

internal fun groupHistoryByDate(
    entries: List<HistoryEntry>,
    nowMillis: Long = System.currentTimeMillis(),
): List<HistoryGroup> {
    if (entries.isEmpty()) return emptyList()
    val todayStart = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val yesterdayStart = todayStart - 24L * 60L * 60L * 1000L
    val dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())

    return entries.groupBy { entry ->
        when {
            entry.lastVisitAt >= todayStart -> HistoryDateGroupKey.Today
            entry.lastVisitAt >= yesterdayStart -> HistoryDateGroupKey.Yesterday
            else -> HistoryDateGroupKey.SpecificDate(dateFormat.format(Date(entry.lastVisitAt)))
        }
    }.map { (key, list) -> HistoryGroup(key = key, entries = list) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun HistoryRoute(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenUrlInNewTab: (url: String, incognito: Boolean) -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val timeFormat = remember { DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()) }

    var showClearDialog by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    val inSelectionMode = selectedIds.isNotEmpty()

    val deletedText = stringResource(R.string.history_deleted)
    val clearedText = stringResource(R.string.history_cleared)
    val undoText = stringResource(R.string.history_undo)
    val copiedText = stringResource(R.string.history_copied)

    BackHandler(enabled = inSelectionMode || uiState.isSearching) {
        when {
            inSelectionMode -> selectedIds = emptySet()
            uiState.isSearching -> viewModel.closeSearch()
        }
    }

    LaunchedEffect(uiState.isSearching) {
        if (uiState.isSearching) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    fun deleteWithUndo(entry: HistoryEntry) {
        viewModel.deleteEntry(entry.id)
        scope.launch {
            val res = snackbarHostState.showSnackbar(
                message = deletedText,
                actionLabel = undoText,
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.restoreEntry(entry)
            }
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
                            text = stringResource(R.string.history_selected_count, selectedIds.size),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        AnimatedContent(
                            targetState = uiState.isSearching,
                            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                            label = "history_search_title",
                        ) { searching ->
                            if (searching) {
                                TextField(
                                    value = uiState.searchQuery,
                                    onValueChange = viewModel::updateSearchQuery,
                                    placeholder = { Text(stringResource(R.string.history_search_hint)) },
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
                                Text(stringResource(R.string.history_title))
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            when {
                                inSelectionMode -> selectedIds = emptySet()
                                uiState.isSearching -> viewModel.closeSearch()
                                else -> onBack()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (inSelectionMode) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.history_back),
                        )
                    }
                },
                actions = {
                    when {
                        inSelectionMode -> {
                            IconButton(
                                onClick = {
                                    val allIds = uiState.groups.flatMap { g -> g.entries.map { it.id } }.toSet()
                                    selectedIds = if (selectedIds.size == allIds.size) emptySet() else allIds
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SelectAll,
                                    contentDescription = stringResource(R.string.history_select_all),
                                )
                            }
                            IconButton(onClick = { showBatchDeleteConfirm = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.history_delete_item),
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
                                    contentDescription = stringResource(R.string.history_close_search),
                                )
                            }
                        }
                        else -> {
                            IconButton(onClick = viewModel::startSearch) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = stringResource(R.string.history_search),
                                )
                            }
                            IconButton(
                                onClick = { showClearDialog = true },
                                enabled = uiState.groups.isNotEmpty(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.history_clear),
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (uiState.groups.isEmpty()) {
            QiEmptyState(
                title = if (uiState.isSearching) {
                    stringResource(R.string.history_no_results)
                } else {
                    stringResource(R.string.history_empty)
                },
                icon = if (uiState.isSearching) Icons.Rounded.Search else Icons.Rounded.History,
                modifier = Modifier
                    .padding(innerPadding)
                    .imePadding(),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                uiState.groups.forEach { group ->
                    stickyHeader(key = group.key.toString()) {
                        val headerText = when (val key = group.key) {
                            HistoryDateGroupKey.Today -> stringResource(R.string.history_today)
                            HistoryDateGroupKey.Yesterday -> stringResource(R.string.history_yesterday)
                            is HistoryDateGroupKey.SpecificDate -> key.formatted
                        }
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(pageBackground)
                                .padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 6.dp),
                        )
                    }
                    itemsIndexed(items = group.entries, key = { _, e -> e.id }) { idx, entry ->
                        var showMenu by remember { mutableStateOf(false) }
                        val isSelected = entry.id in selectedIds
                        val shape = chromeCardShape(chromeCardPosition(idx, group.entries.size))
                        val dismissState = rememberSwipeToDismissBoxState()
                        LaunchedEffect(dismissState.currentValue) {
                            if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                                deleteWithUndo(entry)
                            }
                        }
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = false,
                            enableDismissFromEndToStart = !inSelectionMode,
                            backgroundContent = {
                                val isSwiping = dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
                                val iconScale by animateFloatAsState(
                                    targetValue = if (isSwiping) 1.1f else 0.85f,
                                    label = "history_swipe_icon",
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(shape)
                                        .background(MaterialTheme.colorScheme.errorContainer)
                                        .padding(end = 24.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.scale(iconScale),
                                    )
                                }
                            },
                            modifier = Modifier
                                .animateItem()
                                .padding(horizontal = 16.dp),
                        ) {
                            Box {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .combinedClickable(
                                            onClick = {
                                                if (inSelectionMode) {
                                                    selectedIds = if (isSelected) selectedIds - entry.id else selectedIds + entry.id
                                                } else {
                                                    onOpenUrl(entry.url)
                                                }
                                            },
                                            onLongClick = {
                                                if (inSelectionMode) {
                                                    selectedIds = if (isSelected) selectedIds - entry.id else selectedIds + entry.id
                                                } else {
                                                    showMenu = true
                                                }
                                            },
                                        ),
                                    shape = shape,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLowest
                                    },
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
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp),
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                )
                                            } else {
                                                SiteFavicon(
                                                    url = entry.url,
                                                    modifier = Modifier.size(22.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.History,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(20.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = entry.url,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    text = timeFormat.format(Date(entry.lastVisitAt)),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                        if (!inSelectionMode) {
                                            IconButton(onClick = { deleteWithUndo(entry) }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = stringResource(R.string.history_delete_item),
                                                    modifier = Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                                ChromePopupMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false },
                                    minWidth = 200.dp,
                                ) {
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.history_select),
                                        leadingIcon = Icons.Rounded.SelectAll,
                                        onClick = {
                                            showMenu = false
                                            selectedIds = selectedIds + entry.id
                                        },
                                    )
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.history_open_new_tab),
                                        leadingIcon = Icons.Rounded.Add,
                                        onClick = {
                                            showMenu = false
                                            onOpenUrlInNewTab(entry.url, false)
                                        },
                                    )
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.history_open_incognito),
                                        leadingIcon = Icons.Rounded.VisibilityOff,
                                        onClick = {
                                            showMenu = false
                                            onOpenUrlInNewTab(entry.url, true)
                                        },
                                    )
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.history_copy_link),
                                        leadingIcon = Icons.Rounded.ContentCopy,
                                        onClick = {
                                            showMenu = false
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("URL", entry.url))
                                            scope.launch { snackbarHostState.showSnackbar(copiedText) }
                                        },
                                    )
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.history_delete_item),
                                        leadingIcon = Icons.Rounded.DeleteOutline,
                                        onClick = {
                                            showMenu = false
                                            deleteWithUndo(entry)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text(stringResource(R.string.history_delete_selected_title)) },
            text = { Text(stringResource(R.string.history_delete_selected_message, selectedIds.size)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteEntries(selectedIds)
                        selectedIds = emptySet()
                        showBatchDeleteConfirm = false
                    },
                ) {
                    Text(stringResource(R.string.history_delete_item), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text(stringResource(R.string.history_cancel))
                }
            },
        )
    }

    if (showClearDialog) {
        var selectedRange by remember { mutableStateOf(ClearTimeRange.All) }
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.history_clear)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ClearTimeRange.entries.forEach { range ->
                        val label = when (range) {
                            ClearTimeRange.LastHour -> stringResource(R.string.history_range_last_hour)
                            ClearTimeRange.Today -> stringResource(R.string.history_range_today)
                            ClearTimeRange.All -> stringResource(R.string.history_range_all)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = selectedRange == range,
                                    onClick = { selectedRange = range },
                                    role = Role.RadioButton,
                                )
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedRange == range,
                                onClick = null,
                            )
                            Text(text = label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearHistory(selectedRange) {
                            scope.launch { snackbarHostState.showSnackbar(clearedText) }
                        }
                        showClearDialog = false
                    },
                ) {
                    Text(stringResource(R.string.history_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.history_cancel))
                }
            },
        )
    }
}
