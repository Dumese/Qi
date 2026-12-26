package com.dumese.qi.core.data.backup

import androidx.room.withTransaction
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.data.repository.DefaultSearchEngineRepository.Companion.CUSTOM_ID_OFFSET
import com.dumese.qi.core.database.QiDatabase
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
import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.FilterList
import com.dumese.qi.core.model.LocationSitePolicy
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.model.UserSettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class BackupRestoreResult(
    val settings: UserSettings,
    val siteSettings: List<SiteSetting>,
    val addedFilters: List<FilterList>,
    val removedFilterIds: List<Long>,
)

@Singleton
class BackupRestoreService @Inject constructor(
    private val database: QiDatabase,
    private val searchEngineDao: SearchEngineDao,
    private val siteSettingDao: SiteSettingDao,
    private val filterListDao: FilterListDao,
    private val proxyDao: ProxyDao,
    private val locationProfileDao: LocationProfileDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun restore(
        payload: BackupPayload,
        replaceExisting: Boolean,
    ): BackupRestoreResult = withContext(ioDispatcher) {
        JsonBackupCodec.validate(payload)
        database.withTransaction {
            restoreInTransaction(payload, replaceExisting)
        }
    }

    private suspend fun restoreInTransaction(
        payload: BackupPayload,
        replaceExisting: Boolean,
    ): BackupRestoreResult {
        val oldEngineIds = searchEngineDao.getAll().filter { !it.builtIn }.map { CUSTOM_ID_OFFSET + it.id }
        val oldFilterIds = filterListDao.getAll().map { it.id }
        val oldSubscriptionIds = proxyDao.getSubscriptions().map { it.id }.toSet()
        val oldNodeIds = proxyDao.getNodes().map { it.id }.toSet()
        val oldProfileIds = locationProfileDao.getAll().map { it.id }.toSet()

        if (replaceExisting) {
            searchEngineDao.deleteAllCustom()
            siteSettingDao.deleteAll()
            filterListDao.deleteAll()
            proxyDao.deleteAllNodes()
            proxyDao.deleteAllSubscriptions()
            locationProfileDao.deleteAll()
        }

        val engineIdMap = mutableMapOf<Long, Long>()
        payload.customSearchEngines.forEach { engine ->
            val existing = if (replaceExisting) null else {
                searchEngineDao.getAll().firstOrNull {
                    !it.builtIn && it.name == engine.name && it.template == engine.template
                }
            }
            val domainId = if (existing != null) {
                CUSTOM_ID_OFFSET + existing.id
            } else {
                val inserted = searchEngineDao.insert(
                    SearchEngineEntity(
                        name = engine.name.trim(),
                        template = engine.template.trim(),
                        builtIn = false,
                    ),
                )
                CUSTOM_ID_OFFSET + inserted
            }
            engineIdMap[engine.id] = domainId
            if (engine.id < CUSTOM_ID_OFFSET) {
                engineIdMap[engine.id] = domainId
            }
        }

        val profileIdMap = mutableMapOf<Long, Long>()
        payload.locationProfiles.forEach { profile ->
            val existing = if (replaceExisting) null else {
                locationProfileDao.getAll().firstOrNull {
                    it.name == profile.name &&
                        it.latitude == profile.latitude &&
                        it.longitude == profile.longitude
                }
            }
            val newId = if (existing == null) {
                locationProfileDao.insert(
                    LocationProfileEntity(
                        name = profile.name,
                        latitude = profile.latitude,
                        longitude = profile.longitude,
                        accuracy = profile.accuracy,
                        altitude = profile.altitude,
                        timeZone = profile.timeZone,
                        locale = profile.locale,
                    ),
                )
            } else {
                locationProfileDao.update(
                    LocationProfileEntity(
                        id = existing.id,
                        name = profile.name,
                        latitude = profile.latitude,
                        longitude = profile.longitude,
                        accuracy = profile.accuracy,
                        altitude = profile.altitude,
                        timeZone = profile.timeZone,
                        locale = profile.locale,
                    ),
                )
                existing.id
            }
            profileIdMap[profile.id] = newId
        }

        val restoredSites = payload.siteSettings.map { site ->
            val host = site.host.trim().lowercase(Locale.ROOT)
            val remappedProfile = site.locationProfileId?.let { old ->
                profileIdMap[old] ?: old.takeIf { !replaceExisting && it in oldProfileIds }
            }
            val remapped = site.copy(
                host = host,
                locationProfileId = remappedProfile,
                cameraPermission = site.cameraPermission.safePermission(),
                microphonePermission = site.microphonePermission.safePermission(),
                notificationPermission = site.notificationPermission.safePermission(),
            )
            siteSettingDao.upsert(remapped.toEntity())
            remapped
        }

        val existingFilterUrls = if (replaceExisting) emptySet() else {
            filterListDao.getAll().map { it.url.trim().lowercase(Locale.ROOT) }.toSet()
        }
        val addedFilters = mutableListOf<FilterList>()
        payload.filterLists.forEach { list ->
            val urlKey = list.url.trim().lowercase(Locale.ROOT)
            if (urlKey !in existingFilterUrls) {
                val newId = filterListDao.insert(
                    FilterListEntity(
                        name = list.name.trim(),
                        url = list.url.trim(),
                        enabled = list.enabled,
                        builtIn = list.builtIn,
                        etag = list.etag,
                        lastUpdatedAt = list.lastUpdatedAt,
                        ruleCount = list.ruleCount,
                    ),
                )
                if (list.enabled) {
                    addedFilters += list.copy(
                        id = newId,
                        name = list.name.trim(),
                        url = list.url.trim(),
                    )
                }
            }
        }

        val subscriptionIdMap = mutableMapOf<Long, Long>()
        payload.proxySubscriptions.forEach { subscription ->
            val existing = if (replaceExisting) null else {
                proxyDao.getSubscriptions().firstOrNull {
                    it.url.equals(subscription.url, ignoreCase = true)
                }
            }
            val newId = existing?.id ?: proxyDao.insertSubscription(
                ProxySubscriptionEntity(
                    name = subscription.name.trim(),
                    url = subscription.url.trim(),
                    updateIntervalHours = subscription.updateIntervalHours,
                    updateViaProxy = subscription.updateViaProxy,
                    lastUpdatedAt = subscription.lastUpdatedAt,
                    lastAttemptAt = subscription.lastAttemptAt,
                ),
            )
            subscriptionIdMap[subscription.id] = newId
        }

        val existingNodes = if (replaceExisting) emptyList() else proxyDao.getNodes()
        val nodeIdMap = mutableMapOf<Long, Long>()
        payload.proxyNodes.forEach { node ->
            val existing = existingNodes.firstOrNull {
                it.name == node.name &&
                    it.protocol == node.protocol &&
                    it.outboundJson == node.outboundJson &&
                    it.subscriptionId == node.subscriptionId?.let { subscriptionIdMap[it] }
            }
            val newId = existing?.id ?: proxyDao.insertNode(
                ProxyNodeEntity(
                    subscriptionId = node.subscriptionId?.let { subscriptionIdMap[it] }
                        ?: node.subscriptionId?.takeIf { !replaceExisting && it in oldSubscriptionIds },
                    name = node.name,
                    protocol = node.protocol,
                    outboundJson = node.outboundJson,
                    latencyMs = node.latencyMs,
                    position = node.position,
                ),
            )
            nodeIdMap[node.id] = newId
        }

        val settings = payload.settings.copy(
            searchEngineId = remapSearchEngineId(
                payload.settings.searchEngineId,
                engineIdMap,
                replaceExisting,
                oldEngineIds,
            ),
            proxy = payload.settings.proxy.copy(
                selectedNodeId = payload.settings.proxy.selectedNodeId?.let { old ->
                    nodeIdMap[old] ?: old.takeIf { !replaceExisting && old in oldNodeIds }
                },
            ),
            location = payload.settings.location.copy(
                activeProfileId = payload.settings.location.activeProfileId?.let { old ->
                    profileIdMap[old] ?: old.takeIf { !replaceExisting && old in oldProfileIds }
                },
            ),
        )

        return BackupRestoreResult(
            settings = settings,
            siteSettings = restoredSites,
            addedFilters = addedFilters,
            removedFilterIds = if (replaceExisting) oldFilterIds else emptyList(),
        )
    }

    private fun remapSearchEngineId(
        oldId: Long,
        idMap: Map<Long, Long>,
        replaceExisting: Boolean,
        oldCustomIds: List<Long>,
    ): Long {
        if (oldId in 0L..5L) return oldId
        return idMap[oldId]
            ?: oldId.takeIf { !replaceExisting && oldId in oldCustomIds }
            ?: 0L
    }

    private fun PermissionPolicy.safePermission(): PermissionPolicy =
        runCatching { PermissionPolicy.valueOf(name) }.getOrDefault(PermissionPolicy.Ask)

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
}
