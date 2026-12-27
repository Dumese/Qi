package com.dumese.qi.core.proxy

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.dumese.qi.core.model.ProxyDomainPolicy
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.model.ProxyRuntimeState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class ProxyStatus(
    val runtimeState: ProxyRuntimeState = ProxyRuntimeState.Stopped,
    val mode: ProxyMode = ProxyMode.Rule,
    val activePort: Int? = null,
    val forwardingHealthy: Boolean? = null,
    val selectedNodeId: Long? = null,
    val selectedNodeName: String? = null,
    val lastError: String? = null,
    val coreAvailable: Boolean = false,
    val allowPinSha256Insecure: Boolean = false,
)

interface ProxyController {
    val status: StateFlow<ProxyStatus>
    fun restoreSelection(
        mode: ProxyMode,
        selectedNodeId: Long?,
        selectedNodeName: String?,
        allowPinSha256Insecure: Boolean = false,
    )
    fun setMode(mode: ProxyMode)
    fun setAllowPinSha256Insecure(enabled: Boolean)
    fun setDomainRules(rules: Map<String, ProxyDomainPolicy>)
    fun selectNode(node: ProxyNode?)
    fun start(nodes: List<ProxyNode>, mode: ProxyMode)
    fun syncNodes(nodes: List<ProxyNode>)
    fun stop()
    suspend fun stopAndWait()
    fun activeJavaProxy(): Proxy?
    fun generateRuntimeConfig(
        nodes: List<ProxyNode>,
        mode: ProxyMode,
        port: Int,
        preferredNodeTag: String? = null,
    ): String
    suspend fun measureTcpLatencyMs(node: ProxyNode, timeoutMs: Int = 3000): Int?
}

