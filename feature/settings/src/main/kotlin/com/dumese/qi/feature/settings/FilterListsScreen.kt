package com.dumese.qi.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.data.adblock.FilterListFileStore
import com.dumese.qi.core.data.adblock.FilterUpdateResult
import com.dumese.qi.core.data.repository.FilterListRepository
import com.dumese.qi.core.model.FilterList
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.chromeCardShape
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class FilterListsViewModel @Inject constructor(
    private val repo: FilterListRepository,
    private val fileStore: FilterListFileStore,
    private val adBlockEngine: AdBlockEngine,
) : ViewModel() {
    val lists: StateFlow<List<FilterList>> = repo.observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    private val _refreshingIds = MutableStateFlow<Set<Long>>(emptySet())
    val refreshingIds: StateFlow<Set<Long>> = _refreshingIds.asStateFlow()

    fun add(name: String, url: String, onResult: (FilterUpdateResult) -> Unit) {
        viewModelScope.launch {
            val cleanUrl = url.trim()
            val list = FilterList(name = name.trim().ifBlank { cleanUrl }, url = cleanUrl)
            val id = repo.add(list)
            _refreshingIds.value = _refreshingIds.value + id
            val result = fileStore.downloadAndSave(list.copy(id = id))
            reloadEngine()
            _refreshingIds.value = _refreshingIds.value - id
            onResult(result)
        }
    }

    fun refresh(item: FilterList, onResult: (FilterUpdateResult) -> Unit) {
        if (item.id in _refreshingIds.value) return
        viewModelScope.launch {
            _refreshingIds.value = _refreshingIds.value + item.id
            val result = fileStore.downloadAndSave(item)
            reloadEngine()
            _refreshingIds.value = _refreshingIds.value - item.id
            onResult(result)
        }
    }

    fun toggle(item: FilterList) {
        viewModelScope.launch {
            repo.update(item.copy(enabled = !item.enabled))
            reloadEngine()
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            repo.delete(id)
            fileStore.deleteCache(id)
            reloadEngine()
        }
    }

    private suspend fun reloadEngine() {
        adBlockEngine.reloadRules(fileStore.loadAllEnabledLines())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterListsRoute(
    onBack: () -> Unit,
    viewModel: FilterListsViewModel = hiltViewModel(),
) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val refreshingIds by viewModel.refreshingIds.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault()) }

    var showAdd by remember { mutableStateOf(false) }
    var deleteConfirm by remember { mutableStateOf<FilterList?>(null) }

    val updatedFmt = stringResource(R.string.settings_filter_updated_count)
    val notModifiedMsg = stringResource(R.string.settings_filter_not_modified)
    val failedFmt = stringResource(R.string.settings_filter_update_failed)

    fun showResultSnackbar(result: FilterUpdateResult) {
        scope.launch {
            val msg = when {
                result.error != null -> failedFmt.format(result.error)
                result.updated -> updatedFmt.format(result.ruleCount)
                else -> notModifiedMsg
            }
            snackbarHostState.showSnackbar(msg)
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
                title = { Text(stringResource(R.string.settings_filter_lists)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.settings_custom_engine_add),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        if (lists.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.settings_filter_lists_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(items = lists, key = { _, item -> item.id }) { idx, item ->
                val shape = chromeCardShape(chromeCardPosition(idx, lists.size))
                val isRefreshing = item.id in refreshingIds
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .padding(start = 20.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val meta = buildString {
                                append(item.url)
                                if (item.ruleCount > 0) append(" · ${item.ruleCount}")
                                if (item.lastUpdatedAt > 0L) append(" · ${dateFormat.format(Date(item.lastUpdatedAt))}")
                            }
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { viewModel.refresh(item, ::showResultSnackbar) },
                            enabled = !isRefreshing,
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.settings_filter_refresh),
                                )
                            }
                        }
                        Switch(checked = item.enabled, onCheckedChange = { viewModel.toggle(item) })
                        IconButton(onClick = { deleteConfirm = item }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.settings_delete),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        val urlValid = url.trim().let {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(stringResource(R.string.settings_filter_lists)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.settings_filter_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.settings_filter_url)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.add(name, url, ::showResultSnackbar)
                        showAdd = false
                    },
                    enabled = urlValid,
                ) { Text(stringResource(R.string.settings_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }

    deleteConfirm?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirm = null },
            title = { Text(stringResource(R.string.settings_filter_delete_title)) },
            text = { Text(stringResource(R.string.settings_filter_delete_message, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(target.id)
                        deleteConfirm = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.settings_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirm = null }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }
}
