package com.dumese.qi

import android.app.Activity
import android.app.SearchManager
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.dumese.qi.core.designsystem.component.QiLogo
import com.dumese.qi.core.ui.component.FaviconProvider
import com.dumese.qi.core.ui.component.LocalFaviconProvider
import com.dumese.qi.core.ui.component.LocalFaviconVersion
import com.dumese.qi.core.ui.component.LocalInPictureInPictureMode
import com.dumese.qi.core.ui.component.SiteFavicon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.dumese.qi.core.ui.motion.LocalTabSwitcherTransition
import com.dumese.qi.core.ui.motion.QiTabCardDefaults
import com.dumese.qi.core.ui.motion.TabSwitcherTransitionController
import com.dumese.qi.core.ui.motion.TabTransitionSpec
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.data.repository.SearchEngineRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.designsystem.theme.LocalQiThemeConfig
import com.dumese.qi.core.designsystem.theme.QiTheme
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.download.DownloadManager
import com.dumese.qi.core.download.DownloadService
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.ThemeMode
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.feature.bookmarks.BookmarksNavKey
import com.dumese.qi.feature.bookmarks.bookmarksEntries
import com.dumese.qi.feature.browser.BrowserNavKey
import com.dumese.qi.feature.browser.browserEntries
import com.dumese.qi.feature.downloads.DownloadsNavKey
import com.dumese.qi.feature.downloads.downloadsEntries
import com.dumese.qi.feature.history.HistoryNavKey
import com.dumese.qi.feature.history.historyEntries
import com.dumese.qi.feature.location.LocationNavKey
import com.dumese.qi.feature.location.MapPickerNavKey
import com.dumese.qi.feature.location.locationEntries
import com.dumese.qi.feature.proxy.ProxyNavKey
import com.dumese.qi.feature.proxy.proxyEntries
import com.dumese.qi.feature.settings.FilterListsNavKey
import com.dumese.qi.feature.settings.SettingsNavKey
import com.dumese.qi.feature.settings.SiteSettingsNavKey
import com.dumese.qi.feature.settings.settingsEntries
import com.dumese.qi.feature.sniffer.PlayerNavKey
import com.dumese.qi.feature.sniffer.SnifferNavKey
import com.dumese.qi.feature.sniffer.snifferEntries
import com.dumese.qi.feature.tabs.TabsNavKey
import com.dumese.qi.feature.tabs.tabsEntries
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private sealed interface PendingAppIntent {
    data class OpenUrl(val url: String) : PendingAppIntent
    data class SearchQuery(val query: String) : PendingAppIntent
    data object OpenDownloads : PendingAppIntent
    data object NewTab : PendingAppIntent
    data object NewIncognitoTab : PendingAppIntent
    data object QuickSearch : PendingAppIntent
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var tabManager: TabManager

    @Inject
    lateinit var userSettingsRepository: UserSettingsRepository

    @Inject
    lateinit var searchEngineRepository: SearchEngineRepository

    @Inject
    lateinit var downloadManager: DownloadManager

    private val pendingIntentEvent = MutableStateFlow<PendingAppIntent?>(null)
    private val inPictureInPictureState = MutableStateFlow(false)
    private val incognitoLockedState = MutableStateFlow(false)
    @Volatile
    private var incognitoLockEnabledSnapshot: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            dispatchExternalIntent(intent)
        }
        setContent {
            val settings by userSettingsRepository.userSettings
                .collectAsStateWithLifecycle(initialValue = UserSettings())
            val activeTab by tabManager.activeTabState.collectAsStateWithLifecycle()
            val incognitoCount by tabManager.incognitoTabCount.collectAsStateWithLifecycle()
            val pendingIntent by pendingIntentEvent.collectAsStateWithLifecycle()
            val inPipMode by inPictureInPictureState.collectAsStateWithLifecycle()
            val incognitoLocked by incognitoLockedState.collectAsStateWithLifecycle()
            var tabSwitcherIncognitoVisible by remember { mutableStateOf(false) }

            LaunchedEffect(settings.incognitoLockEnabled, incognitoCount) {
                incognitoLockEnabledSnapshot = settings.incognitoLockEnabled
                if (!settings.incognitoLockEnabled || incognitoCount <= 0) {
                    incognitoLockedState.value = false
                }
            }
            LaunchedEffect(settings.themeMode) {
                AppCompatDelegate.setDefaultNightMode(
                    when {
                        settings.themeMode == ThemeMode.Dark -> AppCompatDelegate.MODE_NIGHT_YES
                        settings.themeMode == ThemeMode.Light -> AppCompatDelegate.MODE_NIGHT_NO
                        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    },
                )
            }
            val darkTheme = when (settings.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            // 在整个单 Activity 导航栈维度维护 FLAG_SECURE，避免无痕跳转嗅探/播放器时失防截屏
            val shouldSecureWindow = settings.incognitoSecureFlag &&
                (activeTab.isIncognito || tabSwitcherIncognitoVisible)
            LaunchedEffect(shouldSecureWindow) {
                if (shouldSecureWindow) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            QiTheme(darkTheme = darkTheme, dynamicColor = settings.dynamicColor) {
                CompositionLocalProvider(LocalInPictureInPictureMode provides inPipMode) {
                    QiApp(
                        tabManager = tabManager,
                        activeTabIsIncognito = activeTab.isIncognito,
                        bottomToolbar = settings.bottomToolbar,
                        incognitoLocked = incognitoLocked,
                        tabSwitcherIncognitoVisible = tabSwitcherIncognitoVisible,
                        pendingIntent = pendingIntent,
                        onConsumePendingIntent = { pendingIntentEvent.value = null },
                        onTabSwitcherIncognitoVisibleChanged = { tabSwitcherIncognitoVisible = it },
                        onUnlockIncognito = { incognitoLockedState.value = false },
                    )
                }
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPictureInPictureState.value = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchExternalIntent(intent)
    }

    private fun dispatchExternalIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(DownloadService.EXTRA_OPEN_DOWNLOADS, false)) {
            pendingIntentEvent.value = PendingAppIntent.OpenDownloads
            return
        }
        when (intent.action) {
            IncognitoSessionNotification.ACTION_CLOSE_ALL_INCOGNITO -> {
                tabManager.closeAllTabs(isIncognito = true)
                incognitoLockedState.value = false
                lifecycleScope.launch {
                    downloadManager.clearIncognitoRecords()
                }
                IncognitoSessionNotification.sync(this, 0)
            }
            ACTION_NEW_TAB -> pendingIntentEvent.value = PendingAppIntent.NewTab
            ACTION_NEW_INCOGNITO_TAB -> pendingIntentEvent.value = PendingAppIntent.NewIncognitoTab
            ACTION_QUICK_SEARCH -> pendingIntentEvent.value = PendingAppIntent.QuickSearch
            Intent.ACTION_VIEW -> {
                val url = intent.dataString?.trim().orEmpty()
                if (UrlResolver.isHttpOrHttpsUrl(url)) {
                    pendingIntentEvent.value = PendingAppIntent.OpenUrl(url)
                }
            }
            Intent.ACTION_WEB_SEARCH -> {
                val query = intent.getStringExtra(SearchManager.QUERY)?.trim()
                    ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                    ?: return
                if (query.isNotEmpty()) {
                    pendingIntentEvent.value = PendingAppIntent.SearchQuery(query)
                }
            }
            Intent.ACTION_SEND -> {
                if (intent.type?.startsWith("text/") != true) return
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                if (text.isEmpty()) return
                val urlMatch = SHARED_URL_REGEX.find(text)?.value
                if (urlMatch != null && UrlResolver.isHttpOrHttpsUrl(urlMatch)) {
                    pendingIntentEvent.value = PendingAppIntent.OpenUrl(urlMatch)
                } else {
                    pendingIntentEvent.value = PendingAppIntent.SearchQuery(text)
                }
            }
        }
    }

    private fun openExternalSearch(query: String) {
        lifecycleScope.launch {
            val settings = userSettingsRepository.userSettings.first()
            val engines = searchEngineRepository.getAll()
            val engine = engines.firstOrNull { it.id == settings.searchEngineId }
                ?: SearchEngine.defaultForLocale()
            val current = tabManager.activeTabState.value
            if (!current.isIncognito && current.isNewTab) {
                tabManager.loadInput(query, engine)
            } else {
                tabManager.createTab(isIncognito = false, select = true)
                tabManager.loadInput(query, engine)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        tabManager.onAppForeground()
    }

    override fun onResume() {
        super.onResume()
        IncognitoSessionNotification.sync(this, tabManager.incognitoTabCount.value)
    }

    override fun onStop() {
        super.onStop()
        if (incognitoLockEnabledSnapshot &&
            tabManager.incognitoTabCount.value > 0 &&
            canAuthenticateIncognitoLock(this)
        ) {
            incognitoLockedState.value = true
        }
        tabManager.onAppBackground()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            tabManager.onTrimMemory()
        }
    }

    companion object {
        private val SHARED_URL_REGEX = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
        const val ACTION_NEW_TAB = "com.dumese.qi.action.NEW_TAB"
        const val ACTION_NEW_INCOGNITO_TAB = "com.dumese.qi.action.NEW_INCOGNITO_TAB"
        const val ACTION_QUICK_SEARCH = "com.dumese.qi.action.QUICK_SEARCH"
    }

    internal fun handlePendingSearch(query: String) {
        openExternalSearch(query)
    }
}

@Composable
private fun QiApp(
    tabManager: TabManager,
    activeTabIsIncognito: Boolean,
    bottomToolbar: Boolean,
    incognitoLocked: Boolean,
    tabSwitcherIncognitoVisible: Boolean,
    pendingIntent: PendingAppIntent?,
    onConsumePendingIntent: () -> Unit,
    onTabSwitcherIncognitoVisibleChanged: (Boolean) -> Unit,
    onUnlockIncognito: () -> Unit,
) {
    val backStack = rememberNavBackStack(BrowserNavKey)
    val tabTransition = remember { TabSwitcherTransitionController() }
    var quickSearchToken by remember { mutableIntStateOf(0) }
    val faviconVersion by tabManager.faviconVersion.collectAsStateWithLifecycle()
    val faviconProvider = remember(tabManager) {
        FaviconProvider { url, isIncognito -> tabManager.loadFavicon(url, isIncognito) }
    }
    val popBack: () -> Unit = {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val rootView = LocalView.current
    val currentRoute = backStack.lastOrNull()
    val appDarkTheme = LocalQiThemeConfig.current.darkTheme == true
    val isStandardThemedRoute = currentRoute != BrowserNavKey &&
        currentRoute != TabsNavKey &&
        currentRoute != SnifferNavKey &&
        currentRoute !is PlayerNavKey

    // 从网页主题色或无痕浏览器页跳转至二级页时，按应用主题即时恢复系统栏图标明暗
    LaunchedEffect(currentRoute, appDarkTheme) {
        if (isStandardThemedRoute) {
            val window = (context as? Activity)?.window ?: return@LaunchedEffect
            val controller = WindowCompat.getInsetsController(window, rootView)
            controller.isAppearanceLightStatusBars = !appDarkTheme
            controller.isAppearanceLightNavigationBars = !appDarkTheme
        }
    }

    LaunchedEffect(pendingIntent) {
        val event = pendingIntent ?: return@LaunchedEffect
        when (event) {
            is PendingAppIntent.OpenUrl -> {
                while (backStack.size > 1) {
                    backStack.removeLastOrNull()
                }
                val current = tabManager.activeTabState.value
                if (!current.isIncognito && current.isNewTab) {
                    tabManager.loadUrl(event.url)
                } else {
                    tabManager.createTab(url = event.url, isIncognito = false, select = true)
                }
            }
            is PendingAppIntent.SearchQuery -> {
                while (backStack.size > 1) {
                    backStack.removeLastOrNull()
                }
                (context as? MainActivity)?.handlePendingSearch(event.query)
            }
            PendingAppIntent.OpenDownloads -> {
                if (backStack.lastOrNull() != DownloadsNavKey) {
                    backStack.add(DownloadsNavKey)
                }
            }
            PendingAppIntent.NewTab -> {
                while (backStack.size > 1) backStack.removeLastOrNull()
                tabManager.createTab(isIncognito = false, select = true)
            }
            PendingAppIntent.NewIncognitoTab -> {
                while (backStack.size > 1) backStack.removeLastOrNull()
                tabManager.createTab(isIncognito = true, select = true)
            }
            PendingAppIntent.QuickSearch -> {
                while (backStack.size > 1) backStack.removeLastOrNull()
                val cur = tabManager.activeTabState.value
                if (cur.isIncognito || !cur.isNewTab) {
                    tabManager.createTab(isIncognito = false, select = true)
                }
                quickSearchToken++
            }
        }
        onConsumePendingIntent()
    }

    CompositionLocalProvider(
        LocalTabSwitcherTransition provides tabTransition,
        LocalFaviconProvider provides faviconProvider,
        LocalFaviconVersion provides faviconVersion,
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
    NavDisplay(
        backStack = backStack,
        onBack = popBack,
        transitionSpec = {
            when {
                tabTransition.activeTransition != null ||
                    targetState.key == TabsNavKey ||
                    targetState.key.toString().contains("TabsNavKey") -> {
                    EnterTransition.None togetherWith ExitTransition.None
                }
                isSubPageTransition(initialState.key, targetState.key) -> {
                    // Chrome 145 二级子页：共享 X 轴横向滑入 + 快速交叉淡化
                    (slideInHorizontally(tween(190, easing = FastOutSlowInEasing)) { it / 4 } +
                        fadeIn(tween(150, easing = FastOutSlowInEasing))) togetherWith
                        (slideOutHorizontally(tween(190, easing = FastOutSlowInEasing)) { -it / 10 } +
                            fadeOut(tween(110, easing = LinearEasing)))
                }
                else -> {
                    // Chrome 145 一级页面（设置/历史/书签/下载等）：轻微纵向抬升 + 快速淡入，底层迅速清场避免重影
                    (slideInVertically(tween(190, easing = FastOutSlowInEasing)) { it / 18 } +
                        fadeIn(tween(160, easing = FastOutSlowInEasing))) togetherWith
                        fadeOut(tween(90, easing = LinearEasing))
                }
            }
        },
        popTransitionSpec = {
            when {
                tabTransition.activeTransition != null ||
                    initialState.key == TabsNavKey ||
                    initialState.key.toString().contains("TabsNavKey") -> {
                    EnterTransition.None togetherWith ExitTransition.None
                }
                isSubPageTransition(targetState.key, initialState.key) -> {
                    (slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { -it / 10 } +
                        fadeIn(tween(140, easing = FastOutSlowInEasing))) togetherWith
                        (slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 4 } +
                            fadeOut(tween(120, easing = LinearEasing)))
                }
                else -> {
                    fadeIn(tween(120, delayMillis = 30, easing = FastOutSlowInEasing)) togetherWith
                        (slideOutVertically(tween(170, easing = FastOutSlowInEasing)) { it / 18 } +
                            fadeOut(tween(130, easing = LinearEasing)))
                }
            }
        },
        predictivePopTransitionSpec = {
            when {
                tabTransition.activeTransition != null ||
                    initialState.key == TabsNavKey ||
                    initialState.key.toString().contains("TabsNavKey") -> {
                    EnterTransition.None togetherWith ExitTransition.None
                }
                isSubPageTransition(targetState.key, initialState.key) -> {
                    (slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { -it / 10 } +
                        fadeIn(tween(140, easing = FastOutSlowInEasing))) togetherWith
                        (slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 4 } +
                            scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.94f) +
                            fadeOut(tween(130, easing = LinearEasing)))
                }
                else -> {
                    (scaleIn(tween(150, easing = FastOutSlowInEasing), initialScale = 0.97f) +
                        fadeIn(tween(130, delayMillis = 20, easing = FastOutSlowInEasing))) togetherWith
                        (scaleOut(tween(160, easing = FastOutSlowInEasing), targetScale = 0.92f) +
                            slideOutVertically(tween(160, easing = FastOutSlowInEasing)) { it / 20 } +
                            fadeOut(tween(120, easing = LinearEasing)))
                }
            }
        },
        entryProvider = entryProvider {
            browserEntries(
                isSystemBarsActive = { backStack.lastOrNull() == BrowserNavKey },
                quickSearchToken = quickSearchToken,
                onOpenTabs = { backStack.add(TabsNavKey) },
                onOpenBookmarks = { backStack.add(BookmarksNavKey) },
                onOpenHistory = { backStack.add(HistoryNavKey) },
                onOpenDownloads = { backStack.add(DownloadsNavKey) },
                onOpenSniffer = { backStack.add(SnifferNavKey) },
                onOpenProxy = { backStack.add(ProxyNavKey) },
                onOpenLocation = { backStack.add(LocationNavKey) },
                onOpenSettings = { backStack.add(SettingsNavKey) },
                onOpenSiteSettings = { backStack.add(SiteSettingsNavKey) },
            )
            tabsEntries(
                bottomToolbar = bottomToolbar,
                onClose = popBack,
                onIncognitoSectionVisibleChanged = onTabSwitcherIncognitoVisibleChanged,
            )
            bookmarksEntries(
                isIncognitoContext = activeTabIsIncognito,
                onBack = popBack,
                onOpenUrl = { url ->
                    tabManager.loadUrl(url)
                    popBack()
                },
                onOpenUrlInNewTab = { url, incognito ->
                    tabManager.createTab(url = url, isIncognito = incognito, select = true)
                    while (backStack.size > 1) {
                        backStack.removeLastOrNull()
                    }
                },
            )
            historyEntries(
                isIncognitoContext = activeTabIsIncognito,
                onBack = popBack,
                onOpenUrl = { url ->
                    tabManager.loadUrl(url)
                    popBack()
                },
                onOpenUrlInNewTab = { url, incognito ->
                    tabManager.createTab(url = url, isIncognito = incognito, select = true)
                    while (backStack.size > 1) {
                        backStack.removeLastOrNull()
                    }
                },
            )
            downloadsEntries(
                onBack = popBack,
            )
            snifferEntries(
                onBack = popBack,
                onOpenPlayer = { playerKey ->
                    backStack.add(playerKey)
                },
                onOpenDownloads = { backStack.add(DownloadsNavKey) },
            )
            proxyEntries(
                onBack = popBack,
            )
            locationEntries(
                onBack = popBack,
                onOpenMapPicker = { backStack.add(MapPickerNavKey) },
            )
            settingsEntries(
                onBack = popBack,
                onOpenProxy = { backStack.add(ProxyNavKey) },
                onOpenLocation = { backStack.add(LocationNavKey) },
                onOpenSiteSettings = { backStack.add(SiteSettingsNavKey) },
                onOpenFilterLists = { backStack.add(FilterListsNavKey) },
            )
        },
    )

    tabTransition.activeTransition?.let { spec ->
        TabSwitcherTransitionOverlay(
            spec = spec,
            controller = tabTransition,
            bottomToolbar = bottomToolbar,
            onFinished = { tabTransition.finish() },
        )
    }

    val shouldShowIncognitoLock = incognitoLocked &&
        (activeTabIsIncognito || tabSwitcherIncognitoVisible)
    if (shouldShowIncognitoLock) {
        IncognitoLockOverlay(
            onUnlocked = onUnlockIncognito,
            onSwitchToNormal = {
                if (!tabManager.switchToSection(isIncognito = false)) {
                    tabManager.createTab(isIncognito = false, select = true)
                }
                while (backStack.size > 1) {
                    backStack.removeLastOrNull()
                }
            },
        )
    }
    }
    }
}

