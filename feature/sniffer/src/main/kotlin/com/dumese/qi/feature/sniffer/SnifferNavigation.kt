package com.dumese.qi.feature.sniffer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.designsystem.theme.QiTheme
import com.dumese.qi.core.download.DownloadFileNameResolver
import com.dumese.qi.core.download.DownloadManager
import com.dumese.qi.core.download.HlsDownloader
import com.dumese.qi.core.model.HlsVariant
import com.dumese.qi.core.model.NewDownloadRequest
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.ResourceType
import com.dumese.qi.core.model.SniffedResource
import com.dumese.qi.core.proxy.ProxyController
import com.dumese.qi.core.sniffer.ResourceClassifier
import com.dumese.qi.core.sniffer.ResourceSniffer
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.QiListItemCard
import com.dumese.qi.core.ui.component.QiSnackbarHost
import com.dumese.qi.core.ui.component.QiStatusBadge
import com.dumese.qi.core.ui.component.QiStatusTone
import com.dumese.qi.core.ui.component.QiTopAppBar
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.qiMaxContentWidth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

@Serializable
data object SnifferNavKey : NavKey

@Serializable
data class PlayerNavKey(
    val url: String,
    val referer: String = "",
    val title: String = "",
    val headersJson: String = "{}",
    val isIncognito: Boolean = false,
    val userAgent: String = "",
    val isAudio: Boolean = false,
    val isLive: Boolean = false,
) : NavKey

fun EntryProviderScope<NavKey>.snifferEntries(
    onBack: () -> Unit = {},
    onOpenPlayer: (PlayerNavKey) -> Unit = { _ -> },
    onOpenDownloads: () -> Unit = {},
) {
    entry<SnifferNavKey> {
        SnifferRoute(
            onBack = onBack,
            onOpenPlayer = onOpenPlayer,
            onOpenDownloads = onOpenDownloads,
        )
    }
    entry<PlayerNavKey> { key ->
        MediaPlayerRoute(
            key = key,
            onBack = onBack,
            onOpenDownloads = onOpenDownloads,
        )
    }
}

data class SnifferUiState(
    val filter: ResourceType? = null,
    val allResources: List<SniffedResource> = emptyList(),
    val filtered: List<SniffedResource> = emptyList(),
    val defaultThreads: Int = 4,
    val isProxyActive: Boolean = false,
    val isIncognito: Boolean = false,
    val activeUserAgent: String = "",
)

