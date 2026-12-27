package com.dumese.qi.feature.tabs

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.designsystem.theme.QiTheme
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.isQiDarkAppearance
import com.dumese.qi.core.model.TabGroupColor
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.QiSnackbarHost
import com.dumese.qi.core.ui.motion.LocalTabSwitcherTransition
import com.dumese.qi.core.ui.motion.QiTabCardDefaults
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
    val normalGroups: List<TabGroupSummary> = emptyList(),
    val items: List<TabGridItem> = emptyList(),
    val incognitoIsolationLimited: Boolean = false,
    val isSearchActive: Boolean = false,
    val searchQuery: String = "",
    val recentlyClosedTabs: List<RecentlyClosedTab> = emptyList(),
)

data class TabGroupSummary(
    val name: String,
    val count: Int,
    val color: TabGroupColor,
)

@HiltViewModel
class TabsViewModel @Inject constructor(
    private val tabManager: TabManager,
    private val userSettingsRepository: UserSettingsRepository,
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
            userSettingsRepository.userSettings,
        ) { searchOn, query, recentlyClosed, settings ->
            Quad(searchOn, query, recentlyClosed, settings)
        },
    ) { (allTabs, activeId, limited, incognitoSection), (searchOn, query, recentlyClosed, settings) ->
        val normalizedQuery = query.trim()
        val matches: (TabState) -> Boolean = { tab ->
            !searchOn || normalizedQuery.isEmpty() ||
                tab.title.contains(normalizedQuery, ignoreCase = true) ||
                tab.url.contains(normalizedQuery, ignoreCase = true)
        }
        val normalTabs = allTabs.filter { !it.isIncognito && matches(it) }.map { TabGridItem.Tab(it) }
        val incogTabs = allTabs.filter { it.isIncognito && matches(it) }.map { TabGridItem.Tab(it) }
        val groupCounts = allTabs
            .asSequence()
            .filter { !it.isIncognito && !it.groupId.isNullOrBlank() }
            .groupingBy { it.groupId.orEmpty() }
            .eachCount()
            .entries
            .map { (groupName, count) ->
                TabGroupSummary(
                    name = groupName,
                    count = count,
                    color = settings.tabGroupColors[groupName] ?: TabGroupColor.defaultFor(groupName),
                )
            }
        TabsUiState(
            showIncognito = incognitoSection,
            normalCount = allTabs.count { !it.isIncognito },
            incognitoCount = allTabs.count { it.isIncognito },
            activeTabId = activeId,
            normalItems = normalTabs,
            incognitoItems = incogTabs,
            normalGroups = groupCounts,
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

    fun setTabGroupColor(groupName: String, color: TabGroupColor) {
        val normalized = groupName.trim()
        if (normalized.isEmpty()) return
        viewModelScope.launch {
            userSettingsRepository.update { settings ->
                settings.copy(tabGroupColors = settings.tabGroupColors + (normalized to color))
            }
        }
    }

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

    fun assignTabGroup(tabId: String, groupId: String?) = tabManager.assignTabGroup(tabId, groupId)

    fun reorderTab(tabId: String, offset: Int): Boolean = tabManager.reorderTab(tabId, offset)

    fun moveTabToStart(tabId: String): Boolean = tabManager.moveTabToStart(tabId)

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
    val haptics = LocalHapticFeedback.current
    val darkAppearance = isQiDarkAppearance()
    val tabClosedText = stringResource(R.string.tabs_closed)
    val incognitoClearedText = stringResource(R.string.tabs_incognito_cleared)
    val undoText = stringResource(R.string.tabs_undo)
    val newTabLabel = stringResource(R.string.tabs_new_tab)
    val incognitoNewTabLabel = stringResource(R.string.tabs_incognito_new_tab)
    val newIncognitoCta = stringResource(R.string.tabs_new_incognito_cta)
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCloseAllConfirm by remember { mutableStateOf(false) }
    var showRecentlyClosed by remember { mutableStateOf(false) }
    var selectedGroupFilter by remember { mutableStateOf<String?>(null) }
    var groupingTab by remember { mutableStateOf<TabState?>(null) }
    var plusButtonRect by remember { mutableStateOf<Rect?>(null) }
    val closingTabProgress = remember { mutableStateMapOf<String, Animatable<Float, *>>() }
    val cardBounds = remember { mutableStateMapOf<String, Rect>() }
    var draggingTabId by remember { mutableStateOf<String?>(null) }
    var dragStartRoot by remember { mutableStateOf<Offset?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var dragOriginBounds by remember { mutableStateOf<Rect?>(null) }
    var dragOriginIndex by remember { mutableStateOf(-1) }
    var dropTargetIndex by remember { mutableStateOf(-1) }

    fun clearDragState() {
        draggingTabId = null
        dragStartRoot = null
        dragOffset = Offset.Zero
        dragOriginBounds = null
        dragOriginIndex = -1
        dropTargetIndex = -1
    }

    LaunchedEffect(uiState.normalGroups) {
        val current = selectedGroupFilter
        if (current != null && uiState.normalGroups.none { it.name == current }) {
            selectedGroupFilter = null
        }
    }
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

    fun notifyTabClosed(isIncognito: Boolean, wasLastIncognito: Boolean) {
        scope.launch {
            if (isIncognito) {
                if (wasLastIncognito) {
                    snackbarHostState.showSnackbar(
                        message = incognitoClearedText,
                        duration = SnackbarDuration.Short,
                    )
                }
            } else {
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

    fun closeTabWithAnimation(tab: TabState) {
        if (closingTabProgress.containsKey(tab.id)) return
        val wasLastIncognito = tab.isIncognito && uiState.incognitoCount <= 1
        scope.launch {
            val anim = Animatable(1f)
            closingTabProgress[tab.id] = anim
            anim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            )
            val closed = viewModel.closeTab(tab.id)
            closingTabProgress.remove(tab.id)
            if (closed) {
                notifyTabClosed(isIncognito = tab.isIncognito, wasLastIncognito = wasLastIncognito)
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
        val tabsBar: @Composable () -> Unit = {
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
                isBottomBar = bottomToolbar,
            )
        }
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
            snackbarHost = { QiSnackbarHost(snackbarHostState) },
            topBar = { if (!bottomToolbar) tabsBar() },
            bottomBar = { if (bottomToolbar) tabsBar() },
        ) { innerPadding ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
            ) { page ->
                val isIncognitoPage = page == 1
                val rawPageItems = if (isIncognitoPage) uiState.incognitoItems else uiState.normalItems
                val pageItems = if (!isIncognitoPage && !uiState.isSearchActive && selectedGroupFilter != null) {
                    rawPageItems.filter { it is TabGridItem.Tab && it.state.groupId == selectedGroupFilter }
                } else {
                    rawPageItems
                }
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
                        actionLabel = if (isIncognitoPage && !uiState.isSearchActive) newIncognitoCta else null,
                        onAction = if (isIncognitoPage && !uiState.isSearchActive) {
                            { launchExpandNewTabFromPlus(true) }
                        } else {
                            null
                        },
                        modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
                    )
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (!isIncognitoPage && !uiState.isSearchActive && uiState.normalGroups.isNotEmpty()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                item(key = "__all__") {
                                    FilterChip(
                                        selected = selectedGroupFilter == null,
                                        onClick = { selectedGroupFilter = null },
                                        label = { Text(stringResource(R.string.tabs_normal_count, uiState.normalCount)) },
                                    )
                                }
                                items(uiState.normalGroups, key = { it.name }) { group ->
                                    val groupColor = group.color.resolveColor(darkAppearance)
                                    FilterChip(
                                        selected = selectedGroupFilter == group.name,
                                        onClick = {
                                            selectedGroupFilter = if (selectedGroupFilter == group.name) {
                                                null
                                            } else {
                                                group.name
                                            }
                                        },
                                        label = { Text("${group.name} (${group.count})") },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .background(groupColor, CircleShape),
                                            )
                                        },
                                    )
                                }
                            }
                        }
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
                                        var showCardMenu by remember(tab.id) { mutableStateOf(false) }
                                        LaunchedEffect(dismissState.currentValue) {
                                            if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
                                                val wasLastIncognito = tab.isIncognito && uiState.incognitoCount <= 1
                                                if (viewModel.closeTab(tab.id)) {
                                                    notifyTabClosed(
                                                        isIncognito = tab.isIncognito,
                                                        wasLastIncognito = wasLastIncognito,
                                                    )
                                                }
                                            }
                                        }
                                        val thumb = remember(tab.id, tab.thumbnailVersion) {
                                            viewModel.loadThumbnail(tab.id, tab.isIncognito)
                                        } ?: tabTransition?.previewSnapshots?.get(tab.id)
                                        val hideForTransition = tabTransition?.activeTransition?.tabId == tab.id
                                        val closeAnim = closingTabProgress[tab.id]?.value ?: 1f
                                        var measuredRect by remember(tab.id) { mutableStateOf<Rect?>(null) }
                                        val itemIndex = pageItems.indexOfFirst { it.key == tab.id }
                                        val currentPageItems by rememberUpdatedState(pageItems)
                                        val isDragEnabled = !uiState.isSearchActive &&
                                            (isIncognitoPage || selectedGroupFilter == null)
                                        val isDragging = draggingTabId == tab.id
                                        val isDropTarget = draggingTabId != null &&
                                            draggingTabId != tab.id &&
                                            dropTargetIndex == itemIndex
                                        val groupColor = tab.groupId
                                            ?.takeIf { it.isNotBlank() }
                                            ?.let { groupId ->
                                                uiState.normalGroups
                                                    .firstOrNull { it.name == groupId }
                                                    ?.color
                                                    ?.resolveColor(darkAppearance)
                                            }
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
                                            Box(
                                                modifier = Modifier
                                                    .onGloballyPositioned { coords ->
                                                        cardBounds[tab.id] = coords.boundsInRoot()
                                                    }
                                                    .zIndex(if (isDragging) 1f else 0f)
                                                    .graphicsLayer {
                                                        if (draggingTabId == tab.id) {
                                                            translationX = dragOffset.x
                                                            translationY = dragOffset.y
                                                            scaleX = 1.03f
                                                            scaleY = 1.03f
                                                        }
                                                    }
                                                    .then(
                                                        if (isDragging) {
                                                            Modifier.shadow(10.dp, QiTabCardDefaults.Shape, clip = false)
                                                        } else {
                                                            Modifier
                                                        },
                                                    )
                                                    .then(
                                                        if (isDropTarget) {
                                                            Modifier.border(
                                                                width = 2.dp,
                                                                color = MaterialTheme.colorScheme.primary,
                                                                shape = QiTabCardDefaults.Shape,
                                                            )
                                                        } else {
                                                            Modifier
                                                        },
                                                    )
                                                    .then(
                                                        if (isDragEnabled) {
                                                            Modifier.pointerInput(tab.id, isIncognitoPage, selectedGroupFilter) {
                                                                var dragged = false
                                                                detectDragGesturesAfterLongPress(
                                                                    onDragStart = { offset ->
                                                                        dragged = false
                                                                        val bounds = cardBounds[tab.id]
                                                                        dragOriginBounds = bounds
                                                                        dragStartRoot = bounds?.topLeft?.plus(offset)
                                                                        dragOffset = Offset.Zero
                                                                        dragOriginIndex = itemIndex
                                                                        dropTargetIndex = itemIndex
                                                                        draggingTabId = tab.id
                                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    },
                                                                    onDrag = { change, dragAmount ->
                                                                        change.consume()
                                                                        dragOffset += dragAmount
                                                                        if (!dragged && dragOffset.getDistance() > 8.dp.toPx()) {
                                                                            dragged = true
                                                                        }
                                                                        val origin = dragOriginBounds
                                                                            ?: return@detectDragGesturesAfterLongPress
                                                                        val startRoot = dragStartRoot
                                                                            ?: return@detectDragGesturesAfterLongPress
                                                                        val rootPosition = startRoot + dragOffset
                                                                        val target = currentPageItems.indices.minByOrNull { idx ->
                                                                            val bounds = if (idx == itemIndex) {
                                                                                origin
                                                                            } else {
                                                                                cardBounds[currentPageItems[idx].key]
                                                                            }
                                                                            if (bounds == null) {
                                                                                Float.MAX_VALUE
                                                                            } else {
                                                                                (rootPosition - bounds.center).getDistance()
                                                                            }
                                                                        } ?: -1
                                                                        if (target != dropTargetIndex) {
                                                                            dropTargetIndex = target
                                                                            if (target >= 0) {
                                                                                haptics.performHapticFeedback(
                                                                                    HapticFeedbackType.GestureThresholdActivate,
                                                                                )
                                                                            }
                                                                        }
                                                                    },
                                                                    onDragEnd = {
                                                                        if (!dragged) {
                                                                            if (!tab.isIncognito) showCardMenu = true
                                                                        } else if (dropTargetIndex >= 0 && dropTargetIndex != dragOriginIndex) {
                                                                            viewModel.reorderTab(
                                                                                tab.id,
                                                                                dropTargetIndex - dragOriginIndex,
                                                                            )
                                                                        }
                                                                        clearDragState()
                                                                    },
                                                                    onDragCancel = { clearDragState() },
                                                                )
                                                            }
                                                        } else {
                                                            Modifier
                                                        },
                                                    ),
                                            ) {
                                                TabCard(
                                                    tab = tab,
                                                    isActive = tab.id == uiState.activeTabId,
                                                    thumbnail = thumb,
                                                    groupColor = groupColor,
                                                    onClick = {
                                                        viewModel.selectTab(tab.id)
                                                        launchExpandAndClose(
                                                            tab = tab,
                                                            cardRectOverride = measuredRect,
                                                            thumbnail = thumb,
                                                        )
                                                    },
                                                    onClose = { closeTabWithAnimation(tab) },
                                                    onLongClick = if (!isDragEnabled && !tab.isIncognito) {
                                                        { showCardMenu = true }
                                                    } else {
                                                        null
                                                    },
                                                )
                                                if (!tab.isIncognito) {
                                                    ChromePopupMenu(
                                                        expanded = showCardMenu,
                                                        onDismissRequest = { showCardMenu = false },
                                                        minWidth = 188.dp,
                                                    ) {
                                                        ChromePopupMenuItem(
                                                            text = stringResource(R.string.tabs_group_set),
                                                            leadingIcon = Icons.Rounded.Folder,
                                                            onClick = {
                                                                showCardMenu = false
                                                                groupingTab = tab
                                                            },
                                                        )
                                                        if (!tab.groupId.isNullOrBlank()) {
                                                            ChromePopupMenuItem(
                                                                text = stringResource(R.string.tabs_group_remove),
                                                                leadingIcon = Icons.Rounded.FolderOff,
                                                                onClick = {
                                                                    showCardMenu = false
                                                                    viewModel.assignTabGroup(tab.id, null)
                                                                },
                                                            )
                                                        }
                                                        if (uiState.normalCount > 1) {
                                                            ChromePopupMenuItem(
                                                                text = stringResource(R.string.tabs_move_to_start),
                                                                leadingIcon = Icons.Rounded.VerticalAlignTop,
                                                                onClick = {
                                                                    showCardMenu = false
                                                                    viewModel.moveTabToStart(tab.id)
                                                                },
                                                            )
                                                            ChromePopupMenuItem(
                                                                text = stringResource(R.string.tabs_move_earlier),
                                                                leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
                                                                onClick = {
                                                                    showCardMenu = false
                                                                    viewModel.reorderTab(tab.id, -1)
                                                                },
                                                            )
                                                            ChromePopupMenuItem(
                                                                text = stringResource(R.string.tabs_move_later),
                                                                leadingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                                                                onClick = {
                                                                    showCardMenu = false
                                                                    viewModel.reorderTab(tab.id, 1)
                                                                },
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
                    }
                }
            }
        }

        if (showCloseAllConfirm) {
            CloseAllTabsDialog(
                isIncognito = uiState.showIncognito,
                count = uiState.items.size,
                onConfirm = {
                    val closingIncognito = uiState.showIncognito
                    showCloseAllConfirm = false
                    viewModel.closeAllCurrentSection()
                    if (closingIncognito) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                message = incognitoClearedText,
                                duration = SnackbarDuration.Short,
                            )
                        }
                    }
                },
                onDismiss = { showCloseAllConfirm = false },
            )
        }

        groupingTab?.let { target ->
            val currentColor = target.groupId
                ?.let { groupId ->
                    uiState.normalGroups.firstOrNull { it.name == groupId }?.color
                }
                ?: TabGroupColor.defaultFor(target.groupId.orEmpty())
            TabGroupDialog(
                currentGroup = target.groupId,
                existingGroups = uiState.normalGroups.map { it.name },
                existingGroupColors = uiState.normalGroups.associate { it.name to it.color },
                currentColor = currentColor,
                onSave = { nextGroup, color ->
                    viewModel.assignTabGroup(target.id, nextGroup)
                    if (nextGroup != null) {
                        viewModel.setTabGroupColor(nextGroup, color)
                    }
                    groupingTab = null
                },
                onDismiss = { groupingTab = null },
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
