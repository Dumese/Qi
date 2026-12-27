package com.dumese.qi.feature.proxy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.data.repository.ProxyRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.model.ProxySubscription
import com.dumese.qi.core.proxy.ProxyController
import com.dumese.qi.core.proxy.ProxyShareLinkParser
import com.dumese.qi.core.proxy.ProxyStatus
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
import java.net.Proxy
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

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
                val client = if (sub.updateViaProxy) {
                    okHttpClient
                } else {
                    // 复用共享连接池与超时策略，仅显式绕过内置代理
                    okHttpClient.newBuilder().proxy(Proxy.NO_PROXY).build()
                }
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
                    val replaced = proxyRepository.replaceSubscriptionNodes(sub.id, parsed)
                    if (!replaced) {
                        SubscriptionRefreshResult(success = false)
                    } else {
                        syncAfterRefresh()
                        updatedAt = System.currentTimeMillis()
                        SubscriptionRefreshResult(importedCount = parsed.size, success = true)
                    }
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

    private suspend fun syncAfterRefresh() {
        val settings = userSettingsRepository.userSettings.first()
        val nodes = proxyRepository.getNodes()
        val selectedId = settings.proxy.selectedNodeId
        if (selectedId != null && nodes.none { it.id == selectedId }) {
            userSettingsRepository.update {
                it.copy(proxy = it.proxy.copy(selectedNodeId = null))
            }
        }
        proxyController.syncNodes(nodes)
    }

    companion object {
        private const val AUTO_SELECT_INTERVAL_MS = 5 * 60 * 1000L
    }
}
