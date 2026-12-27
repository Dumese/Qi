package com.dumese.qi.feature.tabs

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.ui.graphics.lerp
import com.dumese.qi.core.designsystem.theme.IncognitoBackground
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.browser.RecentlyClosedTab
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.browser.TabState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.theme.QiTheme
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.motion.LocalTabSwitcherTransition
import com.dumese.qi.core.ui.motion.TabTransitionSpec
import com.dumese.qi.core.ui.motion.estimateTabCardRect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data object TabsNavKey : NavKey

fun EntryProviderScope<NavKey>.tabsEntries(
    bottomToolbar: Boolean = false,
    onClose: () -> Unit = {},
    onIncognitoSectionVisibleChanged: (Boolean) -> Unit = {},
) {
    entry<TabsNavKey> {
        TabsRoute(
            bottomToolbar = bottomToolbar,
            onClose = onClose,
            onIncognitoSectionVisibleChanged = onIncognitoSectionVisibleChanged,
        )
    }
}

sealed interface TabGridItem {
    val key: String

    data class Tab(val state: TabState) : TabGridItem {
        override val key: String get() = state.id
    }
}

data class TabsUiState(
    val showIncognito: Boolean = false,
    val normalCount: Int = 1,
    val incognitoCount: Int = 0,
    val activeTabId: String = "",
    val normalItems: List<TabGridItem> = emptyList(),
    val incognitoItems: List<TabGridItem> = emptyList(),
    val items: List<TabGridItem> = emptyList(),
    val incognitoIsolationLimited: Boolean = false,
    val isSearchActive: Boolean = false,
    val searchQuery: String = "",
    val recentlyClosedTabs: List<RecentlyClosedTab> = emptyList(),
)

