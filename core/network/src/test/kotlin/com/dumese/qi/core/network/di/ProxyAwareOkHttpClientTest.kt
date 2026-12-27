package com.dumese.qi.core.network.di

import com.dumese.qi.core.model.ProxyDomainPolicy
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.proxy.ProxyController
import com.dumese.qi.core.proxy.ProxyStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.ConnectionPool
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class ProxyAwareOkHttpClientTest {

    @Test
    fun `reuses connection when proxy route unchanged and evicts on route change`() {
        val acceptedConnections = AtomicInteger(0)
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                acceptedConnections.incrementAndGet()
                thread(isDaemon = true) {
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII))
                        val out = s.getOutputStream()
                        while (true) {
                            val requestLine = reader.readLine() ?: break
                            if (requestLine.isEmpty()) continue
                            while (true) {
                                val header = reader.readLine() ?: return@use
                                if (header.isEmpty()) break
                            }
                            val body = "ok".toByteArray(StandardCharsets.US_ASCII)
                            val response = (
                                "HTTP/1.1 200 OK\r\n" +
                                    "Content-Length: ${body.size}\r\n" +
                                    "Connection: keep-alive\r\n\r\n"
                                ).toByteArray(StandardCharsets.US_ASCII)
                            out.write(response)
                            out.write(body)
                            out.flush()
                        }
                    }
                }
            }
        }

        try {
            val controller = FakeProxyController(
                ProxyStatus(runtimeState = ProxyRuntimeState.Stopped, mode = ProxyMode.Rule),
            )
            val pool = ConnectionPool(5, 5, TimeUnit.MINUTES)
            val client = createProxyAwareOkHttpClient(controller, pool)
            val url = "http://127.0.0.1:${server.localPort}/ping"

            fun requestOnce() {
                client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    assertEquals(200, resp.code)
                    assertEquals("ok", resp.body.string())
                }
            }

            requestOnce()
            requestOnce()
            assertEquals(1, acceptedConnections.get())

            // 代理启停/端口变化时应驱逐空闲连接并建立新连接。
            controller.mutableStatus.value = ProxyStatus(
                runtimeState = ProxyRuntimeState.Running,
                mode = ProxyMode.Rule,
                activePort = 10808,
                selectedNodeId = 1L,
            )
            requestOnce()
            assertEquals(2, acceptedConnections.get())

            // 仅切换选中节点也应驱逐旧连接。
            controller.mutableStatus.value = controller.mutableStatus.value.copy(selectedNodeId = 2L)
            requestOnce()
            assertEquals(3, acceptedConnections.get())

            // 仅切换模式也应驱逐旧连接。
            controller.mutableStatus.value = controller.mutableStatus.value.copy(mode = ProxyMode.Global)
            requestOnce()
            assertEquals(4, acceptedConnections.get())

            // 仅切换 pinSHA256 兼容开关也应驱逐旧连接。
            controller.mutableStatus.value = controller.mutableStatus.value.copy(allowPinSha256Insecure = true)
            requestOnce()
            assertEquals(5, acceptedConnections.get())

            // 路由键不变时继续正常复用连接池。
            requestOnce()
            assertEquals(5, acceptedConnections.get())
        } finally {
            server.close()
            worker.join(1_000)
        }
    }

    private class FakeProxyController(initial: ProxyStatus) : ProxyController {
        val mutableStatus = MutableStateFlow(initial)
        override val status: StateFlow<ProxyStatus> = mutableStatus

        override fun restoreSelection(
            mode: ProxyMode,
            selectedNodeId: Long?,
            selectedNodeName: String?,
            allowPinSha256Insecure: Boolean,
        ) = Unit

        override fun setMode(mode: ProxyMode) = Unit
        override fun setAllowPinSha256Insecure(enabled: Boolean) = Unit
        override fun setDomainRules(rules: Map<String, ProxyDomainPolicy>) = Unit
        override fun selectNode(node: ProxyNode?) = Unit
        override fun start(nodes: List<ProxyNode>, mode: ProxyMode) = Unit
        override fun syncNodes(nodes: List<ProxyNode>) = Unit
        override fun stop() = Unit
        override suspend fun stopAndWait() = Unit
        override fun activeJavaProxy(): Proxy? = null
        override fun generateRuntimeConfig(
            nodes: List<ProxyNode>,
            mode: ProxyMode,
            port: Int,
            preferredNodeTag: String?,
        ): String = ""

        override suspend fun measureTcpLatencyMs(node: ProxyNode, timeoutMs: Int): Int? = null
    }
}
