package com.dumese.qi.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.data.adblock.FilterListFileStore
import com.dumese.qi.core.data.repository.FilterListRepository
import com.dumese.qi.core.data.repository.ProxyRepository
import com.dumese.qi.core.proxy.ProxyShareLinkParser
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Proxy
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WorkerDependenciesEntryPoint {
    fun filterListRepository(): FilterListRepository
    fun filterListFileStore(): FilterListFileStore
    fun adBlockEngine(): AdBlockEngine
    fun proxyRepository(): ProxyRepository
    fun okHttpClient(): OkHttpClient
}

class FilterListUpdateWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(
            applicationContext,
            WorkerDependenciesEntryPoint::class.java,
        )
        return runCatching {
            val enabledLists = deps.filterListRepository().getAll().filter { it.enabled }
            var anyUpdated = false
            enabledLists.forEach { list ->
                val res = deps.filterListFileStore().downloadAndSave(list)
                if (res.updated) anyUpdated = true
            }
            if (anyUpdated) {
                val lines = deps.filterListFileStore().loadAllEnabledLines()
                deps.adBlockEngine().reloadRules(lines)
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}

class ProxySubscriptionUpdateWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(
            applicationContext,
            WorkerDependenciesEntryPoint::class.java,
        )
        return runCatching {
            val now = System.currentTimeMillis()
            val subs = deps.proxyRepository().getSubscriptions()
            subs.forEach { sub ->
                val intervalMs = sub.updateIntervalHours.coerceAtLeast(1) * 3_600_000L
                val lastActivityAt = maxOf(sub.lastUpdatedAt, sub.lastAttemptAt)
                if (now - lastActivityAt < intervalMs) return@forEach
                val client = if (sub.updateViaProxy) {
                    deps.okHttpClient()
                } else {
                    // 复用共享连接池与超时配置，仅显式绕过代理
                    deps.okHttpClient().newBuilder().proxy(Proxy.NO_PROXY).build()
                }
                var updatedAt: Long? = null
                runCatching {
                    client.newCall(Request.Builder().url(sub.url).build()).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val parsed = ProxyShareLinkParser.parseSubscription(resp.body.string())
                        if (parsed.isNotEmpty()) {
                            deps.proxyRepository().replaceSubscriptionNodes(sub.id, parsed)
                            updatedAt = now
                        }
                    }
                }
                deps.proxyRepository().recordSubscriptionRefresh(sub.id, now, updatedAt)
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}

object QiWorkScheduler {
    private const val FILTER_WORK_NAME = "qi_filter_list_periodic_update"
    private const val PROXY_SUB_WORK_NAME = "qi_proxy_subscription_periodic_update"

    fun scheduleAll(context: Context) {
        val wm = WorkManager.getInstance(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val filterWork = PeriodicWorkRequestBuilder<FilterListUpdateWorker>(7, TimeUnit.DAYS)
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(
            FILTER_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            filterWork,
        )

        val proxyWork = PeriodicWorkRequestBuilder<ProxySubscriptionUpdateWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(
            PROXY_SUB_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            proxyWork,
        )
    }
}
