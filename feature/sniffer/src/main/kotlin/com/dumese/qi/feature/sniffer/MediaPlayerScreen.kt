package com.dumese.qi.feature.sniffer

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.designsystem.theme.QiTheme
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.download.DownloadFileNameResolver
import com.dumese.qi.core.download.DownloadManager
import com.dumese.qi.core.model.NewDownloadRequest
import com.dumese.qi.core.sniffer.ResourceClassifier
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiModalBottomSheet
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class PlayerViewModel @Inject constructor(
    val okHttpClient: OkHttpClient,
    private val tabManager: TabManager,
    private val downloadManager: DownloadManager,
    userSettingsRepository: UserSettingsRepository,
) : ViewModel() {

    val defaultThreads: StateFlow<Int> = userSettingsRepository.userSettings
        .combine(MutableStateFlow(Unit)) { settings, _ -> settings.downloadThreads.coerceIn(1, 16) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 4,
        )

    fun resolvePlaybackHeaders(key: PlayerNavKey): Map<String, String> {
        val decoded = runCatching {
            Json.decodeFromString<Map<String, String>>(key.headersJson)
        }.getOrDefault(emptyMap())
        val cookie = tabManager.getCookiesForUrl(key.url, key.isIncognito)
        val ua = key.userAgent.ifBlank { tabManager.getActiveUserAgent() }
        return buildMap {
            decoded.forEach { (k, v) ->
                if (v.isNotBlank() && !k.equals("Host", ignoreCase = true) && !k.equals("Content-Length", ignoreCase = true)) {
                    put(k, v)
                }
            }
            if (key.referer.isNotBlank()) put("Referer", key.referer)
            if (cookie.isNotBlank() && keys.none { it.equals("Cookie", ignoreCase = true) }) {
                put("Cookie", cookie)
            }
            if (ua.isNotBlank() && keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                put("User-Agent", ua)
            }
        }
    }

    fun downloadCurrent(key: PlayerNavKey, fileName: String, threads: Int, onDone: () -> Unit) {
        viewModelScope.launch {
            val headers = resolvePlaybackHeaders(key)
            val safeName = DownloadFileNameResolver.sanitize(
                fileName.ifBlank { key.title.ifBlank { ResourceClassifier.extractDisplayName(key.url) } },
            )
            downloadManager.enqueue(
                NewDownloadRequest(
                    url = key.url,
                    suggestedFileName = safeName,
                    headers = headers,
                    threadCount = threads.coerceIn(1, 16),
                    isIncognito = key.isIncognito,
                ),
            )
            onDone()
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun MediaPlayerRoute(
    key: PlayerNavKey,
    onBack: () -> Unit,
    onOpenDownloads: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val window = activity?.window
    val localView = LocalView.current
    val configuration = LocalConfiguration.current
    val defaultThreads by viewModel.defaultThreads.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var speed by remember { mutableFloatStateOf(1f) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var controlsVisible by remember { mutableStateOf(true) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var showResizeLabel by remember { mutableStateOf(false) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    var isLandscape by remember {
        mutableStateOf(configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }

    val startedText = stringResource(R.string.sniffer_download_started)
    val viewDownloadsText = stringResource(R.string.sniffer_view_downloads)

    // 沉浸式全屏并保留进入前屏幕方向
    DisposableEffect(window, activity) {
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, localView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity?.requestedOrientation = prevOrientation
            }
        } else {
            onDispose {
                activity?.requestedOrientation = prevOrientation
            }
        }
    }

    LaunchedEffect(configuration.orientation) {
        isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    LaunchedEffect(showResizeLabel) {
        if (showResizeLabel) {
            delay(1200L)
            showResizeLabel = false
        }
    }

    val player = remember(key.url, key.referer, key.headersJson, key.isIncognito, key.userAgent) {
        val props = viewModel.resolvePlaybackHeaders(key)
        val dataSourceFactory = OkHttpDataSource.Factory(viewModel.okHttpClient).apply {
            if (props.isNotEmpty()) setDefaultRequestProperties(props)
        }
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(key.url))
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playerError = error.localizedMessage ?: error.errorCodeName
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    playerError = null
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    QiTheme(incognito = key.isIncognito) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        this.player = player
                        this.resizeMode = resizeMode
                        setControllerVisibilityListener(
                            PlayerView.ControllerVisibilityListener { visibility ->
                                controlsVisible = visibility == View.VISIBLE
                            },
                        )
                    }
                },
                update = { view ->
                    view.resizeMode = resizeMode
                },
            )

            if (key.isAudio && playerError == null) {
                Icon(
                    imageVector = Icons.Rounded.Audiotrack,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(72.dp),
                )
            }

            playerError?.let { errorMsg ->
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.sniffer_player_error),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            playerError = null
                            player.prepare()
                            player.playWhenReady = true
                        },
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.sniffer_retry))
                    }
                }
            }

            AnimatedVisibility(
                visible = showResizeLabel,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center),
            ) {
                val modeLabel = when (resizeMode) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> stringResource(R.string.sniffer_resize_zoom)
                    AspectRatioFrameLayout.RESIZE_MODE_FILL -> stringResource(R.string.sniffer_resize_fill)
                    else -> stringResource(R.string.sniffer_resize_fit)
                }
                Surface(
                    shape = QiShapes.Tile,
                    color = Color.Black.copy(alpha = 0.7f),
                ) {
                    Text(
                        text = modeLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = controlsVisible || playerError != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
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
                        text = key.title.ifBlank { key.url },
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
                            showResizeLabel = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AspectRatio,
                            contentDescription = stringResource(R.string.sniffer_aspect_ratio),
                            tint = Color.White,
                        )
                    }
                    IconButton(
                        onClick = {
                            val nextLandscape = !isLandscape
                            isLandscape = nextLandscape
                            activity?.requestedOrientation = if (nextLandscape) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenRotation,
                            contentDescription = stringResource(R.string.sniffer_rotate_screen),
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = { showDownloadDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.sniffer_download),
                            tint = Color.White,
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 64.dp),
            )
        }

        if (showDownloadDialog) {
            PlayerDownloadDialog(
                key = key,
                defaultThreads = defaultThreads,
                onConfirm = { name, threads ->
                    showDownloadDialog = false
                    viewModel.downloadCurrent(key, name, threads) {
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
                onDismiss = { showDownloadDialog = false },
            )
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerDownloadDialog(
    key: PlayerNavKey,
    defaultThreads: Int,
    onConfirm: (fileName: String, threads: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var fileName by remember(key) {
        mutableStateOf(key.title.ifBlank { ResourceClassifier.extractDisplayName(key.url) })
    }
    var threadCount by remember(defaultThreads) { mutableIntStateOf(defaultThreads) }
    QiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.sniffer_download),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text(stringResource(R.string.sniffer_filename_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.sniffer_download_threads, threadCount),
                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
            )
            Slider(
                value = threadCount.toFloat(),
                onValueChange = { threadCount = it.roundToInt().coerceIn(1, 16) },
                valueRange = 1f..16f,
                steps = 14,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.sniffer_cancel))
                }
                Button(
                    enabled = fileName.isNotBlank(),
                    onClick = { onConfirm(fileName, threadCount) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.sniffer_download))
                }
            }
        }
    }
}
