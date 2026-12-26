package com.dumese.qi.core.data.repository

import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.database.dao.TabDao
import com.dumese.qi.core.database.entity.TabEntity
import com.dumese.qi.core.model.TabSessionRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface TabSessionRepository {
    suspend fun loadTabs(): List<TabSessionRecord>
    suspend fun saveTabs(tabs: List<TabSessionRecord>)
}

@Singleton
class DefaultTabSessionRepository @Inject constructor(
    private val tabDao: TabDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : TabSessionRepository {

    override suspend fun loadTabs(): List<TabSessionRecord> = withContext(ioDispatcher) {
        tabDao.getAll().map { it.toDomain() }
    }

    override suspend fun saveTabs(tabs: List<TabSessionRecord>) = withContext(ioDispatcher) {
        tabDao.replaceAll(tabs.map { it.toEntity() })
    }
}

private fun TabEntity.toDomain() = TabSessionRecord(
    id = id,
    url = url,
    title = title,
    parentId = parentId,
    groupId = groupId,
    position = position,
    lastActiveAt = lastActiveAt,
    stateBlob = stateBlob,
    isDesktopMode = isDesktopMode,
)

private fun TabSessionRecord.toEntity() = TabEntity(
    id = id,
    url = url,
    title = title,
    parentId = parentId,
    groupId = groupId,
    position = position,
    lastActiveAt = lastActiveAt,
    stateBlob = stateBlob,
    isDesktopMode = isDesktopMode,
)
