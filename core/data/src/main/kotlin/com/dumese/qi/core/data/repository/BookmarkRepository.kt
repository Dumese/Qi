package com.dumese.qi.core.data.repository

import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.database.dao.BookmarkDao
import com.dumese.qi.core.database.entity.BookmarkEntity
import com.dumese.qi.core.model.Bookmark
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface BookmarkRepository {
    fun observeByParent(parentId: Long?): Flow<List<Bookmark>>
    fun observeAll(): Flow<List<Bookmark>>
    fun observeFolders(): Flow<List<Bookmark>>
    fun observeIsBookmarked(url: String): Flow<Boolean>
    suspend fun getById(id: Long): Bookmark?
    suspend fun search(query: String, limit: Int = 20): List<Bookmark>
    suspend fun addBookmark(title: String, url: String, parentId: Long? = null): Long
    suspend fun addFolder(title: String, parentId: Long? = null): Long
    suspend fun update(bookmark: Bookmark)
    suspend fun moveItems(ids: List<Long>, targetParentId: Long?)
    suspend fun delete(id: Long)
    suspend fun deleteMany(ids: List<Long>)
    suspend fun restore(bookmark: Bookmark): Long
    suspend fun toggleBookmark(title: String, url: String): Boolean
}

@Singleton
class DefaultBookmarkRepository @Inject constructor(
    private val bookmarkDao: BookmarkDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : BookmarkRepository {

    override fun observeByParent(parentId: Long?): Flow<List<Bookmark>> =
        bookmarkDao.observeByParent(parentId).map { list -> list.map { it.toDomain() } }

    override fun observeAll(): Flow<List<Bookmark>> =
        bookmarkDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeFolders(): Flow<List<Bookmark>> =
        bookmarkDao.observeFolders().map { list -> list.map { it.toDomain() } }

    override fun observeIsBookmarked(url: String): Flow<Boolean> =
        bookmarkDao.observeIsBookmarked(url)

    override suspend fun getById(id: Long): Bookmark? = withContext(ioDispatcher) {
        bookmarkDao.getById(id)?.toDomain()
    }

    override suspend fun search(query: String, limit: Int): List<Bookmark> =
        withContext(ioDispatcher) {
            if (query.isBlank()) return@withContext emptyList()
            bookmarkDao.search(query.trim(), limit).map { it.toDomain() }
        }

    override suspend fun addBookmark(title: String, url: String, parentId: Long?): Long =
        withContext(ioDispatcher) {
            bookmarkDao.insert(
                BookmarkEntity(
                    parentId = parentId,
                    isFolder = false,
                    title = title.ifBlank { url },
                    url = url,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }

    override suspend fun addFolder(title: String, parentId: Long?): Long =
        withContext(ioDispatcher) {
            bookmarkDao.insert(
                BookmarkEntity(
                    parentId = parentId,
                    isFolder = true,
                    title = title.trim(),
                    url = "",
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }

    override suspend fun update(bookmark: Bookmark) = withContext(ioDispatcher) {
        bookmarkDao.update(bookmark.toEntity())
    }

    override suspend fun moveItems(ids: List<Long>, targetParentId: Long?) = withContext(ioDispatcher) {
        if (ids.isEmpty()) return@withContext
        bookmarkDao.updateParent(ids, targetParentId)
    }

    override suspend fun delete(id: Long) = withContext(ioDispatcher) {
        bookmarkDao.deleteSubtree(id)
    }

    override suspend fun deleteMany(ids: List<Long>) = withContext(ioDispatcher) {
        if (ids.isEmpty()) return@withContext
        bookmarkDao.deleteSubtrees(ids)
    }

    override suspend fun restore(bookmark: Bookmark): Long = withContext(ioDispatcher) {
        bookmarkDao.insert(bookmark.copy(id = 0).toEntity())
    }

    override suspend fun toggleBookmark(title: String, url: String): Boolean =
        withContext(ioDispatcher) {
            val existing = bookmarkDao.findByUrl(url)
            if (existing != null) {
                bookmarkDao.deleteByUrl(url)
                false
            } else {
                addBookmark(title = title.ifBlank { url }, url = url, parentId = null)
                true
            }
        }
}

private fun BookmarkEntity.toDomain() = Bookmark(
    id = id,
    parentId = parentId,
    isFolder = isFolder,
    title = title,
    url = url,
    position = position,
    createdAt = createdAt,
)

private fun Bookmark.toEntity() = BookmarkEntity(
    id = id,
    parentId = parentId,
    isFolder = isFolder,
    title = title,
    url = url,
    position = position,
    createdAt = createdAt,
)
