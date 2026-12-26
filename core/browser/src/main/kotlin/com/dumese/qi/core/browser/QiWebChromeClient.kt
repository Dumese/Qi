package com.dumese.qi.core.browser

import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

class QiWebChromeClient(
    private val onProgressUpdate: (WebView, Int) -> Unit,
    private val onTitleUpdate: (WebView, String) -> Unit,
    private val onIconReceived: (WebView, Bitmap) -> Unit = { _, _ -> },
    private val onNewWindowUrl: (String) -> Unit,
    private val onShowCustomViewCallback: (CustomViewState) -> Unit,
    private val onHideCustomViewCallback: () -> Unit,
    private val onFileChooserRequest: (BrowserRequest.FileChooser) -> Unit,
    private val onPermissionRequested: (BrowserRequest.WebPermission) -> Unit,
    private val onGeolocationRequested: (BrowserRequest.Geolocation) -> Unit,
) : WebChromeClient() {

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        onProgressUpdate(view, newProgress)
    }

    override fun onReceivedTitle(view: WebView, title: String?) {
        onTitleUpdate(view, title.orEmpty())
    }

    override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
        if (icon != null) {
            onIconReceived(view, icon)
        }
    }

    override fun onCreateWindow(
        view: WebView,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?,
    ): Boolean {
        if (!isUserGesture || resultMsg == null) return false
        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
        // Route user-initiated new window requests into a new tab (with same incognito profile).
        val tempWebView = WebView(view.context).apply {
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    childView: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    val targetUrl = request.url?.toString()
                    if (!targetUrl.isNullOrBlank()) {
                        onNewWindowUrl(targetUrl)
                    }
                    childView.post { childView.destroy() }
                    return true
                }

                override fun onRenderProcessGone(
                    childView: WebView,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    childView.destroy()
                    return true
                }
            }
        }
        transport.webView = tempWebView
        resultMsg.sendToTarget()
        return true
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (view != null) {
            onShowCustomViewCallback(CustomViewState(view, callback))
        } else {
            super.onShowCustomView(view, callback)
        }
    }

    override fun onHideCustomView() {
        onHideCustomViewCallback()
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?,
    ): Boolean {
        if (filePathCallback == null || fileChooserParams == null) return false
        onFileChooserRequest(BrowserRequest.FileChooser(filePathCallback, fileChooserParams))
        return true
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        if (request == null) return
        val resources = request.resources?.toList().orEmpty()
        val origin = request.origin?.toString().orEmpty()
        if (resources.isEmpty()) {
            request.deny()
            return
        }
        onPermissionRequested(BrowserRequest.WebPermission(origin, resources, request))
    }

    override fun onGeolocationPermissionsShowPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?,
    ) {
        if (origin.isNullOrBlank() || callback == null) {
            callback?.invoke(origin, false, false)
            return
        }
        onGeolocationRequested(BrowserRequest.Geolocation(origin, callback))
    }
}
