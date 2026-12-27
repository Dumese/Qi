package com.dumese.qi.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.data.adblock.FilterListFileStore
import com.dumese.qi.core.data.adblock.FilterUpdateResult
import com.dumese.qi.core.data.repository.FilterListRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import com.dumese.qi.core.designsystem.theme.qiPillContainer
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.model.FilterList
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiAlertDialog
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.QiListItemCard
import com.dumese.qi.core.ui.component.QiModalBottomSheet
import com.dumese.qi.core.ui.component.QiSnackbarHost
import com.dumese.qi.core.ui.component.QiTopAppBar
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.qiMaxContentWidth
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

/**
 * 广告过滤与规则订阅二级子页 ViewModel，统一维护拦截开关、规则计数与订阅生命周期。
 */
@HiltViewModel
class FilterListsViewModel @Inject constructor(
    private val repo: FilterListRepository,
    private val fileStore: FilterListFileStore,
    private val adBlockEngine: AdBlockEngine,
    private val userSettingsRepository: UserSettingsRepository,
) : ViewModel() {

    val settings: StateFlow<UserSettings> = userSettingsRepository.userSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UserSettings(),
    )

    val ruleCount: StateFlow<Int> = adBlockEngine.ruleCount

    val lists: StateFlow<List<FilterList>> = repo.observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    private val _refreshingIds = MutableStateFlow<Set<Long>>(emptySet())
    val refreshingIds: StateFlow<Set<Long>> = _refreshingIds.asStateFlow()

    fun setAdBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userSettingsRepository.update { old ->
                adBlockEngine.setEnabled(enabled)
                old.copy(adBlockEnabled = enabled)
            }
        }
    }

    fun setTrackingProtectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userSettingsRepository.update { old ->
                adBlockEngine.setTrackingProtectionEnabled(enabled)
                old.copy(trackingProtection = enabled)
            }
        }
    }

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

    fun refreshAllEnabled(onSummary: (succeeded: Int, failed: Int) -> Unit) {
        val targets = lists.value.filter { it.enabled && it.id !in _refreshingIds.value }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            var succeeded = 0
            var failed = 0
            val targetIds = targets.map { it.id }.toSet()
            _refreshingIds.value = _refreshingIds.value + targetIds
            try {
                for (item in targets) {
                    val result = fileStore.downloadAndSave(item)
                    if (result.error != null) failed++ else succeeded++
                }
                reloadEngine()
            } finally {
                _refreshingIds.value = _refreshingIds.value - targetIds
            }
            onSummary(succeeded, failed)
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
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val ruleCount by viewModel.ruleCount.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val refreshingIds by viewModel.refreshingIds.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val dateFormat = remember {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault())
    }

    var showAdd by remember { mutableStateOf(false) }
    var deleteConfirm by remember { mutableStateOf<FilterList?>(null) }

    val updatedFmt = stringResource(R.string.settings_filter_updated_count)
    val notModifiedMsg = stringResource(R.string.settings_filter_not_modified)
    val failedFmt = stringResource(R.string.settings_filter_update_failed)
    val refreshAllDoneFmt = stringResource(R.string.settings_filter_refresh_all_done)
    val refreshAllFailedFmt = stringResource(R.string.settings_filter_refresh_all_failed)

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

    val hasEnabledLists = lists.any { it.enabled }
    val isRefreshingAny = refreshingIds.isNotEmpty()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.qiListBackdrop,
        snackbarHost = { QiSnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAdd = true },
                shape = QiShapes.Card,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.settings_filter_add),
                )
            }
        },
        topBar = {
            QiTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text(stringResource(R.string.settings_adblock_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                actions = {
                    if (hasEnabledLists) {
                        IconButton(
                            onClick = {
                                viewModel.refreshAllEnabled { ok, failed ->
                                    scope.launch {
                                        val msg = if (failed == 0) {
                                            refreshAllDoneFmt.format(ok)
                                        } else {
                                            refreshAllFailedFmt.format(ok, failed)
                                        }
                                        snackbarHostState.showSnackbar(msg)
                                    }
                                }
                            },
                            enabled = !isRefreshingAny,
                        ) {
                            if (isRefreshingAny) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.settings_filter_refresh_all),
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .qiMaxContentWidth()
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding() + 88.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "__section_controls__") {
                SectionHeader(
                    title = stringResource(R.string.settings_adblock_section_controls),
                    isFirst = true,
                )
            }
            item(key = "__adblock_switch__") {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.First,
                    title = stringResource(R.string.settings_adblock),
                    subtitle = if (settings.adBlockEnabled) {
                        stringResource(R.string.settings_adblock_rules, ruleCount)
                    } else {
                        stringResource(R.string.settings_adblock_paused)
                    },
                    checked = settings.adBlockEnabled,
                    onCheckedChange = viewModel::setAdBlockEnabled,
                    icon = Icons.Rounded.Shield,
                )
            }
            item(key = "__tracking_switch__") {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_tracking_protection),
                    subtitle = stringResource(R.string.settings_tracking_protection_desc),
                    checked = settings.trackingProtection,
                    onCheckedChange = viewModel::setTrackingProtectionEnabled,
                    icon = Icons.Rounded.Security,
                )
            }

            item(key = "__section_lists__") {
                SectionHeader(title = stringResource(R.string.settings_filter_lists))
            }
            if (lists.isEmpty()) {
                item(key = "__lists_empty__") {
                    QiEmptyState(
                        title = stringResource(R.string.settings_filter_lists_empty),
                        icon = Icons.Rounded.Shield,
                        actionLabel = stringResource(R.string.settings_filter_add),
                        onAction = { showAdd = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 320.dp)
                            .padding(horizontal = 16.dp),
                    )
                }
            } else {
                itemsIndexed(items = lists, key = { _, item -> item.id }) { idx, item ->
                    FilterListRow(
                        item = item,
                        position = chromeCardPosition(idx, lists.size),
                        isRefreshing = item.id in refreshingIds,
                        dateFormat = dateFormat,
                        onToggle = { viewModel.toggle(item) },
                        onRefresh = { viewModel.refresh(item, ::showResultSnackbar) },
                        onRequestDelete = { deleteConfirm = item },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    if (showAdd) {
        AddFilterListSheet(
            existingUrls = lists.map { it.url.trim().lowercase() }.toSet(),
            onConfirm = { name, url ->
                viewModel.add(name, url, ::showResultSnackbar)
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }

    deleteConfirm?.let { target ->
        QiAlertDialog(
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

@Composable
private fun FilterListRow(
    item: FilterList,
    position: ChromeCardPosition,
    isRefreshing: Boolean,
    dateFormat: DateFormat,
    onToggle: () -> Unit,
    onRefresh: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember(item.id) { mutableStateOf(false) }
    val refreshingLabel = stringResource(R.string.settings_filter_refreshing)
    QiListItemCard(
        position = position,
        modifier = modifier,
        minHeight = 64.dp,
        contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        leading = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        color = MaterialTheme.qiPillContainer,
                        shape = QiShapes.Tile,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.FilterAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = item.enabled, onCheckedChange = { onToggle() })
                Box {
                    IconButton(onClick = { showMenu = true }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.settings_more_options),
                        )
                    }
                    ChromePopupMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        minWidth = 176.dp,
                    ) {
                        ChromePopupMenuItem(
                            text = stringResource(R.string.settings_filter_refresh),
                            leadingIcon = Icons.Rounded.Refresh,
                            enabled = !isRefreshing,
                            onClick = {
                                showMenu = false
                                onRefresh()
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.settings_delete),
                            leadingIcon = Icons.Rounded.Delete,
                            tint = MaterialTheme.colorScheme.error,
                            onClick = {
                                showMenu = false
                                onRequestDelete()
                            },
                        )
                    }
                }
            }
        },
    ) {
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        val meta = if (isRefreshing) {
            refreshingLabel
        } else {
            buildString {
                append(UrlResolver.displayUrl(item.url))
                if (item.ruleCount > 0) append(" · ${item.ruleCount}")
                if (item.lastUpdatedAt > 0L) append(" · ${dateFormat.format(Date(item.lastUpdatedAt))}")
            }
        }
        Text(
            text = meta,
            style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class FilterListPreset(
    val name: String,
    val url: String,
)

private val RECOMMENDED_FILTER_PRESETS = listOf(
    FilterListPreset(
        name = "EasyList China",
        url = "https://filters.adtidy.org/extension/ublock/filters/224.txt",
    ),
    FilterListPreset(
        name = "AdGuard Base",
        url = "https://filters.adtidy.org/extension/ublock/filters/2.txt",
    ),
    FilterListPreset(
        name = "EasyPrivacy",
        url = "https://easylist.to/easylist/easyprivacy.txt",
    ),
    FilterListPreset(
        name = "AdGuard Tracking",
        url = "https://filters.adtidy.org/extension/ublock/filters/3.txt",
    ),
    FilterListPreset(
        name = "乘风广告过滤",
        url = "https://raw.githubusercontent.com/xinggsf/Adblock-Plus-Rule/master/rule.txt",
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddFilterListSheet(
    existingUrls: Set<String> = emptySet(),
    onConfirm: (name: String, url: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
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
                text = stringResource(R.string.settings_filter_add),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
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
            HorizontalDivider(
                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            Text(
                text = stringResource(R.string.settings_filter_presets),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RECOMMENDED_FILTER_PRESETS.forEach { preset ->
                val alreadyAdded = preset.url.lowercase() in existingUrls
                Surface(
                    shape = QiShapes.Tile,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !alreadyAdded) {
                            onConfirm(preset.name, preset.url)
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (alreadyAdded) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = UrlResolver.displayUrl(preset.url),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (alreadyAdded) {
                            Text(
                                text = stringResource(R.string.settings_filter_preset_added),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = preset.name,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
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
                    Text(stringResource(R.string.settings_cancel))
                }
                Button(
                    onClick = { onConfirm(name, url) },
                    enabled = urlValid,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_save))
                }
            }
        }
    }
}
