package com.dumese.qi.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class DownloadType {
    HTTP,
    HLS,
}

@Serializable
enum class DownloadStatus {
    Queued,
    Running,
    Paused,
    Merging,
    Completed,
    Failed,
    Cancelled,
}

data class DownloadTask(
    val id: Long = 0,
    val type: DownloadType = DownloadType.HTTP,
    val url: String,
    val fileName: String,
    val mime: String = "",
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: DownloadStatus = DownloadStatus.Queued,
    val threadCount: Int = 4,
    val supportsRange: Boolean = false,
    val destUri: String? = null,
    val isIncognito: Boolean = false,
    val error: String? = null,
    val speedBytesPerSec: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
) {
    val isActive: Boolean
        get() = status == DownloadStatus.Queued ||
            status == DownloadStatus.Running ||
            status == DownloadStatus.Merging

    val isInProgressTab: Boolean
        get() = status != DownloadStatus.Completed && status != DownloadStatus.Cancelled

    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

data class DownloadChunk(
    val taskId: Long,
    val index: Int,
    val start: Long,
    val end: Long,
    val downloaded: Long = 0L,
)

data class NewDownloadRequest(
    val url: String,
    val suggestedFileName: String = "",
    val mimeType: String = "",
    val contentLength: Long = -1L,
    val headers: Map<String, String> = emptyMap(),
    val threadCount: Int = 4,
    val isIncognito: Boolean = false,
)
