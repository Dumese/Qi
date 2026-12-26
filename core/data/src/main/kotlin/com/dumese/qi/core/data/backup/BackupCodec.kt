package com.dumese.qi.core.data.backup

import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.Bookmark
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.util.Locale
import java.time.DateTimeException
import java.time.ZoneId

/** Transport abstraction so M8 uses local SAF files and future WebDAV can plug in seamlessly. */
interface BackupTransport {
    suspend fun writeText(content: String)
    suspend fun readText(): String
}

data class BookmarkTreeNode(
    val title: String,
    val url: String = "",
    val isFolder: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val children: List<BookmarkTreeNode> = emptyList(),
)

object NetscapeBookmarkCodec {
    private val TOKEN_REGEX = Regex(
        "<(H3)[^>]*>(.*?)</H3>|<(A)[^>]+HREF=\"([^\"]+)\"[^>]*>(.*?)</A>|(<DL\\b[^>]*>)|(</DL>)",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    fun export(bookmarks: List<Bookmark>): String = buildString {
        appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        appendLine("<TITLE>Bookmarks</TITLE>")
        appendLine("<H1>Bookmarks</H1>")
        appendLine("<DL><p>")
        val byParent = bookmarks.groupBy { it.parentId }
        val knownFolderIds = bookmarks.filter { it.isFolder }.map { it.id }.toSet()

        fun writeNode(bm: Bookmark, indent: String) {
            if (bm.isFolder) {
                val addDate = bm.createdAt / 1000L
                appendLine("$indent<DT><H3 ADD_DATE=\"$addDate\">${escapeHtml(bm.title)}</H3>")
                appendLine("$indent<DL><p>")
                byParent[bm.id].orEmpty()
                    .sortedWith(compareByDescending<Bookmark> { it.isFolder }.thenBy { it.position })
                    .forEach { child -> writeNode(child, "$indent    ") }
                appendLine("$indent</DL><p>")
            } else if (bm.url.isNotBlank()) {
                val escapedUrl = escapeHtml(bm.url)
                val escapedTitle = escapeHtml(bm.title.ifBlank { bm.url })
                val addDate = bm.createdAt / 1000L
                appendLine("$indent<DT><A HREF=\"$escapedUrl\" ADD_DATE=\"$addDate\">$escapedTitle</A>")
            }
        }

        // 根节点及 parentId 失效的孤儿条目一并导出到顶层，避免数据丢失
        val rootItems = bookmarks.filter { it.parentId == null || it.parentId !in knownFolderIds }
            .sortedWith(compareByDescending<Bookmark> { it.isFolder }.thenBy { it.position })
        rootItems.forEach { writeNode(it, "    ") }
        appendLine("</DL><p>")
    }

    fun importTree(html: String): List<BookmarkTreeNode> {
        val rootChildren = mutableListOf<BookmarkTreeNode>()
        data class FolderFrame(val title: String, val children: MutableList<BookmarkTreeNode>)
        val stack = ArrayDeque<FolderFrame>()
        var pendingFolderTitle: String? = null

        for (match in TOKEN_REGEX.findAll(html)) {
            when {
                match.groupValues[1].isNotEmpty() -> {
                    pendingFolderTitle = unescapeHtml(stripTags(match.groupValues[2])).trim()
                }
                match.groupValues[3].isNotEmpty() -> {
                    val url = unescapeHtml(match.groupValues[4]).trim()
                    if (url.startsWith("http://", ignoreCase = true) ||
                        url.startsWith("https://", ignoreCase = true)
                    ) {
                        val title = unescapeHtml(stripTags(match.groupValues[5])).trim().ifBlank { url }
                        val node = BookmarkTreeNode(title = title, url = url, isFolder = false)
                        val target = stack.lastOrNull()?.children ?: rootChildren
                        target.add(node)
                    }
                    pendingFolderTitle = null
                }
                match.groupValues[6].isNotEmpty() -> {
                    val title = pendingFolderTitle
                    if (title != null) {
                        stack.addLast(FolderFrame(title = title.ifBlank { "Folder" }, children = mutableListOf()))
                        pendingFolderTitle = null
                    }
                }
                match.groupValues[7].isNotEmpty() -> {
                    if (stack.isNotEmpty()) {
                        val finished = stack.removeLast()
                        val folderNode = BookmarkTreeNode(
                            title = finished.title,
                            isFolder = true,
                            children = finished.children,
                        )
                        val parent = stack.lastOrNull()?.children ?: rootChildren
                        parent.add(folderNode)
                    }
                    pendingFolderTitle = null
                }
            }
        }
        while (stack.isNotEmpty()) {
            val finished = stack.removeLast()
            val folderNode = BookmarkTreeNode(title = finished.title, isFolder = true, children = finished.children)
            val parent = stack.lastOrNull()?.children ?: rootChildren
            parent.add(folderNode)
        }
        return rootChildren
    }

    fun import(html: String): List<Bookmark> {
        val flat = mutableListOf<Bookmark>()
        fun flatten(nodes: List<BookmarkTreeNode>) {
            nodes.forEach { n ->
                if (n.isFolder) flatten(n.children)
                else flat.add(Bookmark(title = n.title, url = n.url, isFolder = false))
            }
        }
        flatten(importTree(html))
        return flat
    }

    private fun stripTags(raw: String): String = raw.replace(Regex("<[^>]+>"), "")

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun unescapeHtml(text: String): String = text
        .replace("&quot;", "\"")
        .replace("&gt;", ">")
        .replace("&lt;", "<")
        .replace("&amp;", "&")
}

object JsonBackupCodec {
    const val CURRENT_SCHEMA_VERSION = 1
    private const val MAX_BACKUP_BYTES = 20 * 1024 * 1024

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(payload: BackupPayload): String =
        json.encodeToString(BackupPayload.serializer(), payload)

