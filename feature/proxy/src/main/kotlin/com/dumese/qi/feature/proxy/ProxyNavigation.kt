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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.data.repository.ProxyRepository
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.ProxySubscription
import com.dumese.qi.core.proxy.ProxyController
import com.dumese.qi.core.proxy.ProxyShareLinkParser
import com.dumese.qi.core.proxy.ProxyStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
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
)

@HiltViewModel
class ProxyViewModel @Inject constructor(
    private val proxyController: ProxyController,
    private val proxyRepository: ProxyRepository,
    private val okHttpClient: OkHttpClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val isTesting = MutableStateFlow(false)

    val uiState: StateFlow<ProxyUiState> = combine(
        proxyController.status,
        proxyRepository.observeSubscriptions(),
        proxyRepository.observeNodes(),
        isTesting,
    ) { status, subs, nodes, testing ->
        ProxyUiState(status, subs, nodes, testing)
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
    }

    fun setMode(mode: ProxyMode) = proxyController.setMode(mode)

    fun selectNode(node: ProxyNode) = proxyController.selectNode(node)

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
            val subId = proxyRepository.addSubscription(
                ProxySubscription(name = name.ifBlank { url }, url = url.trim()),
            )
            val count = refreshSubscriptionInternal(
                ProxySubscription(id = subId, name = name.ifBlank { url }, url = url.trim()),
            )
            onDone(count)
        }
    }

    fun refreshSubscription(sub: ProxySubscription, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val count = refreshSubscriptionInternal(sub)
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
        viewModelScope.launch { proxyRepository.deleteSubscription(id) }
    }

    fun deleteNode(id: Long) {
        viewModelScope.launch { proxyRepository.deleteNode(id) }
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
            proxyController.selectNode(fastest)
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
    var showAddMenu by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var editingSub by remember { mutableStateOf<ProxySubscription?>(null) }

    val importedFormat = stringResource(R.string.proxy_imported_count)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.proxy_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.proxy_back))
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
                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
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
                                        ProxyRuntimeState.Error -> stringResource(R.string.proxy_status_error)
                                        else -> stringResource(R.string.proxy_status_off)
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
                            Switch(
                                checked = uiState.status.runtimeState == ProxyRuntimeState.Running,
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

            if (uiState.subscriptions.isNotEmpty()) {
                items(items = uiState.subscriptions, key = { "sub_${it.id}" }) { sub ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingSub = sub },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sub.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${sub.updateIntervalHours}h" + if (sub.updateViaProxy) " · Proxy" else " · Direct",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.refreshSubscription(sub) { count ->
                                    scope.launch { snackbarHostState.showSnackbar(importedFormat.format(count)) }
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.deleteSubscription(sub.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            if (uiState.nodes.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.proxy_empty_nodes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                items(items = uiState.nodes, key = { "node_${it.id}" }) { node ->
                    val selected = node.id == uiState.status.selectedNodeId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectNode(node) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = { viewModel.selectNode(node) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = node.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = node.protocol,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val latencyText = when (val ms = node.latencyMs) {
                            null -> "—"
                            in 0..Int.MAX_VALUE -> "${ms}ms"
                            else -> stringResource(R.string.proxy_timeout)
                        }
                        val latencyColor = when (val ms = node.latencyMs) {
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                            in 0..149 -> Color(0xFF2E7D32)
                            in 150..399 -> Color(0xFFEF6C00)
                            else -> MaterialTheme.colorScheme.error
                        }
                        Text(text = latencyText, color = latencyColor, style = MaterialTheme.typography.labelMedium)
                        IconButton(onClick = { viewModel.deleteNode(node.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }

    if (showSubDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSubDialog = false },
            title = { Text(stringResource(R.string.proxy_add_subscription)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.proxy_sub_name)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.proxy_sub_url)) },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addSubscription(name, url) { count ->
                            scope.launch { snackbarHostState.showSnackbar(importedFormat.format(count)) }
                        }
                        showSubDialog = false
                    },
                    enabled = url.trim().startsWith("http"),
                ) {
                    Text(stringResource(R.string.proxy_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubDialog = false }) {
                    Text(stringResource(R.string.proxy_cancel))
                }
            },
        )
    }

    if (showManualDialog) {
        var name by remember { mutableStateOf("") }
        var link by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text(stringResource(R.string.proxy_manual_node)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.proxy_sub_name)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = link,
                        onValueChange = { link = it },
                        label = { Text("ss:// vmess:// vless:// trojan:// hy2:// tuic://") },
                        singleLine = false,
                        maxLines = 4,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addManualNode(name, link) { count ->
                            scope.launch { snackbarHostState.showSnackbar(importedFormat.format(count)) }
                        }
                        showManualDialog = false
                    },
                    enabled = link.isNotBlank(),
                ) {
                    Text(stringResource(R.string.proxy_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) {
                    Text(stringResource(R.string.proxy_cancel))
                }
            },
        )
    }

    editingSub?.let { sub ->
        var name by remember(sub) { mutableStateOf(sub.name) }
        var interval by remember(sub) { mutableStateOf(sub.updateIntervalHours.toString()) }
        var viaProxy by remember(sub) { mutableStateOf(sub.updateViaProxy) }
        AlertDialog(
            onDismissRequest = { editingSub = null },
            title = { Text(sub.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.proxy_sub_name)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = interval,
                        onValueChange = { interval = it },
                        label = { Text(stringResource(R.string.proxy_sub_interval_hours)) },
                        singleLine = true,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.proxy_sub_via_proxy), modifier = Modifier.weight(1f))
                        Switch(checked = viaProxy, onCheckedChange = { viaProxy = it })
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateSubscription(
                            sub.copy(
                                name = name.ifBlank { sub.name },
                                updateIntervalHours = interval.toIntOrNull()?.coerceIn(1, 168) ?: sub.updateIntervalHours,
                                updateViaProxy = viaProxy,
                            ),
                        )
                        editingSub = null
                    },
                ) { Text(stringResource(R.string.proxy_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingSub = null }) { Text(stringResource(R.string.proxy_cancel)) }
            },
        )
    }
}