@kotlin.OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SnifferViewModel @Inject constructor(
    val okHttpClient: OkHttpClient,
    private val tabManager: TabManager,
    private val sniffer: ResourceSniffer,
    private val downloadManager: DownloadManager,
    private val userSettingsRepository: UserSettingsRepository,
    private val proxyController: ProxyController,
) : ViewModel() {

    private val filter = MutableStateFlow<ResourceType?>(null)

    val uiState: StateFlow<SnifferUiState> = combine(
        tabManager.activeTabId.flatMapLatest { tabId -> sniffer.observeResources(tabId) },
        filter,
        userSettingsRepository.userSettings,
        proxyController.status,
        tabManager.activeTabState,
    ) { resources, activeFilter, settings, proxyStatus, activeTab ->
        val proxyActive = proxyStatus.runtimeState == ProxyRuntimeState.Running &&
            proxyStatus.mode != ProxyMode.Direct
        SnifferUiState(
            filter = activeFilter,
            allResources = resources,
            filtered = if (activeFilter == null) resources else resources.filter { it.type == activeFilter },
            defaultThreads = settings.downloadThreads.coerceIn(1, 16),
            isProxyActive = proxyActive,
            isIncognito = activeTab.isIncognito,
            activeUserAgent = tabManager.getActiveUserAgent(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SnifferUiState(),
    )

    fun setFilter(type: ResourceType?) {
        filter.value = type
    }

    fun downloadResource(
        resource: SniffedResource,
        fileName: String,
        threadCount: Int,
        selectedVariant: HlsVariant?,
        onStarted: () -> Unit,
    ) {
        viewModelScope.launch {
            val isIncognito = tabManager.activeTabState.value.isIncognito
            val cookie = tabManager.getCookiesForUrl(resource.url, isIncognito)
            val ua = tabManager.getActiveUserAgent()
            val headers = buildMap {
                putAll(resource.requestHeaders)
                if (resource.referer.isNotBlank()) put("Referer", resource.referer)
                if (cookie.isNotBlank() && keys.none { it.equals("Cookie", ignoreCase = true) }) {
                    put("Cookie", cookie)
                }
                if (ua.isNotBlank() && keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    put("User-Agent", ua)
                }
                if (selectedVariant != null) put(HlsDownloader.HEADER_SELECTED_VARIANT, selectedVariant.url)
            }
            val safeName = DownloadFileNameResolver.sanitize(
                fileName.ifBlank { ResourceClassifier.extractDisplayName(resource.url) },
            )
            downloadManager.enqueue(
                NewDownloadRequest(
                    url = resource.url,
                    suggestedFileName = safeName,
                    mimeType = resource.mime,
                    contentLength = resource.size,
                    headers = headers,
                    threadCount = threadCount.coerceIn(1, 16),
                    isIncognito = isIncognito,
                ),
            )
            onStarted()
        }
    }

    suspend fun loadBitmap(resource: SniffedResource, maxDimPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (maxDimPx <= 200) {
            SnifferThumbCache.get(resource.url)?.let { return@withContext it }
        }
        runCatching {
            val reqBuilder = Request.Builder().url(resource.url)
            resource.requestHeaders.forEach { (k, v) ->
                if (v.isNotBlank() && !k.equals("Host", ignoreCase = true) && !k.equals("Content-Length", ignoreCase = true)) {
                    reqBuilder.header(k, v)
                }
            }
            if (resource.referer.isNotBlank()) reqBuilder.header("Referer", resource.referer)
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body.bytes()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > maxDimPx * 2 || bounds.outHeight / sample > maxDimPx * 2) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)?.also { bmp ->
                    if (maxDimPx <= 200 && !tabManager.activeTabState.value.isIncognito) {
                        SnifferThumbCache.put(resource.url, bmp)
                    }
                }
            }
        }.getOrNull()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SnifferRoute(
    onBack: () -> Unit,
    onOpenPlayer: (PlayerNavKey) -> Unit,
    onOpenDownloads: () -> Unit,
    viewModel: SnifferViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var downloadCandidate by remember { mutableStateOf<SniffedResource?>(null) }
    var previewImage by remember { mutableStateOf<SniffedResource?>(null) }

    val copiedText = stringResource(R.string.sniffer_copied)
    val startedText = stringResource(R.string.sniffer_download_started)
    val viewDownloadsText = stringResource(R.string.sniffer_view_downloads)

    fun openPreview(res: SniffedResource, name: String) {
        if (res.type == ResourceType.Image) {
            previewImage = res
        } else {
            val headersJson = runCatching {
                Json.encodeToString(res.requestHeaders)
            }.getOrDefault("{}")
            onOpenPlayer(
                PlayerNavKey(
                    url = res.url,
                    referer = res.referer,
                    title = name,
                    headersJson = headersJson,
                    isIncognito = uiState.isIncognito,
                    userAgent = uiState.activeUserAgent,
                    isAudio = res.type == ResourceType.Audio,
                    isLive = res.isLive,
                ),
            )
        }
    }

    QiTheme(incognito = uiState.isIncognito) {
        val pageBackground = MaterialTheme.qiListBackdrop
        val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = pageBackground,
            snackbarHost = { QiSnackbarHost(snackbarHostState) },
            topBar = {
                QiTopAppBar(
                    scrollBehavior = scrollBehavior,
                    title = { Text(stringResource(R.string.sniffer_title, uiState.allResources.size)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.sniffer_back),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
            ) {
                LazyRow(
                    modifier = Modifier.qiMaxContentWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = uiState.filter == null,
                            onClick = { viewModel.setFilter(null) },
                            label = {
                                Text(
                                    text = stringResource(R.string.sniffer_filter_all_count, uiState.allResources.size),
                                    style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                                )
                            },
                        )
                    }
                    val counts = uiState.allResources.groupingBy { it.type }.eachCount()
                    ResourceType.entries.forEach { type ->
                        item {
                            val label = when (type) {
                                ResourceType.Video -> stringResource(R.string.sniffer_filter_video, counts[type] ?: 0)
                                ResourceType.Audio -> stringResource(R.string.sniffer_filter_audio, counts[type] ?: 0)
                                ResourceType.Image -> stringResource(R.string.sniffer_filter_image, counts[type] ?: 0)
                                ResourceType.M3U8 -> stringResource(R.string.sniffer_filter_m3u8, counts[type] ?: 0)
                            }
                            FilterChip(
                                selected = uiState.filter == type,
                                onClick = { viewModel.setFilter(type) },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                                    )
                                },
                            )
                        }
                    }
                }

                if (uiState.filtered.isEmpty()) {
                    QiEmptyState(
                        title = stringResource(R.string.sniffer_empty),
                        icon = Icons.Rounded.Sensors,
                        description = stringResource(R.string.sniffer_empty_desc),
                        modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            top = 8.dp,
                            bottom = innerPadding.calculateBottomPadding() + 28.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .qiMaxContentWidth()
                            .fillMaxSize(),
                    ) {
                        itemsIndexed(items = uiState.filtered, key = { _, it -> it.url }) { idx, res ->
                            val name = remember(res.url) { ResourceClassifier.extractDisplayName(res.url) }
                            val typeLabel = localizedResourceType(res.type)
                            val liveLabel = stringResource(R.string.sniffer_live_badge)
                            var showMenu by remember(res.url) { mutableStateOf(false) }
                            QiListItemCard(
                                position = chromeCardPosition(idx, uiState.filtered.size),
                                modifier = Modifier.animateItem(),
                                minHeight = 64.dp,
                                contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                onClick = { openPreview(res, name) },
                                leading = {
                                    SnifferLeadingMedia(
                                        resource = res,
                                        loadThumbnail = { viewModel.loadBitmap(res, maxDimPx = 144) },
                                    )
                                },
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        FilledTonalIconButton(
                                            enabled = !res.isProtected && !res.isLive,
                                            onClick = { downloadCandidate = res },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = stringResource(
                                                    if (res.isLive) R.string.sniffer_live_no_download
                                                    else R.string.sniffer_download,
                                                ),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        Box {
                                            IconButton(onClick = { showMenu = true }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreVert,
                                                    contentDescription = stringResource(R.string.sniffer_more_options),
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                            ChromePopupMenu(
                                                expanded = showMenu,
                                                onDismissRequest = { showMenu = false },
                                                minWidth = 176.dp,
                                            ) {
                                                ChromePopupMenuItem(
                                                    text = stringResource(R.string.sniffer_preview),
                                                    leadingIcon = Icons.Rounded.PlayArrow,
                                                    onClick = {
                                                        showMenu = false
                                                        openPreview(res, name)
                                                    },
                                                )
                                                ChromePopupMenuItem(
                                                    text = stringResource(R.string.sniffer_copy),
                                                    leadingIcon = Icons.Rounded.ContentCopy,
                                                    onClick = {
                                                        showMenu = false
                                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                        cm?.setPrimaryClip(ClipData.newPlainText("URL", res.url))
                                                        scope.launch { snackbarHostState.showSnackbar(copiedText) }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                },
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = buildString {
                                    append(typeLabel)
                                    if (res.size > 0L) append(" · ${formatResourceSize(res.size)}")
                                    if (res.variants.isNotEmpty()) {
                                        val labels = res.variants.mapNotNull { it.resolution.ifBlank { null } }.distinct()
                                        if (labels.isNotEmpty()) append(" · ${labels.joinToString(" / ")}")
                                    }
                                }
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (res.isProtected || res.isLive) {
                                    Row(
                                        modifier = Modifier.padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (res.isProtected) {
                                            QiStatusBadge(
                                                text = stringResource(R.string.sniffer_protected),
                                                tone = QiStatusTone.Danger,
                                            )
                                        }
                                        if (res.isLive) {
                                            QiStatusBadge(
                                                text = liveLabel,
                                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        downloadCandidate?.let { res ->
            SnifferDownloadDialog(
                resource = res,
                defaultThreads = uiState.defaultThreads,
                isProxyActive = uiState.isProxyActive,
                onConfirm = { name, threads, variant ->
                    downloadCandidate = null
                    viewModel.downloadResource(res, name, threads, variant) {
                        scope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = startedText,
                                actionLabel = viewDownloadsText,
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                onOpenDownloads()
                            }
                        }
                    }
                },
                onDismiss = { downloadCandidate = null },
            )
        }

        previewImage?.let { img ->
            ImagePreviewDialog(
                resource = img,
                loadFullImage = { viewModel.loadBitmap(img, maxDimPx = 1440) },
                onDownload = {
                    previewImage = null
                    downloadCandidate = img
                },
                onCopy = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("URL", img.url))
                    scope.launch { snackbarHostState.showSnackbar(copiedText) }
                },
                onDismiss = { previewImage = null },
            )
        }
    }
}
