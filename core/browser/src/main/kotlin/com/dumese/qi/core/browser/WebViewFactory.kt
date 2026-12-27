package com.dumese.qi.core.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.core.model.ThemeMode
import com.dumese.qi.core.model.WebDarkMode
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WebViewFactory @Inject constructor() {

    val supportsMultiProfile: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        context: Context,
        isIncognito: Boolean,
        settingsSnapshot: UserSettings = UserSettings(),
        isDesktopMode: Boolean = false,
        siteForceDark: Boolean? = null,
        incognitoBlockThirdPartyCookies: Boolean = true,
        webViewClient: QiWebViewClient,
        webChromeClient: QiWebChromeClient,
        onDownload: (url: String, userAgent: String, contentDisposition: String, mimeType: String, contentLength: Long) -> Unit,
    ): WebView {
        val appIsDark = resolveAppIsDark(context, settingsSnapshot.themeMode)
        val webDarkeningActive = siteForceDark ?: when (settingsSnapshot.webDarkMode) {
            WebDarkMode.Off -> false
            WebDarkMode.ForceDark -> true
            WebDarkMode.FollowApp -> appIsDark
        }
        val webViewContext = if (webDarkeningActive) {
            val configuration = Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    Configuration.UI_MODE_NIGHT_YES
            }
            ContextThemeWrapper(context.createConfigurationContext(configuration), R.style.Theme_Qi_WebViewDark)
        } else {
            context
        }

        return WebView(webViewContext).apply {
            val webViewInstance = this

            // Multi-Profile MUST be set before any URL loading or Cookie/Settings access
            val incognitoProfile = if (isIncognito &&
                WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
            ) {
                val profile = ProfileStore.getInstance().getOrCreateProfile(INCOGNITO_PROFILE_NAME)
                WebViewCompat.setProfile(webViewInstance, profile.name)
                profile
            } else {
                null
            }

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(true)
                mediaPlaybackRequiresUserGesture = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                loadWithOverviewMode = true
                useWideViewPort = true
                textZoom = settingsSnapshot.textZoom.coerceIn(MIN_TEXT_ZOOM, MAX_TEXT_ZOOM)
                if (isIncognito && incognitoProfile == null) {
                    // Fallback when multi-profile is unavailable
                    cacheMode = WebSettings.LOAD_NO_CACHE
                }
            }

            isFocusable = true
            isFocusableInTouchMode = true
            overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS

            applySafeBrowsing(webViewInstance, settingsSnapshot.safeBrowsing)
            applyThirdPartyCookies(
                webView = webViewInstance,
                isIncognito = isIncognito,
                block = if (isIncognito) {
                    incognitoBlockThirdPartyCookies
                } else {
                    settingsSnapshot.blockThirdPartyCookies
                },
            )
            applyWebDarkMode(
                webView = webViewInstance,
                webDarkMode = settingsSnapshot.webDarkMode,
                siteForceDark = siteForceDark,
                appIsDark = appIsDark,
            )
            if (isDesktopMode) {
                applyDesktopMode(webViewInstance, enabled = true, context = context)
            }

            this.webViewClient = webViewClient
            this.webChromeClient = webChromeClient
            setDownloadListener(onDownload)
        }
    }

    fun applyTextZoom(webView: WebView, percent: Int) {
        val clamped = percent.coerceIn(MIN_TEXT_ZOOM, MAX_TEXT_ZOOM)
        if (webView.settings.textZoom != clamped) {
            webView.settings.textZoom = clamped
        }
    }

    fun applySafeBrowsing(webView: WebView, enabled: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            runCatching {
                WebSettingsCompat.setSafeBrowsingEnabled(webView.settings, enabled)
            }
        }
    }

    fun applyThirdPartyCookies(webView: WebView, isIncognito: Boolean, block: Boolean) {
        runCatching {
            val cm = when {
                isIncognito && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) -> {
                    ProfileStore.getInstance().getProfile(INCOGNITO_PROFILE_NAME)?.cookieManager
                        ?: return
                }
                isIncognito -> return
                else -> CookieManager.getInstance()
            }
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(webView, !block)
        }
    }

    fun applyWebDarkMode(
        webView: WebView,
        webDarkMode: WebDarkMode,
        siteForceDark: Boolean?,
        appIsDark: Boolean,
    ) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) return
        val allowed = when {
            siteForceDark != null -> siteForceDark
            webDarkMode == WebDarkMode.Off -> false
            webDarkMode == WebDarkMode.ForceDark -> true
            else -> appIsDark
        }
        runCatching {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, allowed)
        }
    }

    fun resolveAppIsDark(context: Context, themeMode: ThemeMode): Boolean = when (themeMode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System ->
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
    }

    fun applyDesktopMode(webView: WebView, enabled: Boolean, context: Context) {
        val defaultUa = WebSettings.getDefaultUserAgent(context)
        webView.settings.userAgentString = if (enabled) {
            defaultUa
                .replace(Regex("\\(Linux; Android [^)]+\\)"), "(X11; Linux x86_64)")
                .replace("Mobile ", "")
        } else {
            defaultUa
        }
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true

        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            runCatching {
                val metadata = if (enabled) {
                    UserAgentMetadata.Builder()
                        .setMobile(false)
                        .setPlatform("Linux")
                        .build()
                } else {
                    UserAgentMetadata.Builder()
                        .setMobile(true)
                        .setPlatform("Android")
                        .build()
                }
                WebSettingsCompat.setUserAgentMetadata(webView.settings, metadata)
            }
        }
    }

    fun deleteIncognitoProfile(): Boolean {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return false
        return runCatching {
            ProfileStore.getInstance().deleteProfile(INCOGNITO_PROFILE_NAME)
        }.getOrDefault(false)
    }

    companion object {
        const val INCOGNITO_PROFILE_NAME = "incognito"
        const val MIN_TEXT_ZOOM = 50
        const val MAX_TEXT_ZOOM = 200
    }
}
