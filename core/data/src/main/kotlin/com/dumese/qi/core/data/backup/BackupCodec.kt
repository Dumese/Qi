package com.dumese.qi.core.data.backup

import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.Bookmark
import kotlinx.serialization.json.Json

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
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(payload: BackupPayload): String =
        json.encodeToString(BackupPayload.serializer(), payload)

    fun decode(raw: String): BackupPayload =
        json.decodeFromString(BackupPayload.serializer(), raw)
}
