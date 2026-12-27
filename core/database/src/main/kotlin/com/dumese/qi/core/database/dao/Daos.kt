package com.dumese.qi.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.dumese.qi.core.database.SearchEngineEntity
import com.dumese.qi.core.database.entity.BookmarkEntity
import com.dumese.qi.core.database.entity.DownloadChunkEntity
import com.dumese.qi.core.database.entity.DownloadTaskEntity
import com.dumese.qi.core.database.entity.FilterListEntity
import com.dumese.qi.core.database.entity.HistoryEntity
import com.dumese.qi.core.database.entity.LocationProfileEntity
import com.dumese.qi.core.database.entity.ProxyNodeEntity
import com.dumese.qi.core.database.entity.ProxySubscriptionEntity
import com.dumese.qi.core.database.entity.SiteSettingEntity
import com.dumese.qi.core.database.entity.TabEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TabDao {
    @Query("SELECT * FROM tabs ORDER BY position ASC")
    suspend fun getAll(): List<TabEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tabs: List<TabEntity>)

    @Query("DELETE FROM tabs")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(tabs: List<TabEntity>) {
        deleteAll()
        if (tabs.isNotEmpty()) {
            insertAll(tabs)
        }
    }
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE (:parentId IS NULL AND parentId IS NULL) OR parentId = :parentId ORDER BY isFolder DESC, position ASC, createdAt DESC")
    fun observeByParent(parentId: Long?): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY isFolder DESC, position ASC, createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE isFolder = 1 ORDER BY title ASC")
    fun observeFolders(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BookmarkEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE isFolder = 0 AND url = :url)")
    fun observeIsBookmarked(url: String): Flow<Boolean>

    @Query("SELECT * FROM bookmarks WHERE isFolder = 0 AND url = :url LIMIT 1")
    suspend fun findByUrl(url: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE isFolder = 0 AND (title LIKE '%' || :query || '%' OR url LIKE '%' || :query || '%') ORDER BY createdAt DESC LIMIT :limit")
    suspend fun search(query: String, limit: Int = 20): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BookmarkEntity): Long

    @Update
    suspend fun update(entity: BookmarkEntity)

    @Query("SELECT id FROM bookmarks WHERE parentId = :parentId")
    suspend fun getChildIds(parentId: Long): List<Long>

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE bookmarks SET parentId = :parentId WHERE id IN (:ids)")
    suspend fun updateParent(ids: List<Long>, parentId: Long?)

    @Transaction
    suspend fun deleteSubtree(rootId: Long) {
        val toDelete = ArrayDeque<Long>()
        val visited = mutableSetOf<Long>()
        toDelete.add(rootId)
        while (toDelete.isNotEmpty()) {
            val current = toDelete.removeFirst()
            if (!visited.add(current)) continue
            getChildIds(current).forEach { childId ->
                if (childId !in visited) toDelete.add(childId)
            }
            deleteById(current)
        }
    }

    @Transaction
    suspend fun deleteSubtrees(rootIds: List<Long>) {
        rootIds.forEach { deleteSubtree(it) }
    }

    @Query("DELETE FROM bookmarks WHERE id = :id OR parentId = :id")
    suspend fun deleteByIdOrChildren(id: Long)

    @Query("DELETE FROM bookmarks WHERE isFolder = 0 AND url = :url")
    suspend fun deleteByUrl(url: String)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY lastVisitAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = Int.MAX_VALUE): Flow<List<HistoryEntity>>

    @Query("SELECT COUNT(*) FROM history")
    suspend fun count(): Int

    @Query("SELECT * FROM history WHERE title LIKE '%' || :query || '%' OR url LIKE '%' || :query || '%' ORDER BY visitCount DESC, lastVisitAt DESC LIMIT :limit")
    suspend fun search(query: String, limit: Int = 20): List<HistoryEntity>

    @Query(
        """
        SELECT h.* FROM history h
        JOIN history_fts f ON h.id = f.rowid
        WHERE history_fts MATCH :ftsQuery
        ORDER BY h.visitCount DESC, h.lastVisitAt DESC
        LIMIT :limit
        """,
    )
    suspend fun searchFts(ftsQuery: String, limit: Int = 20): List<HistoryEntity>

    @Query("SELECT * FROM history WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: HistoryEntity): Long

    @Update
    suspend fun update(entity: HistoryEntity)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history WHERE lastVisitAt >= :sinceTimestamp")
    suspend fun deleteSince(sinceTimestamp: Long)

    @Query("DELETE FROM history")
    suspend fun deleteAll()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
    fun observeAllTasks(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    suspend fun getTask(id: Long): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE status = 'Queued' ORDER BY createdAt ASC")
    suspend fun getQueuedTasks(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE status = 'Running'")
    suspend fun getRunningTasks(): List<DownloadTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: DownloadTaskEntity): Long

    @Update
    suspend fun updateTask(task: DownloadTaskEntity)

    @Query("UPDATE download_tasks SET status = :status, error = :error WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, error: String? = null)

    @Query("UPDATE download_tasks SET status = 'Queued' WHERE status = 'Running'")
    suspend fun resetRunningToQueued()

    @Query("UPDATE download_tasks SET status = 'Queued', error = NULL WHERE status IN ('Running', 'Merging')")
    suspend fun resetInterruptedToQueued()

    @Query("UPDATE download_tasks SET status = 'Paused' WHERE status IN ('Queued', 'Running', 'Merging')")
    suspend fun pauseActiveAndQueued()

    @Query("UPDATE download_tasks SET status = 'Queued', error = NULL WHERE id = :id AND status = 'Paused'")
    suspend fun resumePausedTask(id: Long): Int

    @Query("UPDATE download_tasks SET status = 'Queued', error = NULL WHERE id = :id AND status IN ('Failed', 'Cancelled')")
    suspend fun retryTask(id: Long): Int

    @Query("UPDATE download_tasks SET status = 'Queued', error = NULL WHERE status = 'Paused'")
    suspend fun resumeAllPaused(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM download_tasks WHERE status IN ('Queued', 'Running', 'Merging', 'Paused'))")
    suspend fun hasForegroundTasks(): Boolean

    @Query("SELECT id FROM download_tasks WHERE status = 'Completed' AND createdAt >= :sinceTimestamp")
    suspend fun getCompletedIdsSince(sinceTimestamp: Long): List<Long>

    @Query("SELECT id FROM download_tasks WHERE status IN ('Completed', 'Failed', 'Cancelled') AND createdAt >= :sinceTimestamp")
    suspend fun getInactiveIdsSince(sinceTimestamp: Long): List<Long>

    @Query("SELECT * FROM download_tasks WHERE isIncognito = 1")
    suspend fun getIncognitoTasks(): List<DownloadTaskEntity>

    @Query("UPDATE download_tasks SET downloadedBytes = :downloadedBytes WHERE id = :id")
    suspend fun updateDownloadedBytes(id: Long, downloadedBytes: Long)

    @Query("UPDATE download_tasks SET destUri = NULL WHERE id = :id")
    suspend fun clearDestUri(id: Long)

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)

    @Query("SELECT * FROM download_chunks WHERE taskId = :taskId ORDER BY chunkIndex ASC")
    suspend fun getChunks(taskId: Long): List<DownloadChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<DownloadChunkEntity>)

    @Query("UPDATE download_chunks SET downloaded = :downloaded WHERE taskId = :taskId AND chunkIndex = :chunkIndex")
    suspend fun updateChunkProgress(taskId: Long, chunkIndex: Int, downloaded: Long)

    @Query("DELETE FROM download_chunks WHERE taskId = :taskId")
    suspend fun deleteChunks(taskId: Long)

    @Transaction
    suspend fun deleteTaskCascade(taskId: Long) {
        deleteChunks(taskId)
        deleteTask(taskId)
    }

    @Transaction
    suspend fun replaceChunks(taskId: Long, chunks: List<DownloadChunkEntity>) {
        deleteChunks(taskId)
        if (chunks.isNotEmpty()) {
            insertChunks(chunks)
        }
    }

    @Transaction
    suspend fun clearCompletedSince(sinceTimestamp: Long): Int {
        val ids = getCompletedIdsSince(sinceTimestamp)
        ids.forEach { id ->
            deleteChunks(id)
            deleteTask(id)
        }
        return ids.size
    }

    @Transaction
    suspend fun clearInactiveSince(sinceTimestamp: Long): Int {
        val ids = getInactiveIdsSince(sinceTimestamp)
        ids.forEach { id -> deleteTaskCascade(id) }
        return ids.size
    }
}

