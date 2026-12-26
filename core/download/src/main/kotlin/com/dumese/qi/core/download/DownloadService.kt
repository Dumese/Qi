package com.dumese.qi.core.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.dumese.qi.core.model.DownloadStatus
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class DownloadService : Service() {

    @Inject
    lateinit var downloadManager: DownloadManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorStarted = false
    private val knownCompletedIds = mutableSetOf<Long>()
    private var initializedSnapshot = false

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val taskId = intent?.getLongExtra(EXTRA_TASK_ID, -1L) ?: -1L
        when (intent?.action) {
            ACTION_PAUSE_ALL -> {
                downloadManager.pauseAllActive()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_TASK -> {
                if (taskId > 0L) downloadManager.pause(taskId)
                return START_NOT_STICKY
            }
            ACTION_RESUME_TASK -> {
                if (taskId > 0L) downloadManager.resume(taskId)
                return START_NOT_STICKY
            }
            ACTION_CANCEL_TASK -> {
                if (taskId > 0L) downloadManager.cancel(taskId)
                return START_NOT_STICKY
            }
        }

        val initialNotification = buildNotification(activeCount = 1, singleTaskId = null, progressPercent = -1, speedText = "")
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, initialNotification, fgsType)

        if (!collectorStarted) {
            collectorStarted = true
            serviceScope.launch {
                downloadManager.tasks.collectLatest { tasks ->
                    val completedNow = tasks.filter { it.status == DownloadStatus.Completed }
                    if (!initializedSnapshot) {
                        knownCompletedIds.addAll(completedNow.map { it.id })
                        initializedSnapshot = true
                    } else {
                        completedNow.filter { knownCompletedIds.add(it.id) }.forEach { finished ->
                            postCompletedNotification(finished.id, finished.fileName)
                        }
                    }

                    val active = tasks.filter {
                        it.status == DownloadStatus.Running ||
                            it.status == DownloadStatus.Queued ||
                            it.status == DownloadStatus.Merging
                    }
                    if (active.isEmpty()) {
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collectLatest
                    }
                    val totalKnown = active.filter { it.totalBytes > 0L }
                    val percent = if (totalKnown.isNotEmpty()) {
                        val sumDown = totalKnown.sumOf { it.downloadedBytes }
                        val sumTotal = totalKnown.sumOf { it.totalBytes }.coerceAtLeast(1L)
                        ((sumDown * 100L) / sumTotal).toInt().coerceIn(0, 100)
                    } else {
                        -1
                    }
                    val totalSpeed = active.sumOf { it.speedBytesPerSec }
                    val speedText = if (totalSpeed > 0L) formatSpeed(totalSpeed) else ""
                    val singleId = active.singleOrNull()?.id
                    val notification = buildNotification(active.size, singleId, percent, speedText)
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.notify(NOTIFICATION_ID, notification)
                }
            }
        }

        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ 6-hour dataSync foreground service limit
        downloadManager.pauseAllActive()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.download_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
            nm.createNotificationChannel(channel)
        }
        if (nm.getNotificationChannel(COMPLETED_CHANNEL_ID) == null) {
            val completedChannel = NotificationChannel(
                COMPLETED_CHANNEL_ID,
                getString(R.string.download_notif_completed_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            nm.createNotificationChannel(completedChannel)
        }
    }

    private fun createOpenDownloadsIntent(requestCode: Int): PendingIntent? {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_OPEN_DOWNLOADS, true)
        } ?: return null
        return PendingIntent.getActivity(
            this,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildNotification(
        activeCount: Int,
        singleTaskId: Long?,
        progressPercent: Int,
        speedText: String,
    ): Notification {
        val contentText = buildString {
            append(getString(R.string.download_notif_active_count, activeCount))
            if (speedText.isNotEmpty()) append(" · $speedText")
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.download_notif_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressPercent.coerceAtLeast(0), progressPercent < 0)
        createOpenDownloadsIntent(NOTIFICATION_ID)?.let { builder.setContentIntent(it) }

        if (singleTaskId != null) {
            val pauseIntent = Intent(this, DownloadService::class.java).apply {
                action = ACTION_PAUSE_TASK
                putExtra(EXTRA_TASK_ID, singleTaskId)
            }
            val cancelIntent = Intent(this, DownloadService::class.java).apply {
                action = ACTION_CANCEL_TASK
                putExtra(EXTRA_TASK_ID, singleTaskId)
            }
            builder.addAction(
                0,
                getString(R.string.download_notif_pause),
                PendingIntent.getService(
                    this,
                    (singleTaskId * 10 + 1).toInt(),
                    pauseIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            builder.addAction(
                0,
                getString(R.string.download_notif_cancel),
                PendingIntent.getService(
                    this,
                    (singleTaskId * 10 + 2).toInt(),
                    cancelIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        } else {
            val pauseIntent = Intent(this, DownloadService::class.java).apply { action = ACTION_PAUSE_ALL }
            builder.addAction(
                0,
                getString(R.string.download_notif_pause_all),
                PendingIntent.getService(
                    this,
                    0,
                    pauseIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        }
        return builder.build()
    }

    private fun postCompletedNotification(taskId: Long, fileName: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val notifBuilder = NotificationCompat.Builder(this, COMPLETED_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(getString(R.string.download_notif_completed_title))
            .setContentText(fileName)
            .setAutoCancel(true)
        createOpenDownloadsIntent(COMPLETED_NOTIFICATION_BASE + taskId.toInt())?.let {
            notifBuilder.setContentIntent(it)
        }
        runCatching { nm.notify(COMPLETED_NOTIFICATION_BASE + taskId.toInt(), notifBuilder.build()) }
    }

    private fun formatSpeed(bytesPerSec: Long): String = when {
        bytesPerSec >= 1024L * 1024L -> "%.1f MB/s".format(bytesPerSec / (1024f * 1024f))
        bytesPerSec >= 1024L -> "%.0f KB/s".format(bytesPerSec / 1024f)
        else -> "$bytesPerSec B/s"
    }

    companion object {
        const val CHANNEL_ID = "qi_downloads"
        const val COMPLETED_CHANNEL_ID = "qi_downloads_completed"
        const val NOTIFICATION_ID = 3001
        const val COMPLETED_NOTIFICATION_BASE = 4000
        const val ACTION_PAUSE_ALL = "com.dumese.qi.action.PAUSE_ALL_DOWNLOADS"
        const val ACTION_PAUSE_TASK = "com.dumese.qi.action.PAUSE_DOWNLOAD_TASK"
        const val ACTION_RESUME_TASK = "com.dumese.qi.action.RESUME_DOWNLOAD_TASK"
        const val ACTION_CANCEL_TASK = "com.dumese.qi.action.CANCEL_DOWNLOAD_TASK"
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_OPEN_DOWNLOADS = "com.dumese.qi.extra.OPEN_DOWNLOADS"
    }
}