    fun decode(raw: String): BackupPayload {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "Backup exceeds the maximum supported size"
        }
        val root = runCatching { json.parseToJsonElement(raw) }
            .getOrElse { throw IllegalArgumentException("Malformed backup JSON", it) }
        if (root !is JsonObject) {
            throw IllegalArgumentException("Backup root must be a JSON object")
        }
        val versionElement = root["schemaVersion"] as? JsonPrimitive
        val version = versionElement?.takeUnless { it.isString }?.content?.toIntOrNull()
            ?: throw IllegalArgumentException("Backup schemaVersion is missing or invalid")
        if (version != CURRENT_SCHEMA_VERSION) {
            throw IllegalArgumentException(
                "Unsupported backup schema version $version (supported: $CURRENT_SCHEMA_VERSION)",
            )
        }
        val payload = try {
            json.decodeFromString(BackupPayload.serializer(), raw)
        } catch (error: SerializationException) {
            throw IllegalArgumentException("Invalid backup payload: ${error.message}", error)
        }
        validate(payload)
        return payload
    }

    fun validate(payload: BackupPayload) {
        require(payload.schemaVersion == CURRENT_SCHEMA_VERSION) {
            "Unsupported backup schema version ${payload.schemaVersion}"
        }

        val engineIds = mutableSetOf<Long>()
        val engineNames = mutableSetOf<String>()
        payload.customSearchEngines.forEach { engine ->
            require(engine.id > 0L && engineIds.add(engine.id)) { "Duplicate or invalid search engine id" }
            require(engine.name.isNotBlank()) { "Search engine name must not be blank" }
            require(engineNames.add(engine.name.trim().lowercase(Locale.ROOT))) {
                "Duplicate search engine name: ${engine.name}"
            }
            require(engine.template.contains("%s")) { "Search engine template must contain %s" }
            require(isHttpUrlTemplate(engine.template)) { "Search engine template must use http or https" }
        }

        val hosts = mutableSetOf<String>()
        payload.siteSettings.forEach { site ->
            val host = site.host.trim().lowercase(Locale.ROOT)
            require(host.isNotBlank() && host.length <= 255 && host.none { it.isWhitespace() }) {
                "Invalid site host: ${site.host}"
            }
            require(hosts.add(host)) { "Duplicate site setting: $host" }
        }

        val filterUrls = mutableSetOf<String>()
        payload.filterLists.forEach { list ->
            require(list.name.isNotBlank()) { "Filter list name must not be blank" }
            require(isHttpUrl(list.url)) { "Invalid filter list URL: ${list.url}" }
            require(filterUrls.add(list.url.trim().lowercase(Locale.ROOT))) {
                "Duplicate filter list URL: ${list.url}"
            }
        }

        val subscriptionIds = mutableSetOf<Long>()
        payload.proxySubscriptions.forEach { subscription ->
            require(subscription.id >= 0L && subscriptionIds.add(subscription.id)) {
                "Duplicate or invalid proxy subscription id"
            }
            require(subscription.name.isNotBlank()) { "Proxy subscription name must not be blank" }
            require(isHttpUrl(subscription.url)) { "Invalid proxy subscription URL: ${subscription.url}" }
            require(subscription.updateIntervalHours > 0) { "Proxy update interval must be positive" }
        }

        val nodeIds = mutableSetOf<Long>()
        payload.proxyNodes.forEach { node ->
            require(node.id >= 0L && nodeIds.add(node.id)) { "Duplicate or invalid proxy node id" }
            require(node.name.isNotBlank() && node.protocol.isNotBlank()) {
                "Proxy node name and protocol must not be blank"
            }
            val parsed = runCatching { json.parseToJsonElement(node.outboundJson) }.getOrNull()
            require(parsed is JsonObject) { "Proxy node outboundJson must be a JSON object" }
            val outboundType = parsed["type"] as? JsonPrimitive
            require(outboundType != null && outboundType.isString && outboundType.content.isNotBlank()) {
                "Proxy node outboundJson must contain a non-blank string type"
            }
        }

        val profileIds = mutableSetOf<Long>()
        payload.locationProfiles.forEach { profile ->
            require(profile.id >= 0L && profileIds.add(profile.id)) {
                "Duplicate or invalid location profile id"
            }
            require(profile.name.isNotBlank()) { "Location profile name must not be blank" }
            require(profile.latitude.isFinite() && profile.latitude in -90.0..90.0) {
                "Invalid latitude in location profile ${profile.name}"
            }
            require(profile.longitude.isFinite() && profile.longitude in -180.0..180.0) {
                "Invalid longitude in location profile ${profile.name}"
            }
            require(profile.accuracy.isFinite() && profile.accuracy > 0f) {
                "Invalid accuracy in location profile ${profile.name}"
            }
            require(profile.altitude.isFinite()) {
                "Invalid altitude in location profile ${profile.name}"
            }
            if (profile.timeZone.isNotBlank()) {
                try {
                    ZoneId.of(profile.timeZone)
                } catch (error: DateTimeException) {
                    throw IllegalArgumentException(
                        "Invalid time zone in location profile ${profile.name}",
                        error,
                    )
                }
            }
            if (profile.locale.isNotBlank()) {
                val normalized = try {
                    Locale.Builder().setLanguageTag(profile.locale).build().toLanguageTag()
                } catch (error: RuntimeException) {
                    throw IllegalArgumentException(
                        "Invalid locale in location profile ${profile.name}",
                        error,
                    )
                }
                require(normalized.equals(profile.locale, ignoreCase = true)) {
                    "Invalid locale in location profile ${profile.name}"
                }
            }
        }
    }

    private fun isHttpUrlTemplate(value: String): Boolean {
        val candidate = value.replace("%s", "test")
        return isHttpUrl(candidate)
    }

    private fun isHttpUrl(value: String): Boolean = runCatching {
        val uri = URI(value.trim())
        (uri.scheme.equals("http", ignoreCase = true) || uri.scheme.equals("https", ignoreCase = true)) &&
            !uri.host.isNullOrBlank()
    }.getOrDefault(false)
}
