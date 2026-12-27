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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiCardContainer
import com.dumese.qi.core.designsystem.theme.qiElevatedOverlay
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.QiSectionHeader
import com.dumese.qi.core.ui.component.QiSegmentedButtonRow
import com.dumese.qi.core.ui.component.QiStatusBadge
import com.dumese.qi.core.ui.component.QiStatusTone
import com.dumese.qi.core.ui.component.QiTopAppBar
import com.dumese.qi.core.ui.component.qiMaxContentWidth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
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
    val autoSelect: Boolean = false,
)

data class SubscriptionRefreshResult(
    val importedCount: Int = 0,
    val success: Boolean = false,
    val errorReason: String? = null,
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
    private val autoSelect = MutableStateFlow(false)
    private val testMutex = Mutex()
    private var autoSelectJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = userSettingsRepository.userSettings.first().proxy
            autoSelect.value = saved.autoSelect
            val nodes = proxyRepository.getNodes()
            val savedNode = saved.selectedNodeId?.let { id -> nodes.firstOrNull { it.id == id } }
            proxyController.restoreSelection(
                mode = saved.mode,
                selectedNodeId = savedNode?.id,
                selectedNodeName = savedNode?.name,
                allowPinSha256Insecure = saved.allowPinSha256Insecure,
            )
            if (saved.autoSelect) startAutoSelectLoop()
        }
    }

    val uiState: StateFlow<ProxyUiState> = combine(
        combine(
            proxyController.status,
            proxyRepository.observeSubscriptions(),
            proxyRepository.observeNodes(),
        ) { status, subs, nodes -> Triple(status, subs, nodes) },
        combine(isTesting, refreshingSubIds, autoSelect) { testing, refreshing, auto ->
            Triple(testing, refreshing, auto)
        },
    ) { (status, subs, nodes), (testing, refreshing, auto) ->
        ProxyUiState(status, subs, nodes, testing, refreshing, auto)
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

    fun setAllowPinSha256Insecure(enabled: Boolean) {
        proxyController.setAllowPinSha256Insecure(enabled)
        viewModelScope.launch {
            userSettingsRepository.update {
                it.copy(proxy = it.proxy.copy(allowPinSha256Insecure = enabled))
            }
        }
    }

    fun selectNode(node: ProxyNode) {
        autoSelect.value = false
        stopAutoSelectLoop()
        proxyController.selectNode(node)
        viewModelScope.launch {
            userSettingsRepository.update {
                it.copy(proxy = it.proxy.copy(selectedNodeId = node.id, autoSelect = false))
            }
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

    fun addSubscription(name: String, url: String, onDone: (SubscriptionRefreshResult) -> Unit) {
        viewModelScope.launch {
            val cleanUrl = url.trim()
            val subId = proxyRepository.addSubscription(
                ProxySubscription(name = name.trim().ifBlank { cleanUrl }, url = cleanUrl),
            )
            refreshingSubIds.value = refreshingSubIds.value + subId
            val result = refreshSubscriptionInternal(
                ProxySubscription(id = subId, name = name.trim().ifBlank { cleanUrl }, url = cleanUrl),
            )
            refreshingSubIds.value = refreshingSubIds.value - subId
            onDone(result)
        }
    }

    fun refreshSubscription(sub: ProxySubscription, onDone: (SubscriptionRefreshResult) -> Unit) {
        if (sub.id in refreshingSubIds.value) return
        viewModelScope.launch {
            refreshingSubIds.value = refreshingSubIds.value + sub.id
            val result = refreshSubscriptionInternal(sub)
            refreshingSubIds.value = refreshingSubIds.value - sub.id
            onDone(result)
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
            val targetName = name.trim()
            val parsed = ProxyShareLinkParser.parseSubscription(shareLink).map { node ->
                if (targetName.isNotEmpty()) {
                    node.copy(
                        name = targetName,
                        outboundJson = ProxyShareLinkParser.rewriteOutboundTag(node.outboundJson, targetName),
                    )
                } else {
                    node
                }
            }
            if (parsed.isNotEmpty()) {
                proxyRepository.addNodes(parsed)
            }
            onDone(parsed.size)
        }
    }

    private suspend fun refreshSubscriptionInternal(sub: ProxySubscription): SubscriptionRefreshResult =
        withContext(ioDispatcher) {
            val attemptAt = System.currentTimeMillis()
            var updatedAt: Long? = null
            val result = try {
                val client = if (sub.updateViaProxy) okHttpClient else OkHttpClient()
                val body = client.newCall(Request.Builder().url(sub.url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    resp.body.string()
                }
                val parsed = ProxyShareLinkParser.parseSubscription(body)
                if (parsed.isEmpty()) {
                    SubscriptionRefreshResult(success = false, errorReason = "No valid nodes found")
                } else {
                    proxyRepository.replaceSubscriptionNodes(sub.id, parsed)
                    updatedAt = System.currentTimeMillis()
                    SubscriptionRefreshResult(importedCount = parsed.size, success = true)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                SubscriptionRefreshResult(
                    success = false,
                    errorReason = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName,
                )
            }
            proxyRepository.recordSubscriptionRefresh(sub.id, attemptAt, updatedAt)
            result
        }

    fun deleteSubscription(id: Long) {
        viewModelScope.launch {
            val selectedBefore = uiState.value.status.selectedNodeId
            proxyRepository.deleteSubscription(id)
            syncAfterDeletion(selectedWasDeleted = selectedBefore != null && uiState.value.nodes.none {
                it.id == selectedBefore && it.subscriptionId != id
            })
        }
    }

    fun deleteNode(id: Long) {
        viewModelScope.launch {
            val selectedWasDeleted = uiState.value.status.selectedNodeId == id
            proxyRepository.deleteNode(id)
            syncAfterDeletion(selectedWasDeleted)
        }
    }

    fun testAllNodes() {
        if (uiState.value.nodes.isEmpty() || !testMutex.tryLock()) return
        isTesting.value = true
        viewModelScope.launch {
            try {
                measureNodes(proxyRepository.getNodes())
            } finally {
                isTesting.value = false
                testMutex.unlock()
            }
        }
    }

    fun setAutoSelect(enabled: Boolean) {
        if (autoSelect.value == enabled) return
        autoSelect.value = enabled
        if (enabled) {
            startAutoSelectLoop()
        } else {
            stopAutoSelectLoop()
        }
        viewModelScope.launch {
            userSettingsRepository.update {
                it.copy(proxy = it.proxy.copy(autoSelect = enabled))
            }
        }
    }

    private fun startAutoSelectLoop() {
        stopAutoSelectLoop()
        autoSelectJob = viewModelScope.launch {
            while (currentCoroutineContext().isActive) {
                runAutoSelectCycle()
                delay(AUTO_SELECT_INTERVAL_MS)
            }
        }
    }

    private fun stopAutoSelectLoop() {
        autoSelectJob?.cancel()
        autoSelectJob = null
    }

    private suspend fun runAutoSelectCycle() {
        if (!autoSelect.value || !testMutex.tryLock()) return
        isTesting.value = true
        try {
            val nodes = proxyRepository.getNodes()
            if (nodes.isEmpty()) return
            val measured = measureNodes(nodes)
            if (!autoSelect.value) return
            val reachable = measured.filter { (it.second ?: -1) > 0 }
            val candidates = reachable
                .filterNot { ProxyShareLinkParser.isInfoPlaceholderNode(it.first.name) }
                .ifEmpty { reachable }
            val fastest = candidates
                .minByOrNull { it.second ?: Int.MAX_VALUE }
                ?.first ?: return
            proxyController.selectNode(fastest)
            userSettingsRepository.update {
                it.copy(proxy = it.proxy.copy(selectedNodeId = fastest.id, autoSelect = true))
            }
        } finally {
            isTesting.value = false
            testMutex.unlock()
        }
    }

    private suspend fun measureNodes(nodes: List<ProxyNode>): List<Pair<ProxyNode, Int?>> =
        withContext(ioDispatcher) {
            val semaphore = Semaphore(8)
            nodes.map { node ->
                async {
                    semaphore.withPermit {
                        val latency = proxyController.measureTcpLatencyMs(node)
                        proxyRepository.updateNodeLatency(node.id, latency ?: -1)
                        node to latency
                    }
                }
            }.awaitAll()
        }

    private suspend fun syncAfterDeletion(selectedWasDeleted: Boolean) {
        val settings = userSettingsRepository.userSettings.first()
        val nodes = proxyRepository.getNodes()
        val selectedId = settings.proxy.selectedNodeId
        val selectedStillExists = selectedId != null && nodes.any { it.id == selectedId }
        if (selectedId != null && !selectedStillExists) {
            userSettingsRepository.update {
                it.copy(proxy = it.proxy.copy(selectedNodeId = null))
            }
        }
        if (selectedWasDeleted && settings.proxy.enabled) {
            if (nodes.isEmpty()) {
                proxyController.stop()
                proxyController.syncNodes(emptyList())
                userSettingsRepository.update {
                    it.copy(proxy = it.proxy.copy(enabled = false, selectedNodeId = null))
                }
            } else {
                proxyController.start(nodes, settings.proxy.mode)
            }
        } else {
            if (selectedWasDeleted) proxyController.selectNode(null)
            proxyController.syncNodes(nodes)
        }
    }

    companion object {
        private const val AUTO_SELECT_INTERVAL_MS = 5 * 60 * 1000L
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

    var showAddMenu by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var editingSub by remember { mutableStateOf<ProxySubscription?>(null) }
    var deleteSubConfirm by remember { mutableStateOf<ProxySubscription?>(null) }
    val collapsedGroups = remember { mutableStateMapOf<Long, Boolean>() }

    val importedFormat = stringResource(R.string.proxy_imported_count)
    val refreshFailedText = stringResource(R.string.proxy_subscription_refresh_failed)
    val refreshFailedReasonFormat = stringResource(R.string.proxy_subscription_refresh_failed_reason)

    val pageBackground = MaterialTheme.qiListBackdrop
    Scaffold(
        containerColor = pageBackground,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            QiTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.proxy_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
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
                        FilledTonalIconButton(onClick = { showAddMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.proxy_add),
                                modifier = Modifier.size(20.dp),
                            )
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
            Surface(color = MaterialTheme.qiElevatedOverlay, tonalElevation = 0.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    Row(
                        modifier = Modifier
                            .qiMaxContentWidth()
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
                            onClick = { viewModel.setAutoSelect(!uiState.autoSelect) },
                            enabled = uiState.nodes.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(
                                    if (uiState.autoSelect) {
                                        R.string.proxy_auto_select_on
                                    } else {
                                        R.string.proxy_auto_select
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        val isStarting = uiState.status.runtimeState == ProxyRuntimeState.Starting
        val isRunning = uiState.status.runtimeState == ProxyRuntimeState.Running
        val hasPinSha256Nodes = remember(uiState.nodes) {
            uiState.nodes.any { ProxyShareLinkParser.hasPinSha256(it.outboundJson) }
        }
        val nodesBySub = remember(uiState.nodes) { uiState.nodes.groupBy { it.subscriptionId } }
        val manualNodes = nodesBySub[null].orEmpty()

        LazyColumn(
            modifier = Modifier
                .qiMaxContentWidth()
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "status_card") {
                val statusTitle = when (uiState.status.runtimeState) {
                    ProxyRuntimeState.Running -> stringResource(R.string.proxy_status_on)
                    ProxyRuntimeState.Starting -> stringResource(R.string.proxy_status_starting)
                    ProxyRuntimeState.Error -> stringResource(R.string.proxy_status_error)
                    ProxyRuntimeState.Stopped -> stringResource(R.string.proxy_status_off)
                }
                val statusBadgeText = when (uiState.status.runtimeState) {
                    ProxyRuntimeState.Running -> stringResource(R.string.proxy_badge_connected)
                    ProxyRuntimeState.Starting -> stringResource(R.string.proxy_badge_connecting)
                    ProxyRuntimeState.Error -> stringResource(R.string.proxy_badge_error)
                    ProxyRuntimeState.Stopped -> stringResource(R.string.proxy_badge_disconnected)
                }
                val statusBadgeTone = when (uiState.status.runtimeState) {
                    ProxyRuntimeState.Running -> QiStatusTone.Success
                    ProxyRuntimeState.Starting -> QiStatusTone.Warning
                    ProxyRuntimeState.Error -> QiStatusTone.Danger
                    ProxyRuntimeState.Stopped -> QiStatusTone.Neutral
                }
                Surface(
                    shape = QiShapes.GroupOuter,
                    color = MaterialTheme.qiCardContainer,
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = statusTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    QiStatusBadge(text = statusBadgeText, tone = statusBadgeTone)
                                }
                                uiState.status.selectedNodeName?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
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
                        QiSegmentedButtonRow(
                            options = ProxyMode.entries,
                            selectedOption = uiState.status.mode,
                            onSelect = viewModel::setMode,
                            label = { mode ->
                                when (mode) {
                                    ProxyMode.Rule -> stringResource(R.string.proxy_mode_rule)
                                    ProxyMode.Global -> stringResource(R.string.proxy_mode_global)
                                    ProxyMode.Direct -> stringResource(R.string.proxy_mode_direct)
                                }
                            },
                        )
                        uiState.status.lastError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        if (hasPinSha256Nodes) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isStarting) {
                                        viewModel.setAllowPinSha256Insecure(!uiState.status.allowPinSha256Insecure)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.proxy_allow_pin_sha256_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = stringResource(R.string.proxy_allow_pin_sha256_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = uiState.status.allowPinSha256Insecure,
                                    enabled = !isStarting,
                                    onCheckedChange = viewModel::setAllowPinSha256Insecure,
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.subscriptions.isEmpty() && uiState.nodes.isEmpty()) {
                item(key = "empty") {
                    Box(modifier = Modifier.fillParentMaxHeight(0.6f)) {
                        QiEmptyState(
                            title = stringResource(R.string.proxy_empty_nodes),
                            icon = Icons.Rounded.VpnKey,
                            description = stringResource(R.string.proxy_empty_nodes_desc),
                            actionLabel = stringResource(R.string.proxy_add_subscription),
                            onAction = { showSubDialog = true },
                        )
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
                            subtitle = subscriptionSubtitle(
                                nodeCount = subNodes.size,
                                updateViaProxy = sub.updateViaProxy,
                                lastUpdatedAt = sub.lastUpdatedAt,
                            ),
                            collapsed = isCollapsed,
                            isRefreshing = isRefreshing,
                            onToggleCollapse = { collapsedGroups[sub.id] = !isCollapsed },
                            onEdit = { editingSub = sub },
                            onRefresh = {
                                viewModel.refreshSubscription(sub) { result ->
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            when {
                                                result.success -> importedFormat.format(result.importedCount)
                                                !result.errorReason.isNullOrBlank() ->
                                                    refreshFailedReasonFormat.format(result.errorReason)
                                                else -> refreshFailedText
                                            },
                                        )
                                    }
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
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }

                if (manualNodes.isNotEmpty()) {
                    val manualCollapsed = collapsedGroups[MANUAL_GROUP_KEY] == true
                    item(key = "manual_header") {
                        QiSectionHeader(
                            title = stringResource(R.string.proxy_manual_group),
                            trailing = {
                                Icon(
                                    imageVector = if (manualCollapsed) {
                                        Icons.Rounded.ExpandMore
                                    } else {
                                        Icons.Rounded.ExpandLess
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            modifier = Modifier.clickable {
                                collapsedGroups[MANUAL_GROUP_KEY] = !manualCollapsed
                            },
                        )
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
                                modifier = Modifier.animateItem(),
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
                viewModel.addSubscription(name, url) { result ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            when {
                                result.success -> importedFormat.format(result.importedCount)
                                !result.errorReason.isNullOrBlank() ->
                                    refreshFailedReasonFormat.format(result.errorReason)
                                else -> refreshFailedText
                            },
                        )
                    }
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

/** 订阅分组头副信息：`12 节点 · 走代理 · 2 小时前更新`。 */
@Composable
private fun subscriptionSubtitle(
    nodeCount: Int,
    updateViaProxy: Boolean,
    lastUpdatedAt: Long,
): String = buildString {
    append(stringResource(R.string.proxy_sub_nodes_short, nodeCount))
    append(" · ")
    append(
        if (updateViaProxy) {
            stringResource(R.string.proxy_via_proxy_short)
        } else {
            stringResource(R.string.proxy_via_direct_short)
        },
    )
    append(" · ")
    append(relativeUpdatedAt(lastUpdatedAt))
}

@Composable
private fun relativeUpdatedAt(timestamp: Long): String {
    if (timestamp <= 0L) return stringResource(R.string.proxy_updated_never)
    val elapsedMinutes = ((System.currentTimeMillis() - timestamp) / 60_000L).coerceAtLeast(0L)
    return when {
        elapsedMinutes < 1L -> stringResource(R.string.proxy_updated_just_now)
        elapsedMinutes < 60L -> stringResource(R.string.proxy_updated_minutes, elapsedMinutes)
        elapsedMinutes < 24L * 60L -> stringResource(R.string.proxy_updated_hours, elapsedMinutes / 60L)
        else -> stringResource(R.string.proxy_updated_days, elapsedMinutes / (24L * 60L))
    }
}
