package com.dumese.qi.core.model

data class Bookmark(
    val id: Long = 0,
    val parentId: Long? = null,
    val isFolder: Boolean = false,
    val title: String,
    val url: String = "",
    val position: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

data class HistoryEntry(
    val id: Long = 0,
    val url: String,
    val title: String,
    val visitCount: Int = 1,
    val lastVisitAt: Long = System.currentTimeMillis(),
)

enum class ClearTimeRange {
    LastHour,
    Today,
    All,
}

data class TabSessionRecord(
    val id: String,
    val url: String,
    val title: String,
    val parentId: String? = null,
    val groupId: String? = null,
    val position: Int = 0,
    val lastActiveAt: Long = System.currentTimeMillis(),
    val stateBlob: ByteArray? = null,
    val isDesktopMode: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TabSessionRecord) return false
        return id == other.id &&
            url == other.url &&
            title == other.title &&
            parentId == other.parentId &&
            groupId == other.groupId &&
            position == other.position &&
            lastActiveAt == other.lastActiveAt &&
            isDesktopMode == other.isDesktopMode &&
            stateBlob.contentEquals(other.stateBlob)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + (parentId?.hashCode() ?: 0)
        result = 31 * result + (groupId?.hashCode() ?: 0)
        result = 31 * result + position
        result = 31 * result + lastActiveAt.hashCode()
        result = 31 * result + (stateBlob?.contentHashCode() ?: 0)
        result = 31 * result + isDesktopMode.hashCode()
        return result
    }
}

sealed interface AddressSuggestion {
    val key: String
    val title: String
    val url: String

    data class BookmarkItem(
        override val key: String,
        override val title: String,
        override val url: String,
    ) : AddressSuggestion

    data class HistoryItem(
        override val key: String,
        override val title: String,
        override val url: String,
        val id: Long = 0L,
    ) : AddressSuggestion

    data class OpenTabItem(
        override val key: String,
        override val title: String,
        override val url: String,
        val tabId: String,
    ) : AddressSuggestion

    data class RemoteSearchItem(
        override val key: String,
        override val title: String,
        override val url: String = "",
        val query: String,
    ) : AddressSuggestion
}