@Singleton
class DefaultProxyController @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
) : ProxyController {
    private val json = Json { ignoreUnknownKeys = true }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val operationGeneration = AtomicLong(0L)

    private val libboxPresent: Boolean by lazy {
        runCatching {
            Class.forName("io.nekohasekai.libbox.Libbox")
            true
        }.getOrDefault(false)
    }

    private val _status = MutableStateFlow(ProxyStatus(coreAvailable = libboxPresent))
    override val status: StateFlow<ProxyStatus> = _status.asStateFlow()

    @Volatile
    private var proxyService: IProxyService? = null

    @Volatile
    private var lastNodes: List<ProxyNode> = emptyList()

    @Volatile
    private var domainRules: Map<String, ProxyDomainPolicy> = emptyMap()

    @Volatile
    private var pendingStart: PendingStart? = null

    private var bound = false
    private var bindTimeoutRunnable: Runnable? = null
    private var disconnectReason: String? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            cancelBindTimeout()
            val stub = IProxyService.Stub.asInterface(service)
            proxyService = stub
            bound = true
            val pending = pendingStart
            pendingStart = null
            if (pending != null && pending.generation == operationGeneration.get()) {
                invokeStartOnServiceAsync(
                    service = stub,
                    nodes = pending.nodes,
                    mode = pending.mode,
                    port = pending.port,
                    generation = pending.generation,
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            cancelBindTimeout()
            operationGeneration.incrementAndGet()
            proxyService = null
            bound = false
            pendingStart = null
            val previous = _status.value
            val reason = disconnectReason ?: "Proxy service disconnected"
            disconnectReason = null
            _status.value = _status.value.copy(
                runtimeState = if (previous.runtimeState == ProxyRuntimeState.Running ||
                    previous.runtimeState == ProxyRuntimeState.Starting
                ) {
                    ProxyRuntimeState.Error
                } else {
                    ProxyRuntimeState.Stopped
                },
                activePort = null,
                lastError = if (previous.runtimeState == ProxyRuntimeState.Running ||
                    previous.runtimeState == ProxyRuntimeState.Starting
                ) {
                    reason
                } else {
                    null
                },
            )
        }

        override fun onBindingDied(name: ComponentName?) {
            onServiceDisconnected(name)
        }

        override fun onNullBinding(name: ComponentName?) {
            onServiceDisconnected(name)
        }
    }

    override fun restoreSelection(
        mode: ProxyMode,
        selectedNodeId: Long?,
        selectedNodeName: String?,
        allowPinSha256Insecure: Boolean,
    ) {
        val current = _status.value
        if (current.runtimeState == ProxyRuntimeState.Running || current.runtimeState == ProxyRuntimeState.Starting) {
            return
        }
        _status.value = current.copy(
            mode = mode,
            selectedNodeId = selectedNodeId,
            selectedNodeName = selectedNodeName,
            allowPinSha256Insecure = allowPinSha256Insecure,
        )
    }

    override fun setAllowPinSha256Insecure(enabled: Boolean) {
        val current = _status.value
        if (current.allowPinSha256Insecure == enabled) return
        _status.value = current.copy(allowPinSha256Insecure = enabled)
        if (current.runtimeState == ProxyRuntimeState.Running) {
            val port = current.activePort ?: findFreeLocalPort()
            val service = proxyService
            if (service != null) {
                val generation = operationGeneration.incrementAndGet()
                invokeStartOnServiceAsync(service, lastNodes, current.mode, port, generation)
            } else {
                pendingStart = PendingStart(lastNodes, current.mode, port, operationGeneration.incrementAndGet())
            }
        }
    }

    override fun setDomainRules(rules: Map<String, ProxyDomainPolicy>) {
        val normalized = rules.entries
            .mapNotNull { (host, policy) ->
                val clean = host.trim().lowercase().removePrefix("www.")
                if (clean.isEmpty()) null else clean to policy
            }
            .toMap()
        if (domainRules == normalized) return
        domainRules = normalized
        val current = _status.value
        when (current.runtimeState) {
            ProxyRuntimeState.Running -> {
                val port = current.activePort ?: findFreeLocalPort()
                val service = proxyService
                if (service != null) {
                    val generation = operationGeneration.incrementAndGet()
                    invokeStartOnServiceAsync(service, lastNodes, current.mode, port, generation)
                } else {
                    pendingStart = PendingStart(lastNodes, current.mode, port, operationGeneration.incrementAndGet())
                }
            }
            ProxyRuntimeState.Starting -> {
                val service = proxyService ?: return
                val pending = pendingStart ?: PendingStart(
                    nodes = lastNodes,
                    mode = current.mode,
                    port = current.activePort ?: findFreeLocalPort(),
                    generation = 0L,
                )
                val generation = operationGeneration.incrementAndGet()
                invokeStartOnServiceAsync(service, pending.nodes, pending.mode, pending.port, generation)
            }
            else -> Unit
        }
    }

    override fun setMode(mode: ProxyMode) {
        val current = _status.value
        _status.value = current.copy(mode = mode)
        if (current.runtimeState == ProxyRuntimeState.Running) {
            val port = current.activePort ?: findFreeLocalPort()
            val service = proxyService
            if (service != null) {
                val generation = operationGeneration.incrementAndGet()
                invokeStartOnServiceAsync(service, lastNodes, mode, port, generation)
            } else {
                pendingStart = PendingStart(lastNodes, mode, port, operationGeneration.incrementAndGet())
            }
        } else if (current.runtimeState == ProxyRuntimeState.Starting) {
            pendingStart = pendingStart?.copy(mode = mode)
        }
    }

    override fun selectNode(node: ProxyNode?) {
        val current = _status.value
        _status.value = current.copy(
            selectedNodeId = node?.id,
            selectedNodeName = node?.name,
        )
        if (node != null) {
            lastNodes = listOf(node) + lastNodes.filterNot { it.id == node.id }
        }
        val shouldReload = current.runtimeState == ProxyRuntimeState.Running ||
            (current.runtimeState == ProxyRuntimeState.Error && proxyService != null)
        if (shouldReload) {
            val port = current.activePort ?: findFreeLocalPort()
            val service = proxyService
            if (service != null) {
                val generation = operationGeneration.incrementAndGet()
                if (current.runtimeState == ProxyRuntimeState.Error) {
                    _status.value = _status.value.copy(
                        runtimeState = ProxyRuntimeState.Starting,
                        lastError = null,
                    )
                }
                invokeStartOnServiceAsync(service, lastNodes, current.mode, port, generation)
            } else {
                pendingStart = PendingStart(lastNodes, current.mode, port, operationGeneration.incrementAndGet())
            }
        }
    }

    override fun start(nodes: List<ProxyNode>, mode: ProxyMode) {
        val selectedId = _status.value.selectedNodeId
        val selectedNode = selectedId?.let { id -> nodes.firstOrNull { it.id == id } }
        val orderedNodes = if (selectedNode != null) {
            listOf(selectedNode) + nodes.filterNot { it.id == selectedNode.id }
        } else {
            nodes
        }
        lastNodes = orderedNodes
        if (!libboxPresent) {
            _status.value = _status.value.copy(
                runtimeState = ProxyRuntimeState.Error,
                mode = mode,
                activePort = null,
                lastError = "libbox (sing-box AAR) is not bundled in this build variant.",
            )
            return
        }
        val generation = operationGeneration.incrementAndGet()
        val port = _status.value.activePort ?: findFreeLocalPort()
        _status.value = _status.value.copy(
            runtimeState = ProxyRuntimeState.Starting,
            mode = mode,
            selectedNodeId = selectedNode?.id,
            selectedNodeName = selectedNode?.name,
            lastError = null,
        )
        val service = proxyService
        if (service != null) {
            invokeStartOnServiceAsync(service, orderedNodes, mode, port, generation)
        } else {
            pendingStart = PendingStart(orderedNodes, mode, port, generation)
            if (!bound) {
                val intent = Intent(appContext, ProxyService::class.java)
                bound = runCatching {
                    appContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
                }.getOrDefault(false)
                if (!bound) {
                    pendingStart = null
                    _status.value = _status.value.copy(
                        runtimeState = ProxyRuntimeState.Error,
                        activePort = null,
                        lastError = "Unable to bind proxy service",
                    )
                    return
                }
                scheduleBindTimeout(generation)
            }
        }
    }

    override fun syncNodes(nodes: List<ProxyNode>) {
        val current = _status.value
        val selectedId = current.selectedNodeId
        val selected = selectedId?.let { id -> nodes.firstOrNull { it.id == id } }
        val orderedNodes = if (selected != null) {
            listOf(selected) + nodes.filterNot { it.id == selected.id }
        } else {
            nodes
        }
        lastNodes = orderedNodes
        if (selectedId != null && selected == null) {
            _status.value = current.copy(
                selectedNodeId = null,
                selectedNodeName = null,
                lastError = if (current.runtimeState == ProxyRuntimeState.Error) null else current.lastError,
                runtimeState = if (current.runtimeState == ProxyRuntimeState.Error) {
                    ProxyRuntimeState.Stopped
                } else {
                    current.runtimeState
                },
            )
        }
        val latest = _status.value
        if (latest.runtimeState == ProxyRuntimeState.Running) {
            val port = latest.activePort ?: findFreeLocalPort()
            val service = proxyService
            if (service != null) {
                val generation = operationGeneration.incrementAndGet()
                invokeStartOnServiceAsync(service, orderedNodes, latest.mode, port, generation)
            } else {
                pendingStart = PendingStart(orderedNodes, latest.mode, port, operationGeneration.incrementAndGet())
            }
        } else if (latest.runtimeState == ProxyRuntimeState.Starting) {
            pendingStart = pendingStart?.copy(nodes = orderedNodes)
        }
    }

    // 规则集拷贝、配置序列化与跨进程 IPC 均在 IO 线程执行，避免阻塞主线程
    private fun invokeStartOnServiceAsync(
        service: IProxyService,
        nodes: List<ProxyNode>,
        mode: ProxyMode,
        port: Int,
        generation: Long,
    ) {
        ioScope.launch {
            val result = runCatching {
                val preferredTag = _status.value.selectedNodeName
                    ?.takeIf { tag -> nodes.any { it.name == tag } }
                val selectedNode = preferredTag?.let { tag ->
                    nodes.firstOrNull { it.name == tag }
                }
                val shouldVerifyHealth = selectedNode?.protocol?.uppercase() in HEALTH_CHECK_PROTOCOLS
                val workDir = ensureRuleSetsCopied()
                val configJson = generateRuntimeConfig(nodes, mode, port, preferredTag)
                val serviceError = service.startOrReload(configJson, port, workDir.absolutePath)
                shouldVerifyHealth to serviceError
            }
            mainHandler.post {
                if (generation != operationGeneration.get()) return@post
                val error = result.exceptionOrNull()?.message
                    ?: result.getOrNull()?.second
                    ?: "ProxyService IPC failed"
                if (error.isBlank()) {
                    _status.value = _status.value.copy(
                        runtimeState = ProxyRuntimeState.Running,
                        mode = mode,
                        activePort = port,
                        forwardingHealthy = if (mode == ProxyMode.Direct) true else null,
                        lastError = null,
                    )
                    if (result.getOrNull()?.first == true) {
                        verifyOutboundHealth(generation, port)
                    }
                } else {
                    _status.value = _status.value.copy(
                        runtimeState = ProxyRuntimeState.Error,
                        mode = mode,
                        activePort = null,
                        forwardingHealthy = null,
                        lastError = error,
                    )
                }
            }
        }
    }

    override fun stop() {
        operationGeneration.incrementAndGet()
        pendingStart = null
        cancelBindTimeout()
        val service = proxyService
        _status.value = _status.value.copy(
            runtimeState = ProxyRuntimeState.Stopped,
            activePort = null,
            lastError = null,
        )
        ioScope.launch {
            runCatching { service?.stop() }
        }
    }

    override suspend fun stopAndWait() {
        operationGeneration.incrementAndGet()
        pendingStart = null
        cancelBindTimeout()
        val service = proxyService
        withContext(Dispatchers.IO) {
            runCatching { service?.stop() }
        }
        _status.value = _status.value.copy(
            runtimeState = ProxyRuntimeState.Stopped,
            activePort = null,
            lastError = null,
        )
    }

    override fun activeJavaProxy(): Proxy? {
        val st = _status.value
        val port = st.activePort ?: return null
        if (st.runtimeState != ProxyRuntimeState.Running || st.mode == ProxyMode.Direct) return null
        return Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
    }

    override fun generateRuntimeConfig(
        nodes: List<ProxyNode>,
        mode: ProxyMode,
        port: Int,
        preferredNodeTag: String?,
    ): String = SingBoxConfigGenerator.generate(
        nodes = nodes,
        mode = mode,
        inboundPort = port,
        preferredNodeTag = preferredNodeTag,
        allowPinSha256Insecure = _status.value.allowPinSha256Insecure,
        domainRules = domainRules,
    )

    override suspend fun measureTcpLatencyMs(node: ProxyNode, timeoutMs: Int): Int? {
        val proto = node.protocol.uppercase()
        // Hysteria2 / TUIC 基于 UDP/QUIC，TCP 握手探测会误报超时
        if (proto == "HYSTERIA2" || proto == "HY2" || proto == "TUIC") {
            return LATENCY_UDP_UNSUPPORTED
        }
        val obj = runCatching { json.parseToJsonElement(node.outboundJson).jsonObject }.getOrNull()
            ?: return null
        val server = obj["server"]?.jsonPrimitive?.content ?: return null
        val port = obj["server_port"]?.jsonPrimitive?.intOrNull ?: return null
        val start = System.currentTimeMillis()
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(server, port), timeoutMs)
            }
            (System.currentTimeMillis() - start).toInt()
        }.getOrNull()
    }

    private fun findFreeLocalPort(): Int = runCatching {
        ServerSocket(0).use { it.localPort }
    }.getOrDefault(10808)

    private fun verifyOutboundHealth(generation: Long, port: Int) {
        ioScope.launch {
            delay(300)
            if (generation != operationGeneration.get()) return@launch
            val current = _status.value
            if (current.runtimeState != ProxyRuntimeState.Running || current.activePort != port) {
                return@launch
            }

            val healthy = runCatching {
                val connection = URL("https://connectivitycheck.gstatic.com/generate_204")
                    .openConnection(
                        Proxy(
                            Proxy.Type.HTTP,
                            InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), port),
                        ),
                    ) as HttpURLConnection
                connection.connectTimeout = HEALTH_CHECK_TIMEOUT_MS
                connection.readTimeout = HEALTH_CHECK_TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                try {
                    connection.responseCode in HEALTH_RESPONSE_CODES
                } finally {
                    connection.disconnect()
                }
            }.getOrDefault(false)

            val latest = _status.value
            if (generation == operationGeneration.get() &&
                latest.runtimeState == ProxyRuntimeState.Running &&
                latest.activePort == port
            ) {
                _status.value = latest.copy(
                    forwardingHealthy = healthy,
                    lastError = if (healthy) null else latest.lastError,
                )
            }
        }
    }

    private fun ensureRuleSetsCopied(): File {
        val dir = File(appContext.filesDir, "singbox").apply { mkdirs() }
        val files = listOf("geosite-cn.srs", "geosite-category-ads-all.srs", "geoip-cn.srs")
        files.forEach { name ->
            val target = File(dir, name)
            if (!target.exists() || target.length() == 0L) {
                runCatching {
                    appContext.assets.open("rulesets/$name").use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
        }
        return dir
    }

    private fun scheduleBindTimeout(generation: Long) {
        cancelBindTimeout()
        val runnable = Runnable {
            if (generation != operationGeneration.get() || proxyService != null) return@Runnable
            pendingStart = null
            disconnectReason = "Timed out waiting for proxy service"
            _status.value = _status.value.copy(
                runtimeState = ProxyRuntimeState.Error,
                activePort = null,
                lastError = "Timed out waiting for proxy service",
            )
            runCatching { appContext.unbindService(serviceConnection) }
            bound = false
        }
        bindTimeoutRunnable = runnable
        mainHandler.postDelayed(runnable, BIND_TIMEOUT_MS)
    }

    private fun cancelBindTimeout() {
        bindTimeoutRunnable?.let(mainHandler::removeCallbacks)
        bindTimeoutRunnable = null
    }

    private data class PendingStart(
        val nodes: List<ProxyNode>,
        val mode: ProxyMode,
        val port: Int,
        val generation: Long,
    )

    companion object {
        private const val BIND_TIMEOUT_MS = 10_000L
        private const val HEALTH_CHECK_TIMEOUT_MS = 5_000
        private val HEALTH_RESPONSE_CODES = 200..299
        private val HEALTH_CHECK_PROTOCOLS = setOf("HYSTERIA2", "HY2", "TUIC")
        const val LATENCY_UDP_UNSUPPORTED = -2
        const val WEBRTC_ANTI_LEAK_JS = """
            (function() {
                if (window.__qiWebRtcProtected) return;
                window.__qiWebRtcProtected = true;
                var OrigPC = window.RTCPeerConnection || window.webkitRTCPeerConnection;
                if (!OrigPC) return;
                function WrappedPC(config, constraints) {
                    var safeConfig = Object.assign({}, config || {}, { iceTransportPolicy: 'relay' });
                    return new OrigPC(safeConfig, constraints);
                }
                WrappedPC.prototype = OrigPC.prototype;
                window.RTCPeerConnection = WrappedPC;
                if (window.webkitRTCPeerConnection) window.webkitRTCPeerConnection = WrappedPC;
            })();
        """
    }
}
