package com.dumese.qi.core.network.di

import com.dumese.qi.core.proxy.ProxyController
import com.dumese.qi.core.common.url.ProxyBypass
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun providesOkHttpClient(
        proxyController: ProxyController,
    ): OkHttpClient = OkHttpClient.Builder()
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
