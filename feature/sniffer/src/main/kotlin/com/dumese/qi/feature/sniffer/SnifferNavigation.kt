package com.dumese.qi.feature.sniffer

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.data.repository.UserSettingsRepository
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
import com.dumese.qi.core.ui.component.QiEmptyState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import javax.inject.Inject
import kotlin.math.roundToInt

@Serializable
data object SnifferNavKey : NavKey

@Serializable
data class PlayerNavKey(
    val url: String,
    val referer: String = "",
    val title: String = "",
) : NavKey

fun EntryProviderScope<NavKey>.snifferEntries(
    onBack: () -> Unit = {},
    onOpenPlayer: (url: String, referer: String, title: String) -> Unit = { _, _, _ -> },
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
            url = key.url,
            referer = key.referer,
            title = key.title,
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
)

@kotlin.OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SnifferViewModel @Inject constructor(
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
    ) { resources, activeFilter, settings, proxyStatus ->
        val proxyActive = proxyStatus.runtimeState == ProxyRuntimeState.Running &&
            proxyStatus.mode != ProxyMode.Direct
        SnifferUiState(
            filter = activeFilter,
            allResources = resources,
            filtered = if (activeFilter == null) resources else resources.filter { it.type == activeFilter },
            defaultThreads = settings.downloadThreads.coerceIn(1, 16),
            isProxyActive = proxyActive,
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
            val headers = buildMap {
                putAll(resource.requestHeaders)
                if (resource.referer.isNotBlank()) put("Referer", resource.referer)
                if (selectedVariant != null) put(HlsDownloader.HEADER_SELECTED_VARIANT, selectedVariant.url)
            }
            downloadManager.enqueue(
                NewDownloadRequest(
                    url = resource.url,
                    suggestedFileName = fileName.ifBlank { ResourceClassifier.extractDisplayName(resource.url) },
                    mimeType = resource.mime,
                    contentLength = resource.size,
                    headers = headers,
                    threadCount = threadCount.coerceIn(1, 16),
                    isIncognito = tabManager.activeTabState.value.isIncognito,
                ),
            )
            onStarted()
        }
    }
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    val okHttpClient: OkHttpClient,
    private val downloadManager: DownloadManager,
    private val tabManager: TabManager,
) : ViewModel() {
    fun downloadCurrent(url: String, referer: String, title: String, onDone: () -> Unit) {
        viewModelScope.launch {
            val headers = buildMap {
                if (referer.isNotBlank()) put("Referer", referer)
            }
            downloadManager.enqueue(
                NewDownloadRequest(
                    url = url,
                    suggestedFileName = title.ifBlank { ResourceClassifier.extractDisplayName(url) },
                    headers = headers,
                    isIncognito = tabManager.activeTabState.value.isIncognito,
                ),
            )
            onDone()
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SnifferRoute(
    onBack: () -> Unit,
    onOpenPlayer: (url: String, referer: String, title: String) -> Unit,
    onOpenDownloads: () -> Unit,
    viewModel: SnifferViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var downloadCandidate by remember { mutableStateOf<SniffedResource?>(null) }

    val copiedText = stringResource(R.string.sniffer_copied)
    val startedText = stringResource(R.string.sniffer_download_started)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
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
                .padding(innerPadding),
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = uiState.filter == null,
                        onClick = { viewModel.setFilter(null) },
                        label = { Text(stringResource(R.string.sniffer_filter_all)) },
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
                            label = { Text(label) },
                        )
                    }
                }
            }

            if (uiState.filtered.isEmpty()) {
                QiEmptyState(title = stringResource(R.string.sniffer_empty))
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(items = uiState.filtered, key = { it.url }) { res ->
                        val name = remember(res.url) { ResourceClassifier.extractDisplayName(res.url) }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = when (res.type) {
                                        ResourceType.M3U8 -> Icons.Rounded.LiveTv
                                        ResourceType.Video -> Icons.Rounded.Videocam
                                        ResourceType.Audio -> Icons.Rounded.Audiotrack
                                        ResourceType.Image -> Icons.Rounded.Image
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = buildString {
                                        append(res.type.name)
                                        if (res.size > 0L) append(" · ${formatResourceSize(res.size)}")
                                        if (res.variants.isNotEmpty()) {
                                            val labels = res.variants.mapNotNull { it.resolution.ifBlank { null } }.distinct()
                                            if (labels.isNotEmpty()) append(" · ${labels.joinToString(" / ")}")
                                        }
                                        if (res.isLive) append(" · LIVE")
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (res.isProtected) {
                                        AssistChip(
                                            onClick = {},
                                            label = { Text(stringResource(R.string.sniffer_protected)) },
                                        )
                                    }
                                }
                                if (res.type != ResourceType.Image) {
                                    IconButton(
                                        onClick = { onOpenPlayer(res.url, res.referer, name) },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = stringResource(R.string.sniffer_preview),
                                        )
                                    }
                                }
                                IconButton(
                                    enabled = !res.isProtected && !res.isLive,
                                    onClick = { downloadCandidate = res },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = stringResource(R.string.sniffer_download),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("URL", res.url))
                                        scope.launch { snackbarHostState.showSnackbar(copiedText) }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = stringResource(R.string.sniffer_copy),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    downloadCandidate?.let { res ->
        var fileName by remember(res) { mutableStateOf(ResourceClassifier.extractDisplayName(res.url)) }
        var threadCount by remember(res) { mutableIntStateOf(uiState.defaultThreads) }
        var selectedVariant by remember(res) { mutableStateOf(res.variants.firstOrNull()) }

        AlertDialog(
            onDismissRequest = { downloadCandidate = null },
            title = { Text(stringResource(R.string.sniffer_download)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (res.variants.isNotEmpty()) {
                        res.variants.forEach { variant ->
                            val label = buildString {
                                append(variant.resolution.ifBlank { "Stream" })
                                if (variant.bandwidth > 0L) append(" (${variant.bandwidth / 1000} kbps)")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedVariant = variant }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selectedVariant?.url == variant.url,
                                    onClick = { selectedVariant = variant },
                                )
                                Text(label)
                            }
                        }
                    }
                    Text(stringResource(R.string.sniffer_download_threads, threadCount))
                    Slider(
                        value = threadCount.toFloat(),
                        onValueChange = { threadCount = it.roundToInt().coerceIn(1, 16) },
                        valueRange = 1f..16f,
                        steps = 14,
                    )
                    if (uiState.isProxyActive) {
                        Text(
                            text = stringResource(R.string.sniffer_via_proxy),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        downloadCandidate = null
                        viewModel.downloadResource(res, fileName, threadCount, selectedVariant) {
                            scope.launch {
                                snackbarHostState.showSnackbar(startedText)
                                onOpenDownloads()
                            }
                        }
                    },
                ) { Text(stringResource(R.string.sniffer_download)) }
            },
            dismissButton = {
                TextButton(onClick = { downloadCandidate = null }) {
                    Text(stringResource(R.string.sniffer_cancel))
                }
            },
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun MediaPlayerRoute(
    url: String,
    referer: String,
    title: String,
    onBack: () -> Unit,
    onOpenDownloads: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var speed by remember { mutableFloatStateOf(1f) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var isLandscape by remember { mutableStateOf(false) }

    val player = remember(url, referer) {
        val cookie = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
        val ua = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("")
        val props = buildMap {
            if (referer.isNotBlank()) put("Referer", referer)
            if (cookie.isNotBlank()) put("Cookie", cookie)
            if (ua.isNotBlank()) put("User-Agent", ua)
        }
        val dataSourceFactory = OkHttpDataSource.Factory(viewModel.okHttpClient).apply {
            if (props.isNotEmpty()) setDefaultRequestProperties(props)
        }
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(url))
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(player) {
        onDispose {
            player.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    this.player = player
                    this.resizeMode = resizeMode
                }
            },
            update = { view ->
                view.resizeMode = resizeMode
            },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.sniffer_back),
                    tint = Color.White,
                )
            }
            Text(
                text = title.ifBlank { url },
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box {
                IconButton(onClick = { showSpeedMenu = true }) {
                    Icon(Icons.Rounded.Speed, contentDescription = "${speed}x", tint = Color.White)
                }
                ChromePopupMenu(
                    expanded = showSpeedMenu,
                    onDismissRequest = { showSpeedMenu = false },
                    minWidth = 128.dp,
                ) {
                    listOf(0.5f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                        ChromePopupMenuItem(
                            text = "${s}x",
                            tint = if (speed == s) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            onClick = {
                                speed = s
                                player.setPlaybackSpeed(s)
                                showSpeedMenu = false
                            },
                        )
                    }
                }
            }
            IconButton(
                onClick = {
                    resizeMode = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
            ) {
                Icon(Icons.Rounded.AspectRatio, contentDescription = null, tint = Color.White)
            }
            IconButton(
                onClick = {
                    isLandscape = !isLandscape
                    activity?.requestedOrientation = if (isLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                },
            ) {
                Icon(Icons.Rounded.ScreenRotation, contentDescription = null, tint = Color.White)
            }
            IconButton(
                onClick = {
                    viewModel.downloadCurrent(url, referer, title) { onOpenDownloads() }
                },
            ) {
                Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.sniffer_download), tint = Color.White)
            }
        }
    }
}

private fun formatResourceSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024f * 1024f))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024f)
    else -> "$bytes B"
}
