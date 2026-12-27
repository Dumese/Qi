package com.dumese.qi.core.data.repository

import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.database.dao.HistoryDao
import com.dumese.qi.core.database.entity.HistoryEntity
import com.dumese.qi.core.model.ClearTimeRange
import com.dumese.qi.core.model.HistoryEntry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

interface HistoryRepository {
    fun observeRecent(limit: Int = Int.MAX_VALUE): Flow<List<HistoryEntry>>
    suspend fun count(): Int
    suspend fun search(query: String, limit: Int = 20): List<HistoryEntry>
    suspend fun recordVisit(url: String, title: String)
    suspend fun restore(entry: HistoryEntry): Long
    suspend fun deleteById(id: Long)
    suspend fun clear(range: ClearTimeRange)
}

@Singleton
class DefaultHistoryRepository @Inject constructor(
    private val historyDao: HistoryDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : HistoryRepository {

    override fun observeRecent(limit: Int): Flow<List<HistoryEntry>> =
        historyDao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override suspend fun count(): Int = withContext(ioDispatcher) {
        historyDao.count()
    }

    override suspend fun search(query: String, limit: Int): List<HistoryEntry> =
        withContext(ioDispatcher) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@withContext emptyList()
            val ftsTerms = trimmed
                .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
            if (ftsTerms.isNotEmpty()) {
                val ftsQuery = ftsTerms.joinToString(" ") { "$it*" }
                val ftsMatches = runCatching { historyDao.searchFts(ftsQuery, limit) }
                    .getOrDefault(emptyList())
                if (ftsMatches.isNotEmpty()) {
                    return@withContext ftsMatches.map { it.toDomain() }
                }
            }
            historyDao.search(trimmed, limit).map { it.toDomain() }
        }

    override suspend fun recordVisit(url: String, title: String) = withContext(ioDispatcher) {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext
        }
        val now = System.currentTimeMillis()
        val existing = historyDao.findByUrl(url)
        if (existing != null) {
            historyDao.update(
                existing.copy(
                    title = title.ifBlank { existing.title },
                    visitCount = existing.visitCount + 1,
                    lastVisitAt = now,
                ),
            )
        } else {
            historyDao.insert(
                HistoryEntity(
                    url = url,
                    title = title.ifBlank { url },
                    visitCount = 1,
                    lastVisitAt = now,
                ),
            )
        }
    }

    override suspend fun restore(entry: HistoryEntry): Long = withContext(ioDispatcher) {
        historyDao.insert(
            HistoryEntity(
                url = entry.url,
                title = entry.title,
                visitCount = entry.visitCount,
                lastVisitAt = entry.lastVisitAt,
            ),
        )
    }

    override suspend fun deleteById(id: Long) = withContext(ioDispatcher) {
        historyDao.deleteById(id)
    }

    override suspend fun clear(range: ClearTimeRange) = withContext(ioDispatcher) {
        when (range) {
            ClearTimeRange.LastHour -> {
                historyDao.deleteSince(System.currentTimeMillis() - 60L * 60L * 1000L)
            }
            ClearTimeRange.Today -> {
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                historyDao.deleteSince(cal.timeInMillis)
            }
            ClearTimeRange.All -> {
                historyDao.deleteAll()
            }
        }
    }
}

private fun HistoryEntity.toDomain() = HistoryEntry(
    id = id,
    url = url,
    title = title,
    visitCount = visitCount,
    lastVisitAt = lastVisitAt,
)
