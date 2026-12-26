package com.dumese.qi.core.network.di

import com.dumese.qi.core.common.url.ProxyBypass
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.proxy.ProxyController
import com.dumese.qi.core.proxy.ProxyStatus
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import javax.inject.Singleton

private data class ProxyRouteKey(
    val runtimeState: ProxyRuntimeState,
    val mode: ProxyMode,
    val activePort: Int?,
    val selectedNodeId: Long?,
    val allowPinSha256Insecure: Boolean,
)

private fun ProxyStatus.toRouteKey() = ProxyRouteKey(
    runtimeState = runtimeState,
    mode = mode,
    activePort = activePort,
    selectedNodeId = selectedNodeId,
    allowPinSha256Insecure = allowPinSha256Insecure,
)

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun providesOkHttpClient(
        proxyController: ProxyController,
    ): OkHttpClient = createProxyAwareOkHttpClient(proxyController)
}

internal fun createProxyAwareOkHttpClient(
    proxyController: ProxyController,
    connectionPool: ConnectionPool = ConnectionPool(),
): OkHttpClient {
    val evictLock = Any()
    var lastRouteKey = proxyController.status.value.toRouteKey()

    return OkHttpClient.Builder()
        .connectionPool(connectionPool)
        // 在请求进入连接池前同步检查路由键，避免切换代理状态或节点后复用旧的长连接。
        .addInterceptor { chain ->
            val currentKey = proxyController.status.value.toRouteKey()
            synchronized(evictLock) {
                if (lastRouteKey != currentKey) {
                    connectionPool.evictAll()
                    lastRouteKey = currentKey
                }
            }
            chain.proceed(chain.request())
        }
        .proxySelector(
            object : ProxySelector() {
                override fun select(uri: URI?): List<Proxy> {
                    val host = uri?.host?.lowercase().orEmpty()
                    if (ProxyBypass.shouldBypassProxy(host)) {
                        return listOf(Proxy.NO_PROXY)
                    }
                    return listOf(proxyController.activeJavaProxy() ?: Proxy.NO_PROXY)
                }

                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
                    // Handled at call site
                }
            },
        )
        .build()
}
