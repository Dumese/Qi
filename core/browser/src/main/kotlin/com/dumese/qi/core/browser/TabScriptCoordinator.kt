package com.dumese.qi.core.browser

import android.webkit.WebView
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.common.url.ProxyBypass
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.location.LocationSpoofer
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.UserSettings

/** 管理各标签页的 DocumentStart 注入脚本句柄与 WebView 全局代理覆盖。 */
internal class TabScriptCoordinator(
    private val adBlockEngine: AdBlockEngine,
    private val locationSpoofer: LocationSpoofer,
    private val runtimeConfig: BrowserRuntimeConfigProvider,
) {
    private val locationScriptHandlers = mutableMapOf<String, ScriptHandler>()
    private val webrtcScriptHandlers = mutableMapOf<String, ScriptHandler>()
    private val cosmeticScriptHandlers = mutableMapOf<String, ScriptHandler>()

    fun applyWebViewProxyOverride(state: ProxyBridgeState) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val controller = ProxyController.getInstance()
        val port = state.activePort
        val shouldProxy = state.runtimeState == ProxyRuntimeState.Running &&
            state.mode != ProxyMode.Direct
        runCatching {
            if (shouldProxy && port != null) {
                val config = ProxyConfig.Builder()
                    .addProxyRule("socks://127.0.0.1:$port")
                    .apply {
                        ProxyBypass.webViewBypassRules().forEach(::addBypassRule)
                    }
                    .build()
                controller.setProxyOverride(config, { it.run() }, {})
            } else {
                controller.clearProxyOverride({ it.run() }, {})
            }
        }
    }

    fun applyWebRtcScript(
        tabId: String,
        webView: WebView,
        settings: UserSettings,
        proxyState: ProxyBridgeState,
    ) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        webrtcScriptHandlers.remove(tabId)?.remove()
        val shouldProtect = settings.webRtcLeakProtection &&
            proxyState.runtimeState == ProxyRuntimeState.Running &&
            proxyState.mode != ProxyMode.Direct
        if (shouldProtect) {
            runCatching {
                val handler = WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    runtimeConfig.webRtcAntiLeakJs,
                    setOf("*"),
                )
                webrtcScriptHandlers[tabId] = handler
            }
        }
    }

    fun applyLocationScript(tabId: String, webView: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        locationScriptHandlers.remove(tabId)?.remove()
        val script = locationSpoofer.currentScript() ?: return
        runCatching {
            val handler = WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*"))
            locationScriptHandlers[tabId] = handler
        }
    }

    fun applyCosmeticScriptForUrl(
        tabId: String,
        webView: WebView,
        url: String,
        isIncognito: Boolean = false,
    ) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        cosmeticScriptHandlers.remove(tabId)?.remove()
        val css = adBlockEngine.getCosmeticCss(url, isIncognito = isIncognito)
        if (css.isBlank()) return
        val escaped = css.replace("\\", "\\\\").replace("'", "\\'")
        val js = "(function(){function inject(){if(document.getElementById('__qi_ab_css'))return;var s=document.createElement('style');s.id='__qi_ab_css';s.textContent='$escaped';(document.head||document.documentElement).appendChild(s);}if(document.head||document.documentElement){inject();}else{document.addEventListener('DOMContentLoaded',inject);}})();"
        runCatching {
            val host = UrlResolver.extractHost(url)
            val rules = if (host.isNotBlank() && !host.contains('/')) {
                setOf("https://$host", "http://$host")
            } else {
                emptySet()
            }
            if (rules.isEmpty()) return
            val handler = WebViewCompat.addDocumentStartJavaScript(webView, js, rules)
            cosmeticScriptHandlers[tabId] = handler
        }
    }

    fun clearTabHandlers(tabId: String) {
        locationScriptHandlers.remove(tabId)?.remove()
        webrtcScriptHandlers.remove(tabId)?.remove()
        cosmeticScriptHandlers.remove(tabId)?.remove()
    }
}