@Dao
interface SiteSettingDao {
    @Query("SELECT * FROM site_settings ORDER BY host ASC")
    fun observeAll(): Flow<List<SiteSettingEntity>>

    @Query("SELECT * FROM site_settings")
    suspend fun getAll(): List<SiteSettingEntity>

    @Query("SELECT * FROM site_settings WHERE host = :host LIMIT 1")
    suspend fun get(host: String): SiteSettingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SiteSettingEntity)

    @Query("DELETE FROM site_settings WHERE host = :host")
    suspend fun delete(host: String)

    @Query("DELETE FROM site_settings")
    suspend fun deleteAll()
}

@Dao
interface FilterListDao {
    @Query("SELECT * FROM filter_lists ORDER BY builtIn DESC, id ASC")
    fun observeAll(): Flow<List<FilterListEntity>>

    @Query("SELECT * FROM filter_lists")
    suspend fun getAll(): List<FilterListEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FilterListEntity): Long

    @Update
    suspend fun update(entity: FilterListEntity)

    @Query("DELETE FROM filter_lists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM filter_lists WHERE builtIn = 0")
    suspend fun deleteAllCustom()

    @Query("DELETE FROM filter_lists")
    suspend fun deleteAll()
}

@Dao
interface ProxyDao {
    @Query("SELECT * FROM proxy_subscriptions ORDER BY id ASC")
    fun observeSubscriptions(): Flow<List<ProxySubscriptionEntity>>