private val ChromeTabZoomEasing = FastOutSlowInEasing

private fun isSubPageTransition(parentKey: Any, childKey: Any): Boolean {
    val parent = parentKey.toString()
    val child = childKey.toString()
    val isChildNestedSetting = childKey == SiteSettingsNavKey || childKey == FilterListsNavKey ||
        child.contains("SiteSettingsNavKey") || child.contains("FilterListsNavKey") ||
        (parent.contains("SettingsNavKey") && (child.contains("ProxyNavKey") || child.contains("LocationNavKey")))
    val isChildNestedMap = childKey == MapPickerNavKey || child.contains("MapPickerNavKey")
    val isChildNestedSniffer = childKey is PlayerNavKey || child.contains("PlayerNavKey") ||
        (parent.contains("SnifferNavKey") && child.contains("DownloadsNavKey"))
    return isChildNestedSetting || isChildNestedMap || isChildNestedSniffer
}

@Composable
private fun TabSwitcherTransitionOverlay(
    spec: TabTransitionSpec,
    controller: TabSwitcherTransitionController,
    bottomToolbar: Boolean,
    onFinished: () -> Unit,
) {
    val progress = remember(spec.token) { Animatable(0f) }

    LaunchedEffect(spec.token) {
        withFrameNanos { }
        if (spec.isShrinking) {
            withFrameNanos { }
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = when {
                    spec.isNewFromPlus -> 230
                    spec.isShrinking -> 250
                    else -> 240
                },
                easing = ChromeTabZoomEasing,
            ),
        )
        if (!spec.isShrinking) {
            // Keep opaque overlay covering the viewport until TabsRoute is actually disposed,
            // making any single-frame card flash impossible.
            spec.onMidTransition?.invoke()
            controller.awaitTabsExited()
        }
        onFinished()
    }

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val statusBarTopDp = with(density) { statusBarTopPx.toDp() }
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val headerHeightPx = with(density) { QiTabCardDefaults.HeaderHeight.toPx() }
    val t = progress.value
    val frac = if (spec.isShrinking) t else (1f - t)

    val left = spec.fullRect.left + (spec.cardRect.left - spec.fullRect.left) * frac
    val top = spec.fullRect.top + (spec.cardRect.top - spec.fullRect.top) * frac
    val right = spec.fullRect.right + (spec.cardRect.right - spec.fullRect.right) * frac
    val bottom = spec.fullRect.bottom + (spec.cardRect.bottom - spec.fullRect.bottom) * frac

    val widthDp = with(density) { (right - left).coerceAtLeast(1f).toDp() }
    val heightDp = with(density) { (bottom - top).coerceAtLeast(1f).toDp() }
    val cornerRadius = lerp(
        0.dp,
        if (spec.isNewFromPlus) {
            QiTabCardDefaults.NewTabFromPlusCornerRadius
        } else {
            QiTabCardDefaults.CornerRadius
        },
        frac,
    )
    val borderWidth = if (spec.isNewFromPlus) {
        0.dp
    } else {
        lerp(0.dp, QiTabCardDefaults.ActiveBorderWidth, frac)
    }
    // Chrome 145: 展开时蓝色卡片标题栏在第 1-2 帧快速淡出，缩小进入标签页时后半段再浮现
    val headerAlpha = when {
        spec.isNewFromPlus -> 0f
        spec.isShrinking -> ((t - 0.55f) / 0.45f).coerceIn(0f, 1f)
        else -> (1f - t / 0.28f).coerceIn(0f, 1f)
    }
    // 浏览器顶栏交叉淡化：展开时随卡片放大同步浮现，消除末尾硬切停顿感
    val browserTopBarAlpha = when {
        spec.isNewFromPlus -> ((t - 0.25f) / 0.55f).coerceIn(0f, 1f)
        spec.isShrinking -> (1f - t / 0.35f).coerceIn(0f, 1f)
        else -> ((t - 0.28f) / 0.52f).coerceIn(0f, 1f)
    }
    val cardHeaderHeightDp = with(density) { (headerHeightPx * frac).toDp() }
    val thumbInsetDp = if (spec.isNewFromPlus) 0.dp else lerp(0.dp, QiTabCardDefaults.ThumbnailInset, frac)
    val thumbCornerDp = if (spec.isNewFromPlus) 0.dp else lerp(0.dp, QiTabCardDefaults.ThumbnailCornerRadius, frac)
    val outerCardColor = if (spec.isNewFromPlus) {
        MaterialTheme.colorScheme.surface
    } else {
        androidx.compose.ui.graphics.lerp(
            MaterialTheme.colorScheme.surface,
            MaterialTheme.colorScheme.primaryContainer,
            frac,
        )
    }

    QiTheme(incognito = spec.isIncognito, syncSystemBars = false) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 与 Chrome 145 一致：缩放途中同步交叉淡化工具栏，位置跟随用户设置
            if (browserTopBarAlpha > 0.01f) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .align(if (bottomToolbar) Alignment.BottomCenter else Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(if (bottomToolbar) navBarBottomDp + 56.dp else statusBarTopDp + 56.dp)
                        .graphicsLayer { alpha = browserTopBarAlpha },
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .align(if (bottomToolbar) Alignment.TopCenter else Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Spacer(modifier = Modifier.weight(1f))
                            Box(
                                modifier = Modifier.size(44.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .border(
                                            width = 1.8.dp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            shape = QiShapes.Favicon,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = spec.displayedTabCount.coerceAtLeast(1).coerceAtMost(99).toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier.size(44.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                    .width(widthDp)
                    .height(heightDp)
                    .then(
                        if (borderWidth > 0.dp) {
                            Modifier.border(
                                width = borderWidth,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = frac),
                                shape = RoundedCornerShape(cornerRadius),
                            )
                        } else Modifier,
                    ),
                shape = RoundedCornerShape(cornerRadius),
                color = outerCardColor,
                shadowElevation = lerp(0.dp, 8.dp, frac),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val bitmap = spec.bitmap
                    val thumbModifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = thumbInsetDp,
                            end = thumbInsetDp,
                            top = cardHeaderHeightDp,
                            bottom = thumbInsetDp,
                        )
                        .clip(RoundedCornerShape(thumbCornerDp))
                    if (bitmap != null && !spec.isNewFromPlus) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.FillWidth,
                            alignment = Alignment.TopCenter,
                            modifier = thumbModifier,
                        )
                    } else {
                        Box(
                            modifier = thumbModifier.background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!spec.isNewFromPlus) {
                                if (spec.isIncognito) {
                                    Icon(
                                        imageVector = Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                        modifier = Modifier.size(48.dp),
                                    )
                                } else {
                                    QiLogo(size = 48.dp)
                                }
                            }
                        }
                    }

                    if (headerAlpha > 0.01f && cardHeaderHeightDp > 1.dp) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(cardHeaderHeightDp)
                                .graphicsLayer { alpha = headerAlpha }
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(start = 10.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SiteFavicon(
                                url = spec.url,
                                isIncognito = spec.isIncognito,
                                modifier = Modifier.size(15.dp),
                            ) {
                                Icon(
                                    imageVector = if (spec.isIncognito) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Public
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = spec.title.ifBlank { "Qi" },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier.size(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
