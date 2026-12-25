package com.dumese.qi.core.proxy

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.model.ProxyRuntimeState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

data class ProxyStatus(
    val runtimeState: ProxyRuntimeState = ProxyRuntimeState.Stopped,
    val mode: ProxyMode = ProxyMode.Rule,
    val activePort: Int? = null,
    val selectedNodeId: Long? = null,
    val selectedNodeName: String? = null,
    val lastError: String? = null,
    val coreAvailable: Boolean = false,
)

interface ProxyController {
    val status: StateFlow<ProxyStatus>
    fun setMode(mode: ProxyMode)
    fun selectNode(node: ProxyNode?)
    fun start(nodes: List<ProxyNode>, mode: ProxyMode)
    fun stop()
    fun activeJavaProxy(): Proxy?
    fun generateRuntimeConfig(nodes: List<ProxyNode>, mode: ProxyMode, port: Int): String
    suspend fun measureTcpLatencyMs(node: ProxyNode, timeoutMs: Int = 3000): Int?
}

@Singleton
class DefaultProxyController @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
) : ProxyController {
    private val json = Json { ignoreUnknownKeys = true }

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
    private var pendingStart: Triple<List<ProxyNode>, ProxyMode, Int>? = null

    private var bound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = IProxyService.Stub.asInterface(service)
            proxyService = stub
            pendingStart?.let { (nodes, mode, port) ->
                pendingStart = null
                invokeStartOnService(stub, nodes, mode, port)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            proxyService = null
            bound = false
            _status.value = _status.value.copy(
                runtimeState = ProxyRuntimeState.Stopped,
                activePort = null,
            )
        }
    }

    override fun setMode(mode: ProxyMode) {
        val current = _status.value
        _status.value = current.copy(mode = mode)
        if (current.runtimeState == ProxyRuntimeState.Running && lastNodes.isNotEmpty()) {
            val port = current.activePort ?: findFreeLocalPort()
            val service = proxyService
            if (service != null) {
                invokeStartOnService(service, lastNodes, mode, port)
            }
        }
    }

    override fun selectNode(node: ProxyNode?) {
        val current = _status.value
        _status.value = current.copy(
            selectedNodeId = node?.id,
            selectedNodeName = node?.name,
        )
        if (current.runtimeState == ProxyRuntimeState.Running && node != null && lastNodes.isNotEmpty()) {
            val reordered = listOf(node) + lastNodes.filterNot { it.id == node.id }
            lastNodes = reordered
            val port = current.activePort ?: findFreeLocalPort()
            val service = proxyService
            if (service != null) {
                invokeStartOnService(service, reordered, current.mode, port)
            }
        }
    }

    override fun start(nodes: List<ProxyNode>, mode: ProxyMode) {
        lastNodes = nodes
        if (!libboxPresent) {
            _status.value = _status.value.copy(
                runtimeState = ProxyRuntimeState.Error,
                mode = mode,
                activePort = null,
                lastError = "libbox (sing-box AAR) is not bundled in this build variant.",
            )
            return
        }
        val port = _status.value.activePort ?: findFreeLocalPort()
        _status.value = _status.value.copy(
            runtimeState = ProxyRuntimeState.Starting,
            mode = mode,
            lastError = null,
        )
        val service = proxyService
        if (service != null) {
            invokeStartOnService(service, nodes, mode, port)
        } else {
            pendingStart = Triple(nodes, mode, port)
            if (!bound) {
                val intent = Intent(appContext, ProxyService::class.java)
                bound = runCatching {
                    appContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
                }.getOrDefault(false)
            }
        }
    }

    private fun invokeStartOnService(
        service: IProxyService,
        nodes: List<ProxyNode>,
        mode: ProxyMode,
        port: Int,
    ) {
        val workDir = ensureRuleSetsCopied()
        val configJson = generateRuntimeConfig(nodes, mode, port)
        val error = runCatching {
            service.startOrReload(configJson, port, workDir.absolutePath)
        }.getOrElse { it.message ?: "ProxyService IPC failed" }

        if (error.isBlank()) {
            _status.value = _status.value.copy(
                runtimeState = ProxyRuntimeState.Running,
                mode = mode,
                activePort = port,
                lastError = null,
            )
        } else {
            _status.value = _status.value.copy(
                runtimeState = ProxyRuntimeState.Error,
                mode = mode,
                activePort = null,
                lastError = error,
            )
        }
    }

    override fun stop() {
        pendingStart = null
        runCatching { proxyService?.stop() }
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

    override fun generateRuntimeConfig(nodes: List<ProxyNode>, mode: ProxyMode, port: Int): String =
        SingBoxConfigGenerator.generate(nodes = nodes, mode = mode, inboundPort = port)

    override suspend fun measureTcpLatencyMs(node: ProxyNode, timeoutMs: Int): Int? {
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

    companion object {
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
