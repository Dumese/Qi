package com.dumese.qi.feature.proxy

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.data.repository.ProxyRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.ProxySubscription
import com.dumese.qi.core.proxy.ProxyController
import com.dumese.qi.core.proxy.ProxyShareLinkParser
import com.dumese.qi.core.proxy.ProxyStatus
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiEmptyState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@Serializable
data object ProxyNavKey : NavKey

fun EntryProviderScope<NavKey>.proxyEntries(
    onBack: () -> Unit = {},
) {
    entry<ProxyNavKey> {
        ProxyRoute(onBack = onBack)
    }
}

data class ProxyUiState(
    val status: ProxyStatus = ProxyStatus(),
    val subscriptions: List<ProxySubscription> = emptyList(),
    val nodes: List<ProxyNode> = emptyList(),
    val isTesting: Boolean = false,
    val refreshingSubIds: Set<Long> = emptySet(),
)

@HiltViewModel
class ProxyViewModel @Inject constructor(
    private val proxyController: ProxyController,
    private val proxyRepository: ProxyRepository,
    private val userSettingsRepository: UserSettingsRepository,
    private val okHttpClient: OkHttpClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val isTesting = MutableStateFlow(false)
    private val refreshingSubIds = MutableStateFlow<Set<Long>>(emptySet())

    init {
        viewModelScope.launch {
            val saved = userSettingsRepository.userSettings.first().proxy
            val nodes = proxyRepository.getNodes()
            val savedNode = saved.selectedNodeId?.let { id -> nodes.firstOrNull { it.id == id } }
            proxyController.restoreSelection(saved.mode, savedNode?.id, savedNode?.name)
        }
    }

    val uiState: StateFlow<ProxyUiState> = combine(
        proxyController.status,
        proxyRepository.observeSubscriptions(),
        proxyRepository.observeNodes(),
        isTesting,
        refreshingSubIds,
    ) { status, subs, nodes, testing, refreshing ->
        ProxyUiState(status, subs, nodes, testing, refreshing)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProxyUiState(),
    )

    fun toggleProxy(enabled: Boolean) {
        if (enabled) {
            proxyController.start(uiState.value.nodes, uiState.value.status.mode)
        } else {
            proxyController.stop()
        }
        viewModelScope.launch {
            userSettingsRepository.update { it.copy(proxy = it.proxy.copy(enabled = enabled)) }
        }
    }

    fun setMode(mode: ProxyMode) {
        proxyController.setMode(mode)
        viewModelScope.launch {
            userSettingsRepository.update { it.copy(proxy = it.proxy.copy(mode = mode)) }
        }
    }

    fun selectNode(node: ProxyNode) {
        proxyController.selectNode(node)
        viewModelScope.launch {
            userSettingsRepository.update { it.copy(proxy = it.proxy.copy(selectedNodeId = node.id)) }
        }
    }

    fun importClipboard(raw: String, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val parsed = ProxyShareLinkParser.parseSubscription(raw)
            if (parsed.isNotEmpty()) {
                proxyRepository.addNodes(parsed)
            }
            onDone(parsed.size)
        }
    }

    fun addSubscription(name: String, url: String, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val cleanUrl = url.trim()
            val subId = proxyRepository.addSubscription(
                ProxySubscription(name = name.trim().ifBlank { cleanUrl }, url = cleanUrl),
            )
            refreshingSubIds.value = refreshingSubIds.value + subId
            val count = refreshSubscriptionInternal(
                ProxySubscription(id = subId, name = name.trim().ifBlank { cleanUrl }, url = cleanUrl),
            )
            refreshingSubIds.value = refreshingSubIds.value - subId
            onDone(count)
        }
    }

    fun refreshSubscription(sub: ProxySubscription, onDone: (Int) -> Unit) {
        if (sub.id in refreshingSubIds.value) return
        viewModelScope.launch {
            refreshingSubIds.value = refreshingSubIds.value + sub.id
            val count = refreshSubscriptionInternal(sub)
            refreshingSubIds.value = refreshingSubIds.value - sub.id
            onDone(count)
        }
    }

    fun updateSubscription(sub: ProxySubscription) {
        viewModelScope.launch {
            proxyRepository.updateSubscription(sub)
        }
    }

    fun testSingleNode(node: ProxyNode) {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                val latency = proxyController.measureTcpLatencyMs(node)
                proxyRepository.updateNodeLatency(node.id, latency ?: -1)
            }
        }
    }

    fun addManualNode(name: String, shareLink: String, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val parsed = ProxyShareLinkParser.parseSubscription(shareLink).map { node ->
                if (name.isNotBlank()) node.copy(name = name.trim()) else node
            }
            if (parsed.isNotEmpty()) {
                proxyRepository.addNodes(parsed)
            }
            onDone(parsed.size)
        }
    }

    private suspend fun refreshSubscriptionInternal(sub: ProxySubscription): Int =
        withContext(ioDispatcher) {
            runCatching {
                val client = if (sub.updateViaProxy) okHttpClient else OkHttpClient()
                val body = client.newCall(Request.Builder().url(sub.url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext 0
                    resp.body.string()
                }
                val parsed = ProxyShareLinkParser.parseSubscription(body)
                proxyRepository.replaceSubscriptionNodes(sub.id, parsed)
                proxyRepository.updateSubscription(sub.copy(lastUpdatedAt = System.currentTimeMillis()))
                parsed.size
            }.getOrDefault(0)
        }

    fun deleteSubscription(id: Long) {
        viewModelScope.launch {
            proxyRepository.deleteSubscription(id)
            val currentSelected = uiState.value.status.selectedNodeId
            if (currentSelected != null && uiState.value.nodes.none { it.id == currentSelected && it.subscriptionId != id }) {
                proxyController.selectNode(null)
                userSettingsRepository.update { it.copy(proxy = it.proxy.copy(selectedNodeId = null)) }
            }
        }
    }

    fun deleteNode(id: Long) {
        viewModelScope.launch {
            proxyRepository.deleteNode(id)
            if (uiState.value.status.selectedNodeId == id) {
                proxyController.selectNode(null)
                userSettingsRepository.update { it.copy(proxy = it.proxy.copy(selectedNodeId = null)) }
            }
        }
    }

    fun testAllNodes() {
        val nodes = uiState.value.nodes
        if (nodes.isEmpty() || isTesting.value) return
        isTesting.value = true
        viewModelScope.launch {
            val semaphore = Semaphore(8)
            withContext(ioDispatcher) {
                nodes.map { node ->
                    async {
                        semaphore.withPermit {
                            val latency = proxyController.measureTcpLatencyMs(node)
                            proxyRepository.updateNodeLatency(node.id, latency ?: -1)
                        }
                    }
                }.awaitAll()
            }
            isTesting.value = false
        }
    }

    fun autoSelectFastest() {
        val fastest = uiState.value.nodes
            .filter { (it.latencyMs ?: -1) > 0 }
            .minByOrNull { it.latencyMs!! }
        if (fastest != null) {
            selectNode(fastest)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProxyRoute(
    onBack: () -> Unit,
    viewModel: ProxyViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val dateTimeFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault()) }

    var showAddMenu by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var editingSub by remember { mutableStateOf<ProxySubscription?>(null) }
    var deleteSubConfirm by remember { mutableStateOf<ProxySubscription?>(null) }
    val collapsedGroups = remember { mutableStateMapOf<Long, Boolean>() }

    val importedFormat = stringResource(R.string.proxy_imported_count)
    val updateViaProxyLabel = stringResource(R.string.proxy_via_proxy_short)
    val updateDirectLabel = stringResource(R.string.proxy_via_direct_short)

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
                title = { Text(stringResource(R.string.proxy_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.proxy_back),
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showAddMenu = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.proxy_add))
                        }
                        ChromePopupMenu(
                            expanded = showAddMenu,
                            onDismissRequest = { showAddMenu = false },
                            minWidth = 200.dp,
                        ) {
                            ChromePopupMenuItem(
                                text = stringResource(R.string.proxy_add_subscription),
                                onClick = {
                                    showAddMenu = false
                                    showSubDialog = true
                                },
                            )
                            ChromePopupMenuItem(
                                text = stringResource(R.string.proxy_import_clipboard),
                                onClick = {
                                    showAddMenu = false
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    viewModel.importClipboard(text) { count ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(importedFormat.format(count))
                                        }
                                    }
                                },
                            )
                            ChromePopupMenuItem(
                                text = stringResource(R.string.proxy_manual_node),
                                onClick = {
                                    showAddMenu = false
                                    showManualDialog = true
                                },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = viewModel::testAllNodes,
                        enabled = !uiState.isTesting && uiState.nodes.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (uiState.isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.proxy_test_all))
                    }
                    Button(
                        onClick = viewModel::autoSelectFastest,
                        enabled = uiState.nodes.any { (it.latencyMs ?: -1) > 0 },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.proxy_auto_select))
                    }
                }
            }
        },
    ) { innerPadding ->
        val isStarting = uiState.status.runtimeState == ProxyRuntimeState.Starting
        val isRunning = uiState.status.runtimeState == ProxyRuntimeState.Running
        val nodesBySub = remember(uiState.nodes) { uiState.nodes.groupBy { it.subscriptionId } }
        val manualNodes = nodesBySub[null].orEmpty()

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "status_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (uiState.status.runtimeState) {
                                        ProxyRuntimeState.Running -> stringResource(R.string.proxy_status_on)
                                        ProxyRuntimeState.Starting -> stringResource(R.string.proxy_status_starting)
                                        ProxyRuntimeState.Error -> stringResource(R.string.proxy_status_error)
                                        ProxyRuntimeState.Stopped -> stringResource(R.string.proxy_status_off)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                uiState.status.selectedNodeName?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (isStarting) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .padding(end = 10.dp)
                                        .size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                            Switch(
                                checked = isRunning || isStarting,
                                enabled = !isStarting,
                                onCheckedChange = viewModel::toggleProxy,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ProxyMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = uiState.status.mode == mode,
                                    onClick = { viewModel.setMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = ProxyMode.entries.size),
                                ) {
                                    Text(
                                        when (mode) {
                                            ProxyMode.Rule -> stringResource(R.string.proxy_mode_rule)
                                            ProxyMode.Global -> stringResource(R.string.proxy_mode_global)
                                            ProxyMode.Direct -> stringResource(R.string.proxy_mode_direct)
                                        },
                                    )
                                }
                            }
                        }
                        uiState.status.lastError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }

            if (uiState.subscriptions.isEmpty() && uiState.nodes.isEmpty()) {
                item(key = "empty") {
                    Box(modifier = Modifier.fillParentMaxHeight(0.6f)) {
                        QiEmptyState(title = stringResource(R.string.proxy_empty_nodes))
                    }
                }
            } else {
                uiState.subscriptions.forEach { sub ->
                    val subNodes = nodesBySub[sub.id].orEmpty()
                    val isCollapsed = collapsedGroups[sub.id] == true
                    val isRefreshing = sub.id in uiState.refreshingSubIds
                    item(key = "sub_header_${sub.id}") {
                        SubscriptionGroupHeader(
                            title = sub.name,
                            subtitle = buildString {
                                append(stringResource(R.string.proxy_sub_interval_short, sub.updateIntervalHours))
                                append(" · ")
                                append(if (sub.updateViaProxy) updateViaProxyLabel else updateDirectLabel)
                                if (sub.lastUpdatedAt > 0L) {
                                    append(" · ${dateTimeFormat.format(Date(sub.lastUpdatedAt))}")
                                }
                            },
                            collapsed = isCollapsed,
                            isRefreshing = isRefreshing,
                            onToggleCollapse = { collapsedGroups[sub.id] = !isCollapsed },
                            onEdit = { editingSub = sub },
                            onRefresh = {
                                viewModel.refreshSubscription(sub) { count ->
                                    scope.launch { snackbarHostState.showSnackbar(importedFormat.format(count)) }
                                }
                            },
                            onDelete = { deleteSubConfirm = sub },
                        )
                    }
                    if (!isCollapsed) {
                        itemsIndexed(
                            items = subNodes,
                            key = { _, n -> "node_${n.id}" },
                        ) { idx, node ->
                            ProxyNodeCard(
                                positionIndex = idx,
                                groupSize = subNodes.size,
                                node = node,
                                selected = node.id == uiState.status.selectedNodeId,
                                onSelect = { viewModel.selectNode(node) },
                                onTest = { viewModel.testSingleNode(node) },
                                onDelete = { viewModel.deleteNode(node.id) },
                            )
                        }
                    }
                }

                if (manualNodes.isNotEmpty()) {
                    val manualCollapsed = collapsedGroups[MANUAL_GROUP_KEY] == true
                    item(key = "manual_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { collapsedGroups[MANUAL_GROUP_KEY] = !manualCollapsed }
                                .padding(start = 28.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.proxy_manual_group),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = if (manualCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (!manualCollapsed) {
                        itemsIndexed(
                            items = manualNodes,
                            key = { _, n -> "node_${n.id}" },
                        ) { idx, node ->
                            ProxyNodeCard(
                                positionIndex = idx,
                                groupSize = manualNodes.size,
                                node = node,
                                selected = node.id == uiState.status.selectedNodeId,
                                onSelect = { viewModel.selectNode(node) },
                                onTest = { viewModel.testSingleNode(node) },
                                onDelete = { viewModel.deleteNode(node.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSubDialog) {
        AddSubscriptionDialog(
            onConfirm = { name, url ->
                viewModel.addSubscription(name, url) { count ->
                    scope.launch { snackbarHostState.showSnackbar(importedFormat.format(count)) }
                }
                showSubDialog = false
            },
            onDismiss = { showSubDialog = false },
        )
    }

    if (showManualDialog) {
        AddManualNodeDialog(
            onConfirm = { name, link ->
                viewModel.addManualNode(name, link) { count ->
                    scope.launch { snackbarHostState.showSnackbar(importedFormat.format(count)) }
                }
                showManualDialog = false
            },
            onDismiss = { showManualDialog = false },
        )
    }

    editingSub?.let { sub ->
        EditSubscriptionDialog(
            subscription = sub,
            onConfirm = { updated ->
                viewModel.updateSubscription(updated)
                editingSub = null
            },
            onDismiss = { editingSub = null },
        )
    }

    deleteSubConfirm?.let { sub ->
        DeleteSubscriptionConfirmDialog(
            subscription = sub,
            onConfirm = {
                viewModel.deleteSubscription(sub.id)
                deleteSubConfirm = null
            },
            onDismiss = { deleteSubConfirm = null },
        )
    }
}

private const val MANUAL_GROUP_KEY = -1L
