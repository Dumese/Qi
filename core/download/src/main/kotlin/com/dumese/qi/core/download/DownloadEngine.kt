package com.dumese.qi.core.download

/** Strategy interface for pluggable downloaders (HTTP, HLS, and future Live/MSE capture). */
interface TaskDownloader {
    suspend fun download(
        taskId: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    )
}
