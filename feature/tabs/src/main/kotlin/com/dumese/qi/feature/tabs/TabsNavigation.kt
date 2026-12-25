package com.dumese.qi.feature.tabs

import androidx.activity.compose.BackHandler
import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.motion.LocalTabSwitcherTransition
import com.dumese.qi.core.ui.motion.TabTransitionSpec
import com.dumese.qi.core.ui.motion.estimateTabCardRect
import kotlin.math.roundToInt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.browser.TabState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.theme.QiTheme
import com.dumese.qi.core.ui.component.QiEmptyState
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
    onClose: () -> Unit = {},
) {
    entry<TabsNavKey> {
        TabsRoute(onClose = onClose)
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
)

@HiltViewModel
class TabsViewModel @Inject constructor(
    private val tabManager: TabManager,
) : ViewModel() {

    private val showIncognito = MutableStateFlow(tabManager.activeTabState.value.isIncognito)

    val uiState: StateFlow<TabsUiState> = combine(
        tabManager.tabs,
        tabManager.activeTabId,
        tabManager.incognitoIsolationLimited,
        showIncognito,
    ) { allTabs, activeId, limited, incognitoSection ->
        val normalTabs = allTabs.filter { !it.isIncognito }.map { TabGridItem.Tab(it) }
        val incogTabs = allTabs.filter { it.isIncognito }.map { TabGridItem.Tab(it) }
        TabsUiState(
            showIncognito = incognitoSection,
            normalCount = normalTabs.size,
            incognitoCount = incogTabs.size,
            activeTabId = activeId,
            normalItems = normalTabs,
            incognitoItems = incogTabs,
            items = if (incognitoSection) incogTabs else normalTabs,
            incognitoIsolationLimited = limited,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TabsUiState(),
    )

    fun setSection(incognito: Boolean) {
        showIncognito.value = incognito
    }

    fun selectTab(tabId: String) = tabManager.selectTab(tabId)

    fun createNewTab() = tabManager.createTab(isIncognito = showIncognito.value)

    fun closeTab(tabId: String): Boolean = tabManager.closeTab(tabId)

    fun undoCloseTab(): Boolean = tabManager.undoCloseTab()

    fun closeAllCurrentSection() = tabManager.closeAllTabs(isIncognito = showIncognito.value)

    fun loadThumbnail(tabId: String, isIncognito: Boolean): Bitmap? =
        tabManager.loadThumbnail(tabId, isIncognito)
}

@Composable
internal fun TabsRoute(
    onClose: () -> Unit,
    viewModel: TabsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val window = (context as? Activity)?.window
    val rootView = LocalView.current
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val tabTransition = LocalTabSwitcherTransition.current
    DisposableEffect(tabTransition) {
        tabTransition?.markTabsEntered()
        onDispose { tabTransition?.markTabsExited() }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val tabClosedText = stringResource(R.string.tabs_closed)
    val undoText = stringResource(R.string.tabs_undo)
    val newTabLabel = stringResource(R.string.tabs_new_tab)
    val incognitoNewTabLabel = stringResource(R.string.tabs_incognito_new_tab)
    var showOverflowMenu by remember { mutableStateOf(false) }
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
            val toolbarBottomPx = statusBarTopPx + with(density) { 56.dp.toPx() }
            val fullRect = Rect(
                left = 0f,
                top = toolbarBottomPx,
                right = rootView.width.toFloat(),
                bottom = rootView.height.toFloat(),
            )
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

    BackHandler(enabled = !showOverflowMenu) {
        val activeItem = uiState.items
            .filterIsInstance<TabGridItem.Tab>()
            .firstOrNull { it.state.id == uiState.activeTabId }
        if (activeItem != null) {
            launchExpandAndClose(activeItem.state)
        } else {
            onClose()
        }
    }

    DisposableEffect(window, uiState.showIncognito) {
        if (window != null && uiState.showIncognito) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        } else {
            onDispose {}
        }
    }

    QiTheme(incognito = uiState.showIncognito) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                // Classic Chrome Android tab switcher top bar: [ + | (N) Incognito pill | ⋮ ]
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(start = 12.dp, end = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Chrome 145 filled rounded-square New Tab button on top-left
                            Surface(
                                onClick = { launchExpandNewTabFromPlus(uiState.showIncognito) },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(40.dp)
                                    .onGloballyPositioned { plusButtonRect = it.boundsInRoot() },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = stringResource(R.string.tabs_new_tab),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            // Chrome-style centered tab/incognito pill switcher with sliding thumb
                            val pillWidth = 56.dp
                            val thumbOffsetPx = with(density) {
                                ((pagerState.currentPage + pagerState.currentPageOffsetFraction) * pillWidth.toPx())
                                    .coerceIn(0f, pillWidth.toPx())
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Box(modifier = Modifier.padding(3.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .offset { IntOffset(thumbOffsetPx.roundToInt(), 0) }
                                            .width(pillWidth)
                                            .height(34.dp)
                                            .background(
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = RoundedCornerShape(17.dp),
                                            ),
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val normalSelected = !uiState.showIncognito
                                        Box(
                                            modifier = Modifier
                                                .width(pillWidth)
                                                .height(34.dp)
                                                .clip(RoundedCornerShape(17.dp))
                                                .clickable {
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(
                                                            0,
                                                            animationSpec = tween(240, easing = FastOutSlowInEasing),
                                                        )
                                                    }
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .border(
                                                        width = 1.8.dp,
                                                        color = if (normalSelected) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        shape = RoundedCornerShape(5.dp),
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = uiState.normalCount.coerceAtMost(99).toString(),
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.Bold,
                                                    ),
                                                    color = if (normalSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                )
                                            }
                                        }
                                        val incogSelected = uiState.showIncognito
                                        Row(
                                            modifier = Modifier
                                                .width(pillWidth)
                                                .height(34.dp)
                                                .clip(RoundedCornerShape(17.dp))
                                                .clickable {
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(
                                                            1,
                                                            animationSpec = tween(240, easing = FastOutSlowInEasing),
                                                        )
                                                    }
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.VisibilityOff,
                                                contentDescription = stringResource(
                                                    R.string.tabs_incognito_count,
                                                    uiState.incognitoCount,
                                                ),
                                                tint = if (incogSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(18.dp),
                                            )
                                            if (uiState.incognitoCount > 0) {
                                                Text(
                                                    text = uiState.incognitoCount.coerceAtMost(99).toString(),
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.Bold,
                                                    ),
                                                    color = if (incogSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = stringResource(R.string.tabs_close_all),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                ChromePopupMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false },
                                    minWidth = 220.dp,
                                ) {
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.tabs_new_tab),
                                        leadingIcon = Icons.Rounded.Add,
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.setSection(false)
                                            launchExpandNewTabFromPlus(isIncognito = false)
                                        },
                                    )
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.tabs_incognito_new_tab),
                                        leadingIcon = Icons.Rounded.VisibilityOff,
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.setSection(true)
                                            launchExpandNewTabFromPlus(isIncognito = true)
                                        },
                                    )
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.tabs_close_all),
                                        leadingIcon = Icons.Rounded.DeleteSweep,
                                        enabled = uiState.items.isNotEmpty(),
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.closeAllCurrentSection()
                                        },
                                    )
                                }
                            }
                        }
                        if (uiState.showIncognito && uiState.incognitoIsolationLimited) {
                            Text(
                                text = stringResource(R.string.tabs_incognito_limited_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
            ) { page ->
                val isIncognitoPage = page == 1
                val pageItems = if (isIncognitoPage) uiState.incognitoItems else uiState.normalItems
                if (pageItems.isEmpty()) {
                    QiEmptyState(
                        title = if (isIncognitoPage) {
                            stringResource(R.string.tabs_no_incognito)
                        } else {
                            stringResource(R.string.tabs_empty)
                        },
                        description = if (isIncognitoPage) {
                            stringResource(R.string.tabs_incognito_hint)
                        } else {
                            null
                        },
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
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
                                        backgroundContent = {},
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
    }
}

@Composable
private fun TabCard(
    tab: TabState,
    isActive: Boolean,
    thumbnail: Bitmap?,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    val borderColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.75f)
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (isActive) 2.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            val headerBg = if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            }
            val headerContent = if (isActive) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            val headerSubtle = if (isActive) {
                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(headerBg)
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (tab.isIncognito) {
                        Icons.Rounded.VisibilityOff
                    } else {
                        Icons.Rounded.Public
                    },
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = headerSubtle,
                )
                Spacer(modifier = Modifier.width(6.dp))
                val label = when {
                    tab.title.isNotBlank() -> tab.title
                    tab.url.isNotBlank() -> UrlResolver.extractHost(tab.url)
                    tab.isIncognito -> stringResource(R.string.tabs_incognito_new_tab)
                    else -> stringResource(R.string.tabs_new_tab)
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = headerContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.tabs_close),
                        modifier = Modifier.size(16.dp),
                        tint = headerSubtle,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = if (tab.isIncognito) "Qi" else "Qi",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                    )
                }
            }
        }
    }
}
