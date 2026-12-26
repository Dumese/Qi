package com.dumese.qi.core.browser

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Parcel
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebViewFeature
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.adblock.AdResourceType
import java.io.ByteArrayInputStream

internal fun installServiceWorkerInterceptor(
    adBlockEngine: AdBlockEngine,
) {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE) ||
        !WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)
    ) {
        return
    }
    runCatching {
        val controller = ServiceWorkerControllerCompat.getInstance()
        controller.setServiceWorkerClient(
            object : ServiceWorkerClientCompat() {
                override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url?.toString().orEmpty()
                    if (url.isEmpty() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
                        return null
                    }
                    val headers = request.requestHeaders.orEmpty()
                    val pageUrl = headers.entries
                        .firstOrNull { it.key.equals("Origin", ignoreCase = true) }
                        ?.value
                        .orEmpty()
                        .ifBlank {
                            headers.entries
                                .firstOrNull { it.key.equals("Referer", ignoreCase = true) }
                                ?.value
                                .orEmpty()
                        }
                    // Service-worker requests cannot be reliably mapped to a specific tab, so avoid
                    // attributing them to the active tab's sniffer list or block counter.
                    if (adBlockEngine.shouldBlock(url, pageUrl, AdResourceType.Other)) {
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return null
                }
            },
        )
    }
}

internal fun attachLongPressListener(
    webView: WebView,
    isIncognito: Boolean,
    onLongPress: (BrowserRequest.LongPress) -> Unit,
) {
    webView.setOnLongClickListener { view ->
        val wv = view as? WebView ?: return@setOnLongClickListener false
        val result = wv.hitTestResult
        when (result.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                val url = result.extra.orEmpty()
                if (url.isNotBlank()) {
                    onLongPress(
                        BrowserRequest.LongPress(
                            type = LongPressTargetType.Link,
                            url = url,
                            isIncognito = isIncognito,
                        ),
                    )
                    true
                } else false
            }
            WebView.HitTestResult.IMAGE_TYPE -> {
                val imgUrl = result.extra.orEmpty()
                if (imgUrl.isNotBlank()) {
                    onLongPress(
                        BrowserRequest.LongPress(
                            type = LongPressTargetType.Image,
                            url = imgUrl,
                            imageUrl = imgUrl,
                            isIncognito = isIncognito,
                        ),
                    )
                    true
                } else false
            }
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                val imgUrl = result.extra.orEmpty()
                val handler = Handler(Looper.getMainLooper()) { message ->
                    val href = message.data?.getString("url").orEmpty().ifBlank { imgUrl }
                    if (imgUrl.isNotBlank() || href.isNotBlank()) {
                        onLongPress(
                            BrowserRequest.LongPress(
                                type = LongPressTargetType.ImageLink,
                                url = href,
                                imageUrl = imgUrl,
                                isIncognito = isIncognito,
                            ),
                        )
                    }
                    true
                }
                val msg = Message.obtain(handler)
                wv.requestFocusNodeHref(msg)
                true
            }
            else -> false
        }
    }
}

internal fun captureWebViewBundle(webView: WebView): ByteArray? {
    return try {
        val bundle = Bundle()
        webView.saveState(bundle) ?: return null
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(bundle)
            parcel.marshall()
        } finally {
            parcel.recycle()
        }
    } catch (_: Throwable) {
        null
    }
}

internal fun unmarshallWebViewBundle(bytes: ByteArray, classLoader: ClassLoader?): Bundle? {
    return try {
        val parcel = Parcel.obtain()
        try {
            parcel.unmarshall(bytes, 0, bytes.size)
            parcel.setDataPosition(0)
            parcel.readBundle(classLoader)
        } finally {
            parcel.recycle()
        }
    } catch (_: Throwable) {
        null
    }
}

internal fun samplePageThemeColor(
    webView: WebView,
    onColorSampled: (Int?) -> Unit,
) {
    webView.evaluateJavascript(THEME_COLOR_JS) { raw ->
        val cleaned = raw?.trim()?.trim('"')?.takeIf { it.isNotBlank() && it != "null" }
        onColorSampled(cleaned?.let(::parseCssColorToArgb))
    }
}

internal fun parseCssColorToArgb(css: String): Int? {
    val s = css.trim().lowercase()
    if (s.isEmpty() || s == "transparent") return null
    if (s.startsWith("#")) {
        val hex = s.removePrefix("#")
        val expanded = when (hex.length) {
            3 -> "${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
            6 -> hex
            8 -> hex.take(6)
            else -> return null
        }
        val rgb = expanded.toIntOrNull(16) ?: return null
        return (0xFF000000.toInt() or rgb)
    }
    val match = RGB_COLOR_REGEX.matchEntire(s) ?: return null
    val r = match.groupValues[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
    val g = match.groupValues[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
    val b = match.groupValues[3].toIntOrNull()?.coerceIn(0, 255) ?: return null
    val aStr = match.groupValues[4]
    val a = if (aStr.isBlank()) 1f else (aStr.toFloatOrNull() ?: 1f)
    if (a < 0.85f) return null
    return Color.rgb(r, g, b)
}

internal fun securityStateForUrl(url: String): SecurityState = when {
    url.startsWith("https://", ignoreCase = true) -> SecurityState.Secure
    url.startsWith("http://", ignoreCase = true) -> SecurityState.Insecure
    else -> SecurityState.None
}

private val RGB_COLOR_REGEX = Regex(
    "^rgba?\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)(?:\\s*,\\s*([0-9.]+))?\\s*\\)$",
)

private const val THEME_COLOR_JS = """
    (function() {
        var isDark = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
        var metas = document.querySelectorAll('meta[name="theme-color" i]');
        var fallback = null;
        for (var i = 0; i < metas.length; i++) {
            var content = (metas[i].getAttribute('content') || '').trim();
            if (!content) continue;
            var media = (metas[i].getAttribute('media') || '').trim();
            if (media) {
                if (window.matchMedia && window.matchMedia(media).matches) return content;
            } else if (!fallback) {
                fallback = content;
            }
        }
        if (fallback) return fallback;
        var bodyBg = document.body ? getComputedStyle(document.body).backgroundColor : '';
        if (bodyBg && bodyBg !== 'transparent' && bodyBg.indexOf('rgba(0, 0, 0, 0)') === -1) return bodyBg;
        var docBg = document.documentElement ? getComputedStyle(document.documentElement).backgroundColor : '';
        if (docBg && docBg !== 'transparent' && docBg.indexOf('rgba(0, 0, 0, 0)') === -1) return docBg;
        return isDark ? '#1c1b1f' : '#ffffff';
    })();
"""
