package com.dumese.qi.core.data.repository

import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.database.SearchEngineEntity
import com.dumese.qi.core.database.dao.FilterListDao
import com.dumese.qi.core.database.dao.LocationProfileDao
import com.dumese.qi.core.database.dao.ProxyDao
import com.dumese.qi.core.database.dao.SearchEngineDao
import com.dumese.qi.core.database.dao.SiteSettingDao
import com.dumese.qi.core.database.entity.FilterListEntity
import com.dumese.qi.core.database.entity.LocationProfileEntity
import com.dumese.qi.core.database.entity.ProxyNodeEntity
import com.dumese.qi.core.database.entity.ProxySubscriptionEntity
import com.dumese.qi.core.database.entity.SiteSettingEntity
import com.dumese.qi.core.model.FilterList
import com.dumese.qi.core.model.LocationProfile
import com.dumese.qi.core.model.LocationSitePolicy
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.model.ProxySubscription
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.SiteSetting
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface SiteSettingRepository {
    fun observeAll(): Flow<List<SiteSetting>>
    suspend fun getAll(): List<SiteSetting>
    suspend fun get(host: String): SiteSetting?
    suspend fun upsert(setting: SiteSetting)
    suspend fun delete(host: String)
}

@Singleton
class DefaultSiteSettingRepository @Inject constructor(
    private val dao: SiteSettingDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : SiteSettingRepository {
    override fun observeAll(): Flow<List<SiteSetting>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getAll(): List<SiteSetting> = withContext(ioDispatcher) {
        dao.getAll().map { it.toDomain() }
    }

    override suspend fun get(host: String): SiteSetting? = withContext(ioDispatcher) {
        dao.get(host.lowercase())?.toDomain()
    }

    override suspend fun upsert(setting: SiteSetting) = withContext(ioDispatcher) {
        dao.upsert(setting.copy(host = setting.host.lowercase()).toEntity())
    }

    override suspend fun delete(host: String) = withContext(ioDispatcher) {
        dao.delete(host.lowercase())
    }
}

interface FilterListRepository {
    fun observeAll(): Flow<List<FilterList>>
    suspend fun getAll(): List<FilterList>
    suspend fun add(list: FilterList): Long
    suspend fun update(list: FilterList)
    suspend fun delete(id: Long)
}

@Singleton
class DefaultFilterListRepository @Inject constructor(
    private val dao: FilterListDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : FilterListRepository {
    override fun observeAll(): Flow<List<FilterList>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getAll(): List<FilterList> = withContext(ioDispatcher) {
        dao.getAll().map { it.toDomain() }
    }

    override suspend fun add(list: FilterList): Long = withContext(ioDispatcher) {
        dao.insert(list.toEntity())
    }

    override suspend fun update(list: FilterList) = withContext(ioDispatcher) {
        dao.update(list.toEntity())
    }

    override suspend fun delete(id: Long) = withContext(ioDispatcher) {
        dao.delete(id)
    }
}

interface ProxyRepository {
    fun observeSubscriptions(): Flow<List<ProxySubscription>>
    fun observeNodes(): Flow<List<ProxyNode>>
    suspend fun getSubscriptions(): List<ProxySubscription>
    suspend fun getNodes(): List<ProxyNode>
    suspend fun addSubscription(sub: ProxySubscription): Long
    suspend fun updateSubscription(sub: ProxySubscription)
    suspend fun recordSubscriptionRefresh(id: Long, attemptAt: Long, updatedAt: Long?)
    suspend fun deleteSubscription(id: Long)
    suspend fun replaceSubscriptionNodes(subscriptionId: Long, nodes: List<ProxyNode>): Boolean
    suspend fun addNode(node: ProxyNode): Long
    suspend fun addNodes(nodes: List<ProxyNode>)
    suspend fun updateNodeLatency(id: Long, latencyMs: Int?)
    suspend fun deleteNode(id: Long)
}

@Singleton
class DefaultProxyRepository @Inject constructor(
    private val dao: ProxyDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ProxyRepository {
    override fun observeSubscriptions(): Flow<List<ProxySubscription>> =
        dao.observeSubscriptions().map { list -> list.map { it.toDomain() } }

    override fun observeNodes(): Flow<List<ProxyNode>> =
        dao.observeNodes().map { list -> list.map { it.toDomain() } }

    override suspend fun getSubscriptions(): List<ProxySubscription> = withContext(ioDispatcher) {
        dao.getSubscriptions().map { it.toDomain() }
    }

    override suspend fun getNodes(): List<ProxyNode> = withContext(ioDispatcher) {
        dao.getNodes().map { it.toDomain() }
    }

    override suspend fun addSubscription(sub: ProxySubscription): Long = withContext(ioDispatcher) {
        dao.insertSubscription(sub.toEntity())
    }

    override suspend fun updateSubscription(sub: ProxySubscription) = withContext(ioDispatcher) {
        dao.updateSubscription(sub.toEntity())
    }

    override suspend fun recordSubscriptionRefresh(id: Long, attemptAt: Long, updatedAt: Long?) =
        withContext(ioDispatcher) {
            dao.recordSubscriptionRefresh(id, attemptAt, updatedAt)
        }

    override suspend fun deleteSubscription(id: Long) = withContext(ioDispatcher) {
        dao.deleteSubscriptionWithNodes(id)
    }

    override suspend fun replaceSubscriptionNodes(subscriptionId: Long, nodes: List<ProxyNode>): Boolean =
        withContext(ioDispatcher) {
            dao.replaceSubscriptionNodes(
                subscriptionId,
                nodes.mapIndexed { idx, n ->
                    n.copy(subscriptionId = subscriptionId, position = idx).toEntity()
                },
            )
        }

    override suspend fun addNode(node: ProxyNode): Long = withContext(ioDispatcher) {
        dao.insertNode(node.toEntity())
    }

    override suspend fun addNodes(nodes: List<ProxyNode>) = withContext(ioDispatcher) {
        dao.insertNodes(nodes.map { it.toEntity() })
    }

    override suspend fun updateNodeLatency(id: Long, latencyMs: Int?) = withContext(ioDispatcher) {
        dao.updateLatency(id, latencyMs)
    }

    override suspend fun deleteNode(id: Long) = withContext(ioDispatcher) {
        dao.deleteNode(id)
    }
}

interface LocationProfileRepository {
    fun observeAll(): Flow<List<LocationProfile>>
    suspend fun getAll(): List<LocationProfile>
    suspend fun save(profile: LocationProfile): Long
    suspend fun delete(id: Long)
}

@Singleton
class DefaultLocationProfileRepository @Inject constructor(
    private val dao: LocationProfileDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : LocationProfileRepository {
    override fun observeAll(): Flow<List<LocationProfile>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getAll(): List<LocationProfile> = withContext(ioDispatcher) {
        dao.getAll().map { it.toDomain() }
    }

    override suspend fun save(profile: LocationProfile): Long = withContext(ioDispatcher) {
        if (profile.id == 0L) {
            dao.insert(profile.toEntity())
        } else {
            dao.update(profile.toEntity())
            profile.id
        }
    }

    override suspend fun delete(id: Long) = withContext(ioDispatcher) {
        dao.delete(id)
    }
}

interface SearchEngineRepository {
    fun observeAll(): Flow<List<SearchEngine>>
    suspend fun getAll(): List<SearchEngine>
    suspend fun addCustom(name: String, template: String): Long
    suspend fun deleteCustom(id: Long)
}

@Singleton
class DefaultSearchEngineRepository @Inject constructor(
    private val dao: SearchEngineDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : SearchEngineRepository {
    override fun observeAll(): Flow<List<SearchEngine>> =
        dao.observeAll().map { custom ->
            SearchEngine.BuiltIn + custom.map {
                SearchEngine(
                    id = CUSTOM_ID_OFFSET + it.id,
                    name = it.name,
                    template = it.template,
                    builtIn = false,
                )
            }
        }

    override suspend fun getAll(): List<SearchEngine> = withContext(ioDispatcher) {
        SearchEngine.BuiltIn + dao.getAll().map {
            SearchEngine(
                id = CUSTOM_ID_OFFSET + it.id,
                name = it.name,
                template = it.template,
                builtIn = false,
            )
        }
    }

    override suspend fun addCustom(name: String, template: String): Long = withContext(ioDispatcher) {
        CUSTOM_ID_OFFSET + dao.insert(
            SearchEngineEntity(name = name.trim(), template = template.trim(), builtIn = false),
        )
    }

    override suspend fun deleteCustom(id: Long) = withContext(ioDispatcher) {
        val dbId = if (id >= CUSTOM_ID_OFFSET) id - CUSTOM_ID_OFFSET else id
        dao.delete(dbId)
    }

    companion object {
        const val CUSTOM_ID_OFFSET = 10_000L
    }
}

private fun SiteSettingEntity.toDomain() = SiteSetting(
    host = host,
    adBlockEnabled = adBlockEnabled,
    desktopMode = desktopMode,
    forceDark = forceDark,
    externalAppAllowed = externalAppAllowed,
    locationPolicy = runCatching { LocationSitePolicy.valueOf(locationPolicy) }
        .getOrDefault(LocationSitePolicy.UseGlobal),
    locationProfileId = locationProfileId,
    cameraPermission = runCatching { PermissionPolicy.valueOf(cameraPermission) }
        .getOrDefault(PermissionPolicy.Ask),
    microphonePermission = runCatching { PermissionPolicy.valueOf(microphonePermission) }
        .getOrDefault(PermissionPolicy.Ask),
    notificationPermission = runCatching { PermissionPolicy.valueOf(notificationPermission) }
        .getOrDefault(PermissionPolicy.Ask),
)

private fun SiteSetting.toEntity() = SiteSettingEntity(
    host = host,
    adBlockEnabled = adBlockEnabled,
    desktopMode = desktopMode,
    forceDark = forceDark,
    externalAppAllowed = externalAppAllowed,
    locationPolicy = locationPolicy.name,
    locationProfileId = locationProfileId,
    cameraPermission = cameraPermission.name,
    microphonePermission = microphonePermission.name,
    notificationPermission = notificationPermission.name,
)

private fun FilterListEntity.toDomain() = FilterList(
    id = id,
    name = name,
    url = url,
    enabled = enabled,
    builtIn = builtIn,
    etag = etag,
    lastUpdatedAt = lastUpdatedAt,
    ruleCount = ruleCount,
)

private fun FilterList.toEntity() = FilterListEntity(
    id = id,
    name = name,
    url = url,
    enabled = enabled,
    builtIn = builtIn,
    etag = etag,
    lastUpdatedAt = lastUpdatedAt,
    ruleCount = ruleCount,
)

private fun ProxySubscriptionEntity.toDomain() = ProxySubscription(
    id = id,
    name = name,
    url = url,
    updateIntervalHours = updateIntervalHours,
    updateViaProxy = updateViaProxy,
    lastUpdatedAt = lastUpdatedAt,
    lastAttemptAt = lastAttemptAt,
)

private fun ProxySubscription.toEntity() = ProxySubscriptionEntity(
    id = id,
    name = name,
    url = url,
    updateIntervalHours = updateIntervalHours,
    updateViaProxy = updateViaProxy,
    lastUpdatedAt = lastUpdatedAt,
    lastAttemptAt = lastAttemptAt,
)

private fun ProxyNodeEntity.toDomain() = ProxyNode(
    id = id,
    subscriptionId = subscriptionId,
    name = name,
    protocol = protocol,
    outboundJson = outboundJson,
    latencyMs = latencyMs,
    position = position,
)

private fun ProxyNode.toEntity() = ProxyNodeEntity(
    id = id,
    subscriptionId = subscriptionId,
    name = name,
    protocol = protocol,
    outboundJson = outboundJson,
    latencyMs = latencyMs,
    position = position,
)

private fun LocationProfileEntity.toDomain() = LocationProfile(
    id = id,
    name = name,
    latitude = latitude,
    longitude = longitude,
    accuracy = accuracy,
    altitude = altitude,
    timeZone = timeZone,
    locale = locale,
)

private fun LocationProfile.toEntity() = LocationProfileEntity(
    id = id,
    name = name,
    latitude = latitude,
    longitude = longitude,
    accuracy = accuracy,
    altitude = altitude,
    timeZone = timeZone,
    locale = locale,
)
