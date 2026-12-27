package com.dumese.qi.feature.browser

import com.dumese.qi.core.model.SearchEngine
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume

/**
 * 搜索引擎实时在线联想客户端，支持 Google / Bing / DuckDuckGo / 百度。
 * 仅在普通浏览模式且用户启用联想开关时调用。
 */
internal object SearchSuggestClient {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(
        okHttpClient: OkHttpClient,
        engine: SearchEngine,
        query: String,
        limit: Int = 5,
    ): List<String> {
        val trimmed = query.trim()
        if (trimmed.length < 2 || trimmed.contains("://")) return emptyList()
        val url = buildSuggestUrl(engine, trimmed) ?: return emptyList()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/plain, */*")
            .build()
        return suspendCancellableCoroutine { continuation ->
            val call = okHttpClient.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resume(emptyList())
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val suggestions = runCatching {
                            response.use { resp ->
                                if (!resp.isSuccessful) return@use emptyList()
                                parseSuggestions(engine, resp.body.string(), trimmed, limit)
                            }
                        }.getOrDefault(emptyList())
                        if (continuation.isActive) continuation.resume(suggestions)
                    }
                },
            )
        }
    }

    internal fun buildSuggestUrl(engine: SearchEngine, query: String): String? {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val lowerTemplate = engine.template.lowercase()
        return when {
            engine.id == SearchEngine.Google.id || "google.com" in lowerTemplate ->
                "https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded"
            engine.id == SearchEngine.Bing.id || "bing.com" in lowerTemplate ->
                "https://api.bing.com/osjson.aspx?query=$encoded"
            engine.id == SearchEngine.DuckDuckGo.id || "duckduckgo.com" in lowerTemplate ->
                "https://duckduckgo.com/ac/?q=$encoded&type=list"
            engine.id == SearchEngine.Baidu.id || "baidu.com" in lowerTemplate ->
                "https://suggestion.baidu.com/su?wd=$encoded&action=opensearch"
            else -> null
        }
    }

    internal fun parseSuggestions(
        engine: SearchEngine,
        rawBody: String,
        originalQuery: String,
        limit: Int = 5,
    ): List<String> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return emptyList()
        val root = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() ?: return emptyList()
        val candidates = when (root) {
            is JsonArray -> {
                // OpenSearch 标准格式：["query", ["s1", "s2", ...]]
                val second = root.getOrNull(1)
                if (second is JsonArray) {
                    second.mapNotNull { it.jsonPrimitive.contentOrNull }
                } else {
                    // DuckDuckGo 对象数组兜底：[{"phrase": "..."}]
                    root.mapNotNull { el ->
                        (el as? JsonObject)?.get("phrase")?.jsonPrimitive?.contentOrNull
                    }
                }
            }
            else -> emptyList()
        }
        return candidates
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(originalQuery, ignoreCase = true) }
            .distinct()
            .take(limit)
    }
}