@HiltViewModel
class TabsViewModel @Inject constructor(
    private val tabManager: TabManager,
) : ViewModel() {

    private val showIncognito = MutableStateFlow(tabManager.activeTabState.value.isIncognito)
    private val isSearchActive = MutableStateFlow(false)
    private val searchQuery = MutableStateFlow("")

    val uiState: StateFlow<TabsUiState> = combine(
        combine(
            tabManager.tabs,
            tabManager.activeTabId,
            tabManager.incognitoIsolationLimited,
            showIncognito,
        ) { allTabs, activeId, limited, incognitoSection ->
            Quad(allTabs, activeId, limited, incognitoSection)
        },
        combine(
            isSearchActive,
            searchQuery,
            tabManager.recentlyClosedTabs,
        ) { searchOn, query, recentlyClosed ->
            Triple(searchOn, query, recentlyClosed)
        },
    ) { (allTabs, activeId, limited, incognitoSection), (searchOn, query, recentlyClosed) ->
        val normalizedQuery = query.trim()
        val matches: (TabState) -> Boolean = { tab ->
            !searchOn || normalizedQuery.isEmpty() ||
                tab.title.contains(normalizedQuery, ignoreCase = true) ||
                tab.url.contains(normalizedQuery, ignoreCase = true)
        }
        val normalTabs = allTabs.filter { !it.isIncognito && matches(it) }.map { TabGridItem.Tab(it) }
        val incogTabs = allTabs.filter { it.isIncognito && matches(it) }.map { TabGridItem.Tab(it) }
        TabsUiState(
            showIncognito = incognitoSection,
            normalCount = allTabs.count { !it.isIncognito },
            incognitoCount = allTabs.count { it.isIncognito },
            activeTabId = activeId,
            normalItems = normalTabs,
            incognitoItems = incogTabs,
            items = if (incognitoSection) incogTabs else normalTabs,
            incognitoIsolationLimited = limited,
            isSearchActive = searchOn,
            searchQuery = query,
            recentlyClosedTabs = recentlyClosed,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TabsUiState(),
    )

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    fun setSection(incognito: Boolean) {
        showIncognito.value = incognito
    }

    fun openSearch() {
        isSearchActive.value = true
    }

    fun closeSearch() {
        isSearchActive.value = false
        searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectTab(tabId: String) = tabManager.selectTab(tabId)

    fun createNewTab() = tabManager.createTab(isIncognito = showIncognito.value)

    fun closeTab(tabId: String): Boolean = tabManager.closeTab(tabId)

    fun undoCloseTab(): Boolean = tabManager.undoCloseTab()

    fun restoreRecentlyClosedTab(id: String): Boolean = tabManager.restoreRecentlyClosedTab(id)

    fun closeAllCurrentSection() = tabManager.closeAllTabs(isIncognito = showIncognito.value)

    fun loadThumbnail(tabId: String, isIncognito: Boolean): Bitmap? =
        tabManager.loadThumbnail(tabId, isIncognito)
}

@Composable
internal fun TabsRoute(
    bottomToolbar: Boolean = false,
    onClose: () -> Unit,
    onIncognitoSectionVisibleChanged: (Boolean) -> Unit = {},
    viewModel: TabsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val rootView = LocalView.current
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val tabTransition = LocalTabSwitcherTransition.current
    val currentIncognitoVisibilityCallback by rememberUpdatedState(onIncognitoSectionVisibleChanged)
    DisposableEffect(tabTransition) {
        tabTransition?.markTabsEntered()
        onDispose { tabTransition?.markTabsExited() }
    }
    DisposableEffect(uiState.showIncognito) {
        currentIncognitoVisibilityCallback(uiState.showIncognito)
        onDispose { currentIncognitoVisibilityCallback(false) }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val tabClosedText = stringResource(R.string.tabs_closed)
    val undoText = stringResource(R.string.tabs_undo)
    val newTabLabel = stringResource(R.string.tabs_new_tab)
    val incognitoNewTabLabel = stringResource(R.string.tabs_incognito_new_tab)
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCloseAllConfirm by remember { mutableStateOf(false) }
    var showRecentlyClosed by remember { mutableStateOf(false) }
    var plusButtonRect by remember { mutableStateOf<Rect?>(null) }
    val closingTabProgress = remember { mutableStateMapOf<String, Animatable<Float, *>>() }
    val pagerState = rememberPagerState(
        initialPage = if (uiState.showIncognito) 1 else 0,
        pageCount = { 2 },
    )

    // 双向同步分段开关与 HorizontalPager
    LaunchedEffect(pagerState.settledPage) {
        val wantIncognito = pagerState.settledPage == 1
        if (wantIncognito != uiState.showIncognito) {
            viewModel.setSection(wantIncognito)
        }
    }
    LaunchedEffect(uiState.showIncognito) {
        val target = if (uiState.showIncognito) 1 else 0
        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(
                page = target,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )
        }
    }

    fun launchExpandNewTabFromPlus(isIncognito: Boolean) {
        val controller = tabTransition
        val origin = plusButtonRect
        val nextCount = if (isIncognito) uiState.incognitoCount + 1 else uiState.normalCount + 1
        viewModel.createNewTab()
        if (controller != null && origin != null && rootView.width > 0 && rootView.height > 0) {
            val fullRect = Rect(
                left = 0f,
                top = statusBarTopPx,
                right = rootView.width.toFloat(),
                bottom = rootView.height.toFloat(),
            )
            controller.startExpand(
                TabTransitionSpec(
                    tabId = "__new_from_plus__",
                    isShrinking = false,
                    isIncognito = isIncognito,
                    isNewTab = true,
                    isNewFromPlus = true,
                    displayedTabCount = nextCount,
                    title = if (isIncognito) incognitoNewTabLabel else newTabLabel,
                    bitmap = null,
                    fullRect = fullRect,
                    cardRect = origin,
                    onMidTransition = onClose,
                ),
            )
        } else {
            onClose()
        }
    }

    fun closeTabWithAnimation(tabId: String) {
        if (closingTabProgress.containsKey(tabId)) return
        scope.launch {
            val anim = Animatable(1f)
            closingTabProgress[tabId] = anim
            anim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            )
            val closed = viewModel.closeTab(tabId)
            closingTabProgress.remove(tabId)
            if (closed) {
                val result = snackbarHostState.showSnackbar(
                    message = tabClosedText,
                    actionLabel = undoText,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    viewModel.undoCloseTab()
                }
            }
        }
    }

    fun launchExpandAndClose(tab: TabState, cardRectOverride: Rect? = null, thumbnail: Bitmap? = null) {
        val controller = tabTransition
        if (controller != null && rootView.width > 0 && rootView.height > 0) {
            val toolbarPx = with(density) { 56.dp.toPx() }
            val fullRect = if (bottomToolbar) {
                Rect(
                    left = 0f,
                    top = statusBarTopPx,
                    right = rootView.width.toFloat(),
                    bottom = (rootView.height - navBarBottomPx - toolbarPx).coerceAtLeast(statusBarTopPx + 1f),
                )
            } else {
                Rect(
                    left = 0f,
                    top = statusBarTopPx + toolbarPx,
                    right = rootView.width.toFloat(),
                    bottom = rootView.height.toFloat(),
                )
            }
            val fallbackIndex = uiState.items
                .indexOfFirst { it is TabGridItem.Tab && it.state.id == tab.id }
                .coerceAtLeast(0)
            val cardRect = cardRectOverride
                ?: controller.cardRects[tab.id]
                ?: estimateTabCardRect(
                    indexInSection = fallbackIndex,
                    screenWidthPx = rootView.width.toFloat(),
                    statusBarHeightPx = statusBarTopPx,
                    density = density,
                )
            val bitmap = thumbnail
                ?: controller.previewSnapshots[tab.id]
                ?: viewModel.loadThumbnail(tab.id, tab.isIncognito)
            // Keep TabsRoute mounted while the card expands smoothly to full screen; pop right as it lands.
            controller.startExpand(
                TabTransitionSpec(
                    tabId = tab.id,
                    isShrinking = false,
                    isIncognito = tab.isIncognito,
                    isNewTab = tab.isNewTab,
                    displayedTabCount = if (tab.isIncognito) uiState.incognitoCount else uiState.normalCount,
                    title = when {
                        tab.title.isNotBlank() -> tab.title
                        tab.url.isNotBlank() -> UrlResolver.extractHost(tab.url)
                        tab.isIncognito -> incognitoNewTabLabel
                        else -> newTabLabel
                    },
                    url = tab.url,
                    bitmap = bitmap,
                    fullRect = fullRect,
                    cardRect = cardRect,
                    onMidTransition = onClose,
                ),
            )
        } else {
            onClose()
        }
    }

    BackHandler(enabled = !showOverflowMenu && !showRecentlyClosed) {
        if (uiState.isSearchActive) {
            viewModel.closeSearch()
            return@BackHandler
        }
        val activeItem = uiState.items
            .filterIsInstance<TabGridItem.Tab>()
            .firstOrNull { it.state.id == uiState.activeTabId }
        if (activeItem != null) {
            launchExpandAndClose(activeItem.state)
        } else {
            onClose()
        }
    }

    // 在进入无痕主题前捕获常规主题的 surface，保证普通 ↔ 无痕双向滑动全程平滑无闪白
    val regularSurface = MaterialTheme.colorScheme.surface
    QiTheme(incognito = uiState.showIncognito) {
        val normalBg = regularSurface
        Scaffold(
            modifier = Modifier.drawBehind {
                val pagerFraction = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                drawRect(
                    lerp(
                        start = normalBg,
                        stop = IncognitoBackground,
                        fraction = pagerFraction,
                    ),
                )
            },
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TabsTopBar(
                    uiState = uiState,
                    pagerState = pagerState,
                    showOverflowMenu = showOverflowMenu,
                    onShowOverflowMenuChange = { showOverflowMenu = it },
                    onPlusButtonPositioned = { plusButtonRect = it },
                    onNewTabClick = { isIncognito -> launchExpandNewTabFromPlus(isIncognito) },
                    onNewTabFromMenu = { isIncognito ->
                        viewModel.setSection(isIncognito)
                        launchExpandNewTabFromPlus(isIncognito)
                    },
                    onSelectPage = { page ->
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = page,
                                animationSpec = tween(240, easing = FastOutSlowInEasing),
                            )
                        }
                    },
                    onOpenSearch = viewModel::openSearch,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onCloseSearch = viewModel::closeSearch,
                    onOpenRecentlyClosed = { showRecentlyClosed = true },
                    onRequestCloseAll = { showCloseAllConfirm = true },
                )
            },
        ) { innerPadding ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
            ) { page ->
                val isIncognitoPage = page == 1
                val pageItems = if (isIncognitoPage) uiState.incognitoItems else uiState.normalItems
                if (pageItems.isEmpty()) {
                    QiEmptyState(
                        title = when {
                            uiState.isSearchActive && uiState.searchQuery.isNotBlank() ->
                                stringResource(R.string.tabs_search_no_results)
                            isIncognitoPage -> stringResource(R.string.tabs_no_incognito)
                            else -> stringResource(R.string.tabs_empty)
                        },
                        description = if (isIncognitoPage && !uiState.isSearchActive) {
                            stringResource(R.string.tabs_incognito_hint)
                        } else {
                            null
                        },
                        icon = if (isIncognitoPage) Icons.Rounded.VisibilityOff else Icons.Rounded.Tab,
                        modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 152.dp),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = innerPadding.calculateBottomPadding() + 28.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(
                            items = pageItems,
                            key = { it.key },
                        ) { item ->
                            when (item) {
                                is TabGridItem.Tab -> {
                                    val tab = item.state
                                    val dismissState = rememberSwipeToDismissBoxState()
                                    LaunchedEffect(dismissState.currentValue) {
                                        if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
                                            if (viewModel.closeTab(tab.id)) {
                                                scope.launch {
                                                    val result = snackbarHostState.showSnackbar(
                                                        message = tabClosedText,
                                                        actionLabel = undoText,
                                                        duration = SnackbarDuration.Short,
                                                    )
                                                    if (result == SnackbarResult.ActionPerformed) {
                                                        viewModel.undoCloseTab()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    val thumb = remember(tab.id, tab.thumbnailVersion) {
                                        viewModel.loadThumbnail(tab.id, tab.isIncognito)
                                    } ?: tabTransition?.previewSnapshots?.get(tab.id)
                                    val hideForTransition = tabTransition?.activeTransition?.tabId == tab.id
                                    val closeAnim = closingTabProgress[tab.id]?.value ?: 1f
                                    var measuredRect by remember(tab.id) { mutableStateOf<Rect?>(null) }
                                    SwipeToDismissBox(
                                        state = dismissState,
                                        backgroundContent = {
                                            val isDragging = dismissState.targetValue != SwipeToDismissBoxValue.Settled
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(QiShapes.Card)
                                                    .background(
                                                        if (isDragging) MaterialTheme.colorScheme.errorContainer
                                                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .animateItem()
                                            .onGloballyPositioned { coords ->
                                                val rect = coords.boundsInRoot()
                                                measuredRect = rect
                                                tabTransition?.registerCardRect(tab.id, rect)
                                            }
                                            .graphicsLayer {
                                                alpha = if (hideForTransition) 0f else closeAnim
                                                scaleX = 0.55f + 0.45f * closeAnim
                                                scaleY = 0.55f + 0.45f * closeAnim
                                            },
                                    ) {
                                        TabCard(
                                            tab = tab,
                                            isActive = tab.id == uiState.activeTabId,
                                            thumbnail = thumb,
                                            onClick = {
                                                viewModel.selectTab(tab.id)
                                                launchExpandAndClose(
                                                    tab = tab,
                                                    cardRectOverride = measuredRect,
                                                    thumbnail = thumb,
                                                )
                                            },
                                            onClose = { closeTabWithAnimation(tab.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showCloseAllConfirm) {
            CloseAllTabsDialog(
                isIncognito = uiState.showIncognito,
                count = uiState.items.size,
                onConfirm = {
                    showCloseAllConfirm = false
                    viewModel.closeAllCurrentSection()
                },
                onDismiss = { showCloseAllConfirm = false },
            )
        }

        if (showRecentlyClosed) {
            RecentlyClosedTabsDialog(
                items = uiState.recentlyClosedTabs,
                onRestore = { id ->
                    showRecentlyClosed = false
                    if (viewModel.restoreRecentlyClosedTab(id)) {
                        onClose()
                    }
                },
                onDismiss = { showRecentlyClosed = false },
            )
        }
    }
}
