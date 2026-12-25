package com.dumese.qi.feature.history

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.clip
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.chromeCardShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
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
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@Serializable
data object HistoryNavKey : NavKey

fun EntryProviderScope<NavKey>.historyEntries(
    onBack: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
) {
    entry<HistoryNavKey> {
        HistoryRoute(onBack = onBack, onOpenUrl = onOpenUrl)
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

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val historyRepository: HistoryRepository,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val isSearching = MutableStateFlow(false)

    val uiState: StateFlow<HistoryUiState> = combine(
        historyRepository.observeRecent(),
        searchQuery,
        isSearching,
    ) { entries, query, searching ->
        val filtered = if (searching && query.isNotBlank()) {
            val q = query.trim().lowercase()
            entries.filter {
                it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
            }
        } else {
            entries
        }
        HistoryUiState(
            groups = groupHistoryByDate(filtered),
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

    fun clearHistory(range: ClearTimeRange) {
        viewModelScope.launch {
            historyRepository.clear(range)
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
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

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
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }

    val pageBackground = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        containerColor = pageBackground,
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
                        label = "history_search_title",
                    ) { searching ->
                        if (searching) {
                            TextField(
                                value = uiState.searchQuery,
                                onValueChange = viewModel::updateSearchQuery,
                                placeholder = { Text(stringResource(R.string.history_search_hint)) },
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
                            Text(stringResource(R.string.history_title))
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (uiState.isSearching) viewModel.closeSearch() else onBack()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.history_back),
                        )
                    }
                },
                actions = {
                    if (uiState.isSearching) {
                        IconButton(onClick = viewModel::closeSearch) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.history_close_search),
                            )
                        }
                    } else {
                        IconButton(onClick = viewModel::startSearch) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.history_search),
                            )
                        }
                        IconButton(onClick = { showClearDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.history_clear),
                            )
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
                modifier = Modifier.padding(innerPadding),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (!uiState.isSearching) {
                    item(key = "clear_banner") {
                        val shape = chromeCardShape(ChromeCardPosition.Single)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(shape)
                                .clickable { showClearDialog = true },
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ) {
                            Text(
                                text = stringResource(R.string.history_clear),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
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
                                .padding(start = 28.dp, end = 28.dp, top = 18.dp, bottom = 6.dp),
                        )
                    }
                    itemsIndexed(items = group.entries, key = { _, e -> e.id }) { idx, entry ->
                        val shape = chromeCardShape(chromeCardPosition(idx, group.entries.size))
                        val dismissState = rememberSwipeToDismissBoxState()
                        LaunchedEffect(dismissState.currentValue) {
                            if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                                viewModel.deleteEntry(entry.id)
                            }
                        }
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = false,
                            backgroundContent = {},
                            modifier = Modifier
                                .animateItem()
                                .padding(horizontal = 16.dp),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .clickable { onOpenUrl(entry.url) },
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
                                            imageVector = Icons.Rounded.History,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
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
                                        Text(
                                            text = entry.url,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteEntry(entry.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.history_clear),
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        var selectedRange by remember { mutableStateOf(ClearTimeRange.All) }
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.history_clear)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ClearTimeRange.entries.forEach { range ->
                        val label = when (range) {
                            ClearTimeRange.LastHour -> stringResource(R.string.history_range_last_hour)
                            ClearTimeRange.Today -> stringResource(R.string.history_range_today)
                            ClearTimeRange.All -> stringResource(R.string.history_range_all)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedRange = range }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedRange == range,
                                onClick = { selectedRange = range },
                            )
                            Text(text = label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearHistory(selectedRange)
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
