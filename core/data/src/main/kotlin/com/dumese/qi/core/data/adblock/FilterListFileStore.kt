package com.dumese.qi.core.data.adblock

import android.content.Context
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.data.repository.FilterListRepository
import com.dumese.qi.core.model.FilterList
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class FilterUpdateResult(
    val updated: Boolean,
    val ruleCount: Int,
    val error: String? = null,
)

@Singleton
class FilterListFileStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val filterListRepository: FilterListRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val dir: File by lazy {
        File(context.filesDir, "adblock").apply { mkdirs() }
    }

    suspend fun loadAllEnabledLines(): List<String> = withContext(ioDispatcher) {
        val enabled = filterListRepository.getAll().filter { it.enabled }
        buildList {
            enabled.forEach { list ->
                val f = fileFor(list.id)
                if (f.exists()) {
                    runCatching {
                        f.bufferedReader().useLines { lines ->
                            lines.forEach { line -> add(line) }
                        }
                    }
                }
            }
        }
    }

    suspend fun downloadAndSave(list: FilterList): FilterUpdateResult = withContext(ioDispatcher) {
        runCatching {
            val reqBuilder = Request.Builder().url(list.url)
            val etag = list.etag
            if (!etag.isNullOrBlank()) {
                reqBuilder.header("If-None-Match", etag)
            }
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 304) {
                    filterListRepository.update(list.copy(lastUpdatedAt = System.currentTimeMillis()))
                    return@withContext FilterUpdateResult(updated = false, ruleCount = list.ruleCount)
                }
                if (!resp.isSuccessful) {
                    return@withContext FilterUpdateResult(
                        updated = false,
                        ruleCount = list.ruleCount,
                        error = "HTTP ${resp.code}",
                    )
                }
                val body = resp.body.string()
                val tmp = File(dir, "list_${list.id}.tmp")
                val target = fileFor(list.id)
                tmp.writeText(body)
                if (!tmp.renameTo(target)) {
                    target.writeText(body)
                    tmp.delete()
                }
                val count = body.lineSequence().count {
                    val t = it.trim()
                    t.isNotEmpty() && !t.startsWith('!') && !t.startsWith('[')
                }
                filterListRepository.update(
                    list.copy(
                        etag = resp.header("ETag") ?: list.etag,
                        lastUpdatedAt = System.currentTimeMillis(),
                        ruleCount = count,
                    ),
                )
                FilterUpdateResult(updated = true, ruleCount = count)
            }
        }.getOrElse { e ->
            FilterUpdateResult(updated = false, ruleCount = list.ruleCount, error = e.message)
        }
    }

    suspend fun deleteCache(listId: Long) = withContext(ioDispatcher) {
        fileFor(listId).delete()
    }

    private fun fileFor(id: Long): File = File(dir, "list_$id.txt")
}