    @Query("SELECT * FROM proxy_subscriptions")
    suspend fun getSubscriptions(): List<ProxySubscriptionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM proxy_subscriptions WHERE id = :id)")
    suspend fun subscriptionExists(id: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubscription(entity: ProxySubscriptionEntity): Long

    @Update
    suspend fun updateSubscription(entity: ProxySubscriptionEntity)

    @Query(
        """
        UPDATE proxy_subscriptions
        SET lastAttemptAt = :attemptAt,
            lastUpdatedAt = COALESCE(:updatedAt, lastUpdatedAt)
        WHERE id = :id
        """,
    )
    suspend fun recordSubscriptionRefresh(id: Long, attemptAt: Long, updatedAt: Long?)

    @Query("DELETE FROM proxy_subscriptions WHERE id = :id")
    suspend fun deleteSubscription(id: Long)

    @Query("SELECT * FROM proxy_nodes ORDER BY position ASC, id ASC")
    fun observeNodes(): Flow<List<ProxyNodeEntity>>

    @Query("SELECT * FROM proxy_nodes ORDER BY position ASC, id ASC")
    suspend fun getNodes(): List<ProxyNodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNode(entity: ProxyNodeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNodes(entities: List<ProxyNodeEntity>)

    @Update
    suspend fun updateNode(entity: ProxyNodeEntity)

    @Query("UPDATE proxy_nodes SET latencyMs = :latencyMs WHERE id = :id")
    suspend fun updateLatency(id: Long, latencyMs: Int?)

    @Query("DELETE FROM proxy_nodes WHERE id = :id")
    suspend fun deleteNode(id: Long)

    @Query("DELETE FROM proxy_nodes WHERE subscriptionId = :subscriptionId")
    suspend fun deleteNodesBySubscription(subscriptionId: Long)

    @Query("DELETE FROM proxy_subscriptions")
    suspend fun deleteAllSubscriptions()

    @Query("DELETE FROM proxy_nodes")
    suspend fun deleteAllNodes()

    @Transaction
    suspend fun replaceSubscriptionNodes(
        subscriptionId: Long,
        entities: List<ProxyNodeEntity>,
    ): Boolean {
        if (!subscriptionExists(subscriptionId)) return false
        deleteNodesBySubscription(subscriptionId)
        if (entities.isNotEmpty()) {
            insertNodes(entities)
        }
        return true
    }

    @Transaction
    suspend fun deleteSubscriptionWithNodes(id: Long) {
        deleteNodesBySubscription(id)
        deleteSubscription(id)
    }
}

@Dao
interface LocationProfileDao {
    @Query("SELECT * FROM location_profiles ORDER BY id ASC")
    fun observeAll(): Flow<List<LocationProfileEntity>>

    @Query("SELECT * FROM location_profiles")
    suspend fun getAll(): List<LocationProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: LocationProfileEntity): Long

    @Update
    suspend fun update(entity: LocationProfileEntity)

    @Query("DELETE FROM location_profiles WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM location_profiles")
    suspend fun deleteAll()
}

@Dao
interface SearchEngineDao {
    @Query("SELECT * FROM search_engines ORDER BY id ASC")
    fun observeAll(): Flow<List<SearchEngineEntity>>

    @Query("SELECT * FROM search_engines ORDER BY id ASC")
    suspend fun getAll(): List<SearchEngineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SearchEngineEntity): Long

    @Update
    suspend fun update(entity: SearchEngineEntity)

    @Query("DELETE FROM search_engines WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM search_engines WHERE builtIn = 0")
    suspend fun deleteAllCustom()
}
