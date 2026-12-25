package com.dumese.qi.core.data.backup

import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.Bookmark
import kotlinx.serialization.json.Json

/** Transport abstraction so M8 uses local SAF files and future WebDAV can plug in seamlessly. */
interface BackupTransport {
    suspend fun writeText(content: String)
    suspend fun readText(): String
}

object NetscapeBookmarkCodec {
    private val ANCHOR_REGEX = Regex("<A[^>]+HREF=\"([^\"]+)\"[^>]*>([^<]*)</A>", RegexOption.IGNORE_CASE)

    fun export(bookmarks: List<Bookmark>): String = buildString {
        appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        appendLine("<TITLE>Bookmarks</TITLE>")
        appendLine("<H1>Bookmarks</H1>")
        appendLine("<DL><p>")
        bookmarks.filter { !it.isFolder && it.url.isNotBlank() }.forEach { bm ->
            val escapedUrl = escapeHtml(bm.url)
            val escapedTitle = escapeHtml(bm.title.ifBlank { bm.url })
            val addDate = bm.createdAt / 1000L
            appendLine("    <DT><A HREF=\"$escapedUrl\" ADD_DATE=\"$addDate\">$escapedTitle</A>")
        }
        appendLine("</DL><p>")
    }

    fun import(html: String): List<Bookmark> {
        return ANCHOR_REGEX.findAll(html).mapNotNull { match ->
            val url = unescapeHtml(match.groupValues[1]).trim()
            if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
                null
            } else {
                val title = unescapeHtml(match.groupValues[2]).trim().ifBlank { url }
                Bookmark(title = title, url = url, isFolder = false)
            }
        }.toList()
    }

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
