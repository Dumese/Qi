package com.dumese.qi.core.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.webkit.WebView
import androidx.core.graphics.scale
import androidx.core.view.drawToBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ThumbnailStore @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
) {
    private val thumbDir: File by lazy {
        File(appContext.cacheDir, "thumbnails").apply { mkdirs() }
    }

    // Incognito thumbnails live strictly in memory, never written to disk.
    private val incognitoCache = LruCache<String, Bitmap>(12)

    // Keep newly captured normal thumbnails readable until async disk write finishes.
    private val pendingWrites = ConcurrentHashMap<String, Bitmap>()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "qi-thumbnail-io").apply { isDaemon = true }
    }

    fun capture(tabId: String, isIncognito: Boolean, webView: WebView): Boolean {
        if (webView.width <= 0 || webView.height <= 0 || !webView.isLaidOut) return false
        return try {
            val full = webView.drawToBitmap()
            val targetWidth = THUMB_WIDTH_PX.coerceAtMost(full.width)
            val targetHeight = (full.height.toFloat() * targetWidth / full.width).toInt().coerceAtLeast(1)
            val scaled = full.scale(targetWidth, targetHeight)
            if (scaled !== full) full.recycle()

            if (isIncognito) {
                incognitoCache.put(tabId, scaled)
            } else {
                pendingWrites[tabId] = scaled
                ioExecutor.execute { persistToDisk(tabId, scaled) }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun persistToDisk(tabId: String, bitmap: Bitmap) {
        if (pendingWrites[tabId] !== bitmap) return
        val outFile = fileFor(tabId)
        val tmpFile = File(thumbDir, "$tabId.webp.tmp")
        val written = runCatching {
            FileOutputStream(tmpFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 75, fos)
            }
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
        }.isSuccess
        if (!written) {
            tmpFile.delete()
        }
        // Only clear once persisted, keeping the latest capture if overwritten mid-write.
        pendingWrites.remove(tabId, bitmap)
    }

    fun load(tabId: String, isIncognito: Boolean): Bitmap? {
        return if (isIncognito) {
            incognitoCache.get(tabId)
        } else {
            pendingWrites[tabId]?.let { return it }
            val file = fileFor(tabId)
            if (file.exists()) {
                BitmapFactory.decodeFile(file.absolutePath)
            } else {
                null
            }
        }
    }

    fun remove(tabId: String, isIncognito: Boolean) {
        if (isIncognito) {
            incognitoCache.remove(tabId)
        } else {
            pendingWrites.remove(tabId)
            ioExecutor.execute { fileFor(tabId).delete() }
        }
    }

    fun clearIncognito() {
        incognitoCache.evictAll()
    }

    fun clearAllNormal() {
        pendingWrites.clear()
        ioExecutor.execute { thumbDir.listFiles()?.forEach { it.delete() } }
    }

    private fun fileFor(tabId: String): File = File(thumbDir, "$tabId.webp")

    companion object {
        private const val THUMB_WIDTH_PX = 360
    }
}
