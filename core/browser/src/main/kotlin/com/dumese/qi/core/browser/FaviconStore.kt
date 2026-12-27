package com.dumese.qi.core.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.core.graphics.scale
import com.dumese.qi.core.common.url.UrlResolver
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 按主机名缓存网页 Favicon，普通模式落盘为 WebP，无痕模式仅存内存并在会话结束时清空。
 */
@Singleton
class FaviconStore @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
) {
    private val faviconDir: File by lazy {
        File(appContext.cacheDir, "favicons").apply { mkdirs() }
    }

    private val normalCache = LruCache<String, Bitmap>(MAX_NORMAL_ENTRIES)
    private val incognitoCache = LruCache<String, Bitmap>(MAX_INCOGNITO_ENTRIES)
    private val missingHosts = ConcurrentHashMap.newKeySet<String>()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "qi-favicon-io").apply { isDaemon = true }
    }

    /** 保存页面返回的 Favicon，返回是否产生更新。 */
    fun save(url: String, isIncognito: Boolean, icon: Bitmap): Boolean {
        val host = normalizeHost(url) ?: return false
        if (icon.width <= 0 || icon.height <= 0 || icon.isRecycled) return false
        val target = resizeIcon(icon) ?: return false
        if (isIncognito) {
            incognitoCache.put(host, target)
            return true
        }
        missingHosts.remove(host)
        normalCache.put(host, target)
        ioExecutor.execute { persistToDisk(host, target) }
        return true
    }

    /** 读取主机名对应的 Favicon，未命中时返回 null。 */
    fun load(url: String, isIncognito: Boolean): Bitmap? {
        val host = normalizeHost(url) ?: return null
        if (isIncognito) {
            return incognitoCache.get(host)
        }
        normalCache.get(host)?.let { return it }
        if (host in missingHosts) return null
        val file = fileFor(host)
        if (!file.exists()) {
            missingHosts.add(host)
            return null
        }
        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        if (decoded != null) {
            normalCache.put(host, decoded)
        } else {
            missingHosts.add(host)
        }
        return decoded
    }

    fun clearIncognito() {
        incognitoCache.evictAll()
    }

    private fun resizeIcon(icon: Bitmap): Bitmap? {
        return try {
            val maxEdge = maxOf(icon.width, icon.height)
            if (maxEdge <= MAX_ICON_PX) {
                icon.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                val scale = MAX_ICON_PX.toFloat() / maxEdge.toFloat()
                val w = (icon.width * scale).toInt().coerceAtLeast(1)
                val h = (icon.height * scale).toInt().coerceAtLeast(1)
                icon.scale(w, h)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun persistToDisk(host: String, bitmap: Bitmap) {
        val outFile = fileFor(host)
        val tmpFile = File(faviconDir, "${outFile.name}.tmp")
        val ok = runCatching {
            FileOutputStream(tmpFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, fos)
            }
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
        }.isSuccess
        if (!ok) tmpFile.delete()
    }

    private fun normalizeHost(url: String): String? {
        val host = UrlResolver.extractHost(url).trim().lowercase()
        if (host.isEmpty() || host.contains("://") || host.contains("/")) return null
        return host
    }

    private fun fileFor(host: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(host.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(24)
        return File(faviconDir, "$digest.webp")
    }

    companion object {
        private const val MAX_ICON_PX = 96
        private const val MAX_NORMAL_ENTRIES = 120
        private const val MAX_INCOGNITO_ENTRIES = 32
    }
}
