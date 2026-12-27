package com.dumese.qi.core.browser

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.dumese.qi.core.adblock.AdResourceType
import com.dumese.qi.core.common.url.UrlResolver
import java.io.ByteArrayInputStream
import java.net.URISyntaxException
import java.security.MessageDigest

class QiWebViewClient(
    private val isIncognito: Boolean = false,
    private val onStateUpdate: (WebView, (TabState) -> TabState) -> Unit,
    private val onPageStartedCallback: (url: String) -> Unit = {},
    private val onPageFinishedCallback: (url: String, title: String) -> Unit = { _, _ -> },
    private val onCleanMainFrameUrl: (url: String) -> String = { it },
    private val onInterceptMainFrameUrl: (WebView, String) -> Boolean = { _, _ -> false },
    private val onShouldBlockRequest: (url: String, pageUrl: String, type: AdResourceType) -> Boolean = { _, _, _ -> false },
    private val onObserveRequest: (url: String, mime: String, pageUrl: String, headers: Map<String, String>) -> Unit = { _, _, _, _ -> },
    private val onBlockedIncrement: () -> Unit = {},
    private val onBlockedRequest: (url: String) -> Unit = {},
    private val onShouldAllowSslError: (host: String, fingerprint: String) -> Boolean = { _, _ -> false },
    private val onCheckExternalAppAllowed: (host: String) -> Boolean = { false },
    private val onExternalAppRequest: (BrowserRequest.ExternalApp) -> Unit,
    private val onRenderProcessCrashed: () -> Unit,
) : WebViewClient() {

    @Volatile
    private var currentMainFrameUrl: String = ""
    @Volatile
    private var pendingNavigationCountReset: Boolean = false

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val uri = request.url ?: return false
        val url = uri.toString()
        val scheme = uri.scheme?.lowercase().orEmpty()

        if (request.isForMainFrame && UrlResolver.isBlockedMainFrameScheme(url)) {
            return true
        }

        if (scheme == "http" || scheme == "https") {
            if (request.isForMainFrame) {
                val cleaned = onCleanMainFrameUrl(url)
                if (cleaned != url) {
                    if (!onInterceptMainFrameUrl(view, cleaned)) {
                        view.loadUrl(cleaned)
                    }
                    return true
                }
                if (onInterceptMainFrameUrl(view, cleaned)) return true
            }
            return false
        }

        if (scheme == "about" || scheme == "data") {
            return false
        }

        val headers = request.requestHeaders.orEmpty()
        val referer = headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value.orEmpty()
        if (scheme == "intent") {
            return handleIntentScheme(view, url, request.isForMainFrame, referer)
        }

        return handleGenericExternalScheme(view, url, request.isForMainFrame, referer)
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        if (request.isForMainFrame) return null
        val url = request.url?.toString().orEmpty()
        if (url.isEmpty() || (!url.startsWith("http://") && !url.startsWith("https://"))) return null

        val headers = request.requestHeaders.orEmpty()
        val accept = headers["Accept"] ?: headers["accept"] ?: ""
        val type = inferAdResourceType(url, accept)
        val pageUrl = currentMainFrameUrl

        if (pendingNavigationCountReset) {
            pendingNavigationCountReset = false
            onStateUpdate(view) { state -> state.copy(blockedCount = 0) }
        }

        if (onShouldBlockRequest(url, pageUrl, type)) {
            onBlockedIncrement()
            onBlockedRequest(url)
            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        }

        // Do not pass the first token of the Accept negotiation header (e.g. "image/avif")
        // as the resource MIME type; let ResourceClassifier and HTTP probing determine it.
        onObserveRequest(url, "", pageUrl, headers)
        return null
    }

    private fun inferAdResourceType(url: String, accept: String): AdResourceType {
        val lower = url.substringBefore('?').lowercase()
        return when {
            lower.endsWith(".js") || accept.contains("javascript") -> AdResourceType.Script
            lower.endsWith(".css") || accept.contains("text/css") -> AdResourceType.Stylesheet
            lower.endsWith(".woff2") || lower.endsWith(".woff") || lower.endsWith(".ttf") -> AdResourceType.Font
            lower.endsWith(".mp4") || lower.endsWith(".m3u8") || lower.endsWith(".mp3") || accept.contains("video/") || accept.contains("audio/") -> AdResourceType.Media
            lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".gif") || accept.contains("image/") -> AdResourceType.Image
            else -> AdResourceType.Other
        }
    }

    private fun handleIntentScheme(
        view: WebView,
        url: String,
        isMainFrame: Boolean,
        referer: String,
    ): Boolean {
        val intent = try {
            Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                component = null
                selector = null
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } catch (_: URISyntaxException) {
            return true
        }

        val pm = view.context.packageManager
        val resolveInfo = resolveActivityCompat(pm, intent)
        if (resolveInfo != null) {
            val host = resolveRequesterHost(isMainFrame, referer, url)
            if (isMainFrame && host.isNotEmpty() && onCheckExternalAppAllowed(host)) {
                runCatching { view.context.startActivity(intent) }
            } else {
                val label = resolveInfo.loadLabel(pm).toString().ifBlank { intent.scheme.orEmpty() }
                onExternalAppRequest(
                    BrowserRequest.ExternalApp(
                        url = url,
                        intent = intent,
                        appLabel = label,
                        host = host,
                        allowRemember = isMainFrame && !isIncognito,
                        isIncognito = isIncognito,
                    ),
                )
            }
            return true
        }

        val fallbackUrl = intent.getStringExtra("browser_fallback_url")
        if (!fallbackUrl.isNullOrBlank() && UrlResolver.isHttpOrHttpsUrl(fallbackUrl)) {
            view.loadUrl(fallbackUrl)
        }
        return true
    }

    private fun handleGenericExternalScheme(
        view: WebView,
        url: String,
        isMainFrame: Boolean,
        referer: String,
    ): Boolean {
        val intent = try {
            Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                component = null
                selector = null
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } catch (_: URISyntaxException) {
            return true
        }

        val pm = view.context.packageManager
        val resolveInfo = resolveActivityCompat(pm, intent)
        if (resolveInfo != null) {
            val host = resolveRequesterHost(isMainFrame, referer, url)
            if (isMainFrame && host.isNotEmpty() && onCheckExternalAppAllowed(host)) {
                runCatching { view.context.startActivity(intent) }
            } else {
                val label = resolveInfo.loadLabel(pm).toString().ifBlank { intent.scheme.orEmpty() }
                onExternalAppRequest(
                    BrowserRequest.ExternalApp(
                        url = url,
                        intent = intent,
                        appLabel = label,
                        host = host,
                        allowRemember = isMainFrame && !isIncognito,
                        isIncognito = isIncognito,
                    ),
                )
            }
        }
        return true
    }

    private fun resolveRequesterHost(
        isMainFrame: Boolean,
        referer: String,
        targetUrl: String,
    ): String {
        if (isMainFrame) return UrlResolver.extractHost(currentMainFrameUrl)
        val refererHost = UrlResolver.extractHost(referer)
        if (refererHost.isNotBlank() && refererHost != referer) return refererHost
        return UrlResolver.extractHost(targetUrl)
    }

    private fun resolveActivityCompat(pm: PackageManager, intent: Intent) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        val safeUrl = url.orEmpty()
        currentMainFrameUrl = safeUrl
        onPageStartedCallback(safeUrl)
        onStateUpdate(view) { state ->
            state.copy(
                url = safeUrl,
                isLoading = true,
                progress = 10,
                canGoBack = view.canGoBack(),
                canGoForward = view.canGoForward(),
                securityState = securityStateFor(safeUrl),
                sslErrorUrl = null,
                sslErrorMessage = null,
                sslErrorFingerprint = null,
                loadErrorUrl = null,
                loadErrorMessage = null,
                isCrashed = false,
            )
        }
        pendingNavigationCountReset = true
    }

    override fun onPageFinished(view: WebView, url: String?) {
        val safeUrl = url ?: view.url.orEmpty()
        val safeTitle = view.title.orEmpty()
        onStateUpdate(view) { state ->
            state.copy(
                url = safeUrl,
                title = safeTitle,
                isLoading = false,
                progress = 100,
                canGoBack = view.canGoBack(),
                canGoForward = view.canGoForward(),
                securityState = if (state.sslErrorUrl != null) SecurityState.Error else securityStateFor(safeUrl),
            )
        }
        if (pendingNavigationCountReset) {
            pendingNavigationCountReset = false
            onStateUpdate(view) { state -> state.copy(blockedCount = 0) }
        }
        onPageFinishedCallback(safeUrl, safeTitle)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
        onStateUpdate(view) { state ->
            state.copy(
                url = url ?: state.url,
                canGoBack = view.canGoBack(),
                canGoForward = view.canGoForward(),
            )
        }
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (!request.isForMainFrame) return
        val failingUrl = request.url?.toString().orEmpty()
        if (failingUrl.isBlank() || failingUrl.startsWith("chrome-error://", ignoreCase = true)) return
        val description = error.description?.toString().orEmpty()
        if (description.contains("ERR_ABORTED", ignoreCase = true)) return
        onStateUpdate(view) { state ->
            state.copy(
                isLoading = false,
                progress = 0,
                loadErrorUrl = failingUrl,
                loadErrorMessage = description,
            )
        }
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        val failingUrl = error.url.orEmpty()
        val host = UrlResolver.extractHost(failingUrl).lowercase()
        val fingerprint = computeSslFingerprint(error)
        if (host.isNotEmpty() && onShouldAllowSslError(host, fingerprint)) {
            handler.proceed()
            return
        }
        // 默认安全策略：取消加载并展示错误页，仅在用户手动确认当前证书指纹后临时放行
        handler.cancel()
        onStateUpdate(view) { state ->
            state.copy(
                isLoading = false,
                progress = 0,
                securityState = SecurityState.Error,
                sslErrorUrl = failingUrl,
                sslErrorMessage = sslErrorReason(error.primaryError),
                sslErrorFingerprint = fingerprint,
            )
        }
    }

    private fun computeSslFingerprint(error: SslError): String {
        val encoded = runCatching { error.certificate?.x509Certificate?.encoded }.getOrNull()
        val bytes = encoded ?: error.certificate?.toString().orEmpty().encodeToByteArray()
        return runCatching {
            MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }
        }.getOrDefault(error.primaryError.toString())
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onRenderProcessCrashed()
        return true
    }

    private fun securityStateFor(url: String): SecurityState = when {
        url.startsWith("https://", ignoreCase = true) -> SecurityState.Secure
        url.startsWith("http://", ignoreCase = true) -> SecurityState.Insecure
        else -> SecurityState.None
    }

    private fun sslErrorReason(primaryError: Int): String = when (primaryError) {
        SslError.SSL_NOTYETVALID -> "Certificate is not yet valid"
        SslError.SSL_EXPIRED -> "Certificate has expired"
        SslError.SSL_IDMISMATCH -> "Hostname mismatch"
        SslError.SSL_UNTRUSTED -> "Certificate authority is not trusted"
        SslError.SSL_DATE_INVALID -> "Certificate date is invalid"
        else -> "Invalid SSL certificate"
    }
}
