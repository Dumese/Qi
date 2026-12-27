package com.dumese.qi

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.download.DownloadManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 管理系统通知栏中的「关闭所有无痕标签页」低优先级常驻通知。
 * 存在任意无痕标签时展示，全部关闭后自动撤回。
 */
internal object IncognitoSessionNotification {

    const val ACTION_CLOSE_ALL_INCOGNITO = "com.dumese.qi.action.CLOSE_ALL_INCOGNITO"
    private const val CHANNEL_ID = "qi_incognito_session"
    private const val NOTIFICATION_ID = 4102

    fun sync(context: Context, incognitoCount: Int) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (incognitoCount <= 0) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context, manager)
        val openAndCloseIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_CLOSE_ALL_INCOGNITO
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openAndCloseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val broadcastIntent = Intent(context, IncognitoNotificationReceiver::class.java).apply {
            action = ACTION_CLOSE_ALL_INCOGNITO
        }
        val actionPendingIntent = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID + 1,
            broadcastIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = context.getString(R.string.incognito_notif_title)
        val subtitle = context.resources.getQuantityString(
            R.plurals.incognito_notif_text,
            incognitoCount,
            incognitoCount,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_incognito)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .addAction(0, title, actionPendingIntent)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
            .onFailure { error ->
                Log.w("QiIncognito", "Failed to update incognito session notification", error)
            }
    }

    private fun ensureChannel(context: Context, manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.incognito_notif_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface IncognitoReceiverEntryPoint {
    fun tabManager(): TabManager
    fun downloadManager(): DownloadManager
}

class IncognitoNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != IncognitoSessionNotification.ACTION_CLOSE_ALL_INCOGNITO) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val deps = EntryPointAccessors.fromApplication(
            appContext,
            IncognitoReceiverEntryPoint::class.java,
        )
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            try {
                deps.tabManager().closeAllTabs(isIncognito = true)
                deps.downloadManager().clearIncognitoRecords()
                IncognitoSessionNotification.sync(appContext, 0)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
