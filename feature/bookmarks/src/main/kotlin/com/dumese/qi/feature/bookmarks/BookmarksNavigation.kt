package com.dumese.qi.feature.bookmarks

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.common.url.ResolvedInput
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.data.repository.BookmarkRepository
import com.dumese.qi.core.model.Bookmark
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.QiIncognitoContextBanner
import com.dumese.qi.core.ui.component.QiSearchTopBar
import com.dumese.qi.core.ui.component.QiSnackbarHost
import com.dumese.qi.core.ui.component.QiTopAppBar
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.qiMaxContentWidth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data object BookmarksNavKey : NavKey

fun EntryProviderScope<NavKey>.bookmarksEntries(
    isIncognitoContext: Boolean = false,
    onBack: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
    onOpenUrlInNewTab: (url: String, incognito: Boolean) -> Unit = { _, _ -> },
) {
    entry<BookmarksNavKey> {
        BookmarksRoute(
            isIncognitoContext = isIncognitoContext,
            onBack = onBack,
            onOpenUrl = onOpenUrl,
            onOpenUrlInNewTab = onOpenUrlInNewTab,
        )
    }
}

data class FolderCrumb(
    val id: Long,
    val title: String,
)

data class BookmarksUiState(
    val currentParentId: Long? = null,
    val breadcrumbs: List<FolderCrumb> = emptyList(),
    val items: List<Bookmark> = emptyList(),
    val allFolders: List<Bookmark> = emptyList(),
    val folderNamesById: Map<Long, String> = emptyMap(),
    val searchQuery: String = "",
    val isSearching: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BookmarksViewModel @Inject constructor(
    private val bookmarkRepository: BookmarkRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val folderStackIds = MutableStateFlow(
        savedStateHandle.get<LongArray>(KEY_FOLDER_STACK)?.toList().orEmpty(),
    )
    private val searchQuery = MutableStateFlow("")
    private val isSearching = MutableStateFlow(false)

    private val currentParentId = folderStackIds.map { it.lastOrNull() }

    private val visibleItemsFlow = combine(currentParentId, searchQuery, isSearching) { parentId, query, searching ->
        Triple(parentId, query, searching)
    }.flatMapLatest { (parentId, query, searching) ->
        if (searching && query.isNotBlank()) {
            bookmarkRepository.observeAll().map { all ->
                val q = query.trim().lowercase()
                all.filter {
                    it.title.lowercase().contains(q) || (!it.isFolder && it.url.lowercase().contains(q))
                }
            }
        } else {
            bookmarkRepository.observeByParent(parentId)
        }
    }

    val uiState: StateFlow<BookmarksUiState> = combine(
        folderStackIds,
        bookmarkRepository.observeFolders(),
        visibleItemsFlow,
        searchQuery,
        isSearching,
    ) { stackIds, folders, items, query, searching ->
        val folderMap = folders.associate { it.id to it.title }
        // 仅保留仍存在的文件夹 ID，避免后台删除导致面包屑悬空
        val validIds = stackIds.filter { it in folderMap }
        val crumbs = validIds.map { id -> FolderCrumb(id = id, title = folderMap[id].orEmpty()) }
        BookmarksUiState(
            currentParentId = validIds.lastOrNull(),
            breadcrumbs = crumbs,
            items = items,
            allFolders = folders,
            folderNamesById = folderMap,
            searchQuery = query,
            isSearching = searching,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BookmarksUiState(),
    )

    private fun updateStack(ids: List<Long>) {
        folderStackIds.value = ids
        savedStateHandle[KEY_FOLDER_STACK] = ids.toLongArray()
    }

    fun enterFolder(folder: Bookmark) {
        if (!folder.isFolder) return
        if (isSearching.value) {
            closeSearch()
        }
        updateStack(folderStackIds.value.filterNot { it == folder.id } + folder.id)
    }

    fun navigateToCrumb(index: Int) {
        val next = if (index < 0) emptyList() else folderStackIds.value.take(index + 1)
        updateStack(next)
    }

    fun startSearch() {
        isSearching.value = true
    }

    fun closeSearch() {
        isSearching.value = false
        searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun createFolder(name: String) {
        if (name.isBlank()) return
        val parentId = uiState.value.currentParentId
        viewModelScope.launch {
            bookmarkRepository.addFolder(name.trim(), parentId)
        }
    }

    fun createBookmark(title: String, rawUrl: String) {
        val normalizedUrl = normalizeBookmarkUrl(rawUrl) ?: return
        val parentId = uiState.value.currentParentId
        viewModelScope.launch {
            bookmarkRepository.addBookmark(
                title = title.trim().ifBlank { normalizedUrl },
                url = normalizedUrl,
                parentId = parentId,
            )
        }
    }

    fun updateItem(item: Bookmark, newTitle: String, newUrl: String, newParentId: Long?) {
        if (newTitle.isBlank()) return
        val resolvedUrl = if (item.isFolder) "" else (normalizeBookmarkUrl(newUrl) ?: return)
        val safeParentId = if (item.isFolder && newParentId in excludedFolderIds(setOf(item.id))) {
            item.parentId
        } else {
            newParentId
        }
        viewModelScope.launch {
            bookmarkRepository.update(
                item.copy(
                    title = newTitle.trim(),
                    url = resolvedUrl,
                    parentId = safeParentId,
                ),
            )
        }
    }

    fun moveItems(ids: Set<Long>, targetParentId: Long?) {
        if (ids.isEmpty()) return
        val excluded = excludedFolderIds(ids)
        if (targetParentId != null && targetParentId in excluded) return
        viewModelScope.launch {
            bookmarkRepository.moveItems(ids.toList(), targetParentId)
        }
    }

    fun delete(item: Bookmark) {
        viewModelScope.launch {
            bookmarkRepository.delete(item.id)
        }
    }

    fun deleteMany(ids: Set<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            bookmarkRepository.deleteMany(ids.toList())
        }
    }

    fun restore(bookmark: Bookmark) {
        viewModelScope.launch {
            bookmarkRepository.restore(bookmark)
        }
    }

    fun availableTargetFolders(movingIds: Set<Long>): List<Bookmark> {
        val excluded = excludedFolderIds(movingIds)
        return uiState.value.allFolders.filterNot { it.id in excluded }
    }

    // 防止将文件夹移动到自身或其后代文件夹内形成环路
    private fun excludedFolderIds(movingIds: Set<Long>): Set<Long> {
        val childrenByParent = uiState.value.allFolders.groupBy { it.parentId }
        val result = mutableSetOf<Long>()
        val queue = ArrayDeque<Long>()
        movingIds.forEach { queue.add(it) }
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!result.add(id)) continue
            childrenByParent[id].orEmpty().forEach { child ->
                if (child.id !in result) queue.add(child.id)
            }
        }
        return result
    }

    private fun normalizeBookmarkUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return when (val resolved = UrlResolver.resolve(trimmed)) {
            is ResolvedInput.Url -> resolved.url
            is ResolvedInput.Search -> null
        }
    }

    companion object {
        private const val KEY_FOLDER_STACK = "bookmark_folder_stack"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookmarksRoute(
    isIncognitoContext: Boolean = false,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenUrlInNewTab: (url: String, incognito: Boolean) -> Unit = { _, _ -> },
    viewModel: BookmarksViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val breadcrumbListState = rememberLazyListState()

    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showCreateBookmarkDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<Bookmark?>(null) }
    var moveTargetIds by remember { mutableStateOf<Set<Long>?>(null) }
    var deleteFolderConfirm by remember { mutableStateOf<Bookmark?>(null) }
    var deleteSelectedConfirm by remember { mutableStateOf(false) }

    val inSelectionMode = selectedIds.isNotEmpty()
    val deletedText = stringResource(R.string.bookmarks_deleted)
    val undoText = stringResource(R.string.bookmarks_undo)
    val rootLabel = stringResource(R.string.bookmarks_root)

    // 返回优先级：退出多选 → 关闭搜索 → 返回上级文件夹
    BackHandler(enabled = inSelectionMode || uiState.isSearching || uiState.breadcrumbs.isNotEmpty()) {
        when {
            inSelectionMode -> selectedIds = emptySet()
            uiState.isSearching -> viewModel.closeSearch()
            uiState.breadcrumbs.isNotEmpty() -> viewModel.navigateToCrumb(uiState.breadcrumbs.lastIndex - 1)
        }
    }

    LaunchedEffect(uiState.isSearching) {
        if (uiState.isSearching) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(uiState.breadcrumbs.size) {
        if (uiState.breadcrumbs.isNotEmpty()) {
            breadcrumbListState.animateScrollToItem(uiState.breadcrumbs.size)
        }
    }

    fun requestDeleteItem(item: Bookmark) {
        if (item.isFolder) {
            deleteFolderConfirm = item
        } else {
            viewModel.delete(item)
            scope.launch {
                val res = snackbarHostState.showSnackbar(
                    message = deletedText,
                    actionLabel = undoText,
                    duration = SnackbarDuration.Short,
                )
                if (res == SnackbarResult.ActionPerformed) {
                    viewModel.restore(item)
                }
            }
        }
    }

    val pageBackground = MaterialTheme.qiListBackdrop
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pageBackground,
        snackbarHost = { QiSnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!inSelectionMode && !uiState.isSearching) {
                Box {
                    FloatingActionButton(
                        onClick = { showFabMenu = true },
                        shape = QiShapes.Card,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.bookmarks_add),
                        )
                    }
                    ChromePopupMenu(
                        expanded = showFabMenu,
                        onDismissRequest = { showFabMenu = false },
                        minWidth = 188.dp,
                    ) {
                        ChromePopupMenuItem(
                            text = stringResource(R.string.bookmarks_new_bookmark),
                            leadingIcon = Icons.Rounded.BookmarkAdd,
                            onClick = {
                                showFabMenu = false
                                showCreateBookmarkDialog = true
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.bookmarks_new_folder),
                            leadingIcon = Icons.Rounded.CreateNewFolder,
                            onClick = {
                                showFabMenu = false
                                showCreateFolderDialog = true
                            },
                        )
                    }
                }
            }
        },
        topBar = {
            QiTopAppBar(
                scrollBehavior = scrollBehavior,
                containerColor = if (inSelectionMode) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    pageBackground
                },
                title = {
                    when {
                        inSelectionMode -> {
                            Text(
                                text = stringResource(R.string.bookmarks_selected_count, selectedIds.size),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        else -> {
                            AnimatedContent(
                                targetState = uiState.isSearching,
                                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                                label = "bookmarks_search_title",
                            ) { searching ->
                                if (searching) {
                                    QiSearchTopBar(
                                        value = uiState.searchQuery,
                                        onValueChange = viewModel::updateSearchQuery,
                                        placeholder = stringResource(R.string.bookmarks_search_hint),
                                        clearContentDescription = stringResource(R.string.bookmarks_close_search),
                                        onSearch = { keyboardController?.hide() },
                                        onClose = viewModel::closeSearch,
                                        focusRequester = searchFocusRequester,
                                    )
                                } else {
                                    Text(
                                        text = uiState.breadcrumbs.lastOrNull()?.title
                                            ?: stringResource(R.string.bookmarks_title),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            when {
                                inSelectionMode -> selectedIds = emptySet()
                                uiState.isSearching -> viewModel.closeSearch()
                                uiState.breadcrumbs.isNotEmpty() -> {
                                    viewModel.navigateToCrumb(uiState.breadcrumbs.lastIndex - 1)
                                }
                                else -> onBack()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (inSelectionMode) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.bookmarks_back),
                        )
                    }
                },
                actions = {
                    when {
                        inSelectionMode -> {
                            IconButton(
                                onClick = {
                                    val allIds = uiState.items.map { it.id }.toSet()
                                    selectedIds = if (selectedIds.size == allIds.size) emptySet() else allIds
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SelectAll,
                                    contentDescription = stringResource(R.string.bookmarks_select_all),
                                )
                            }
                            IconButton(onClick = { moveTargetIds = selectedIds }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                    contentDescription = stringResource(R.string.bookmarks_move),
                                )
                            }
                            IconButton(onClick = { deleteSelectedConfirm = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.bookmarks_delete),
                                )
                            }
                        }
                        uiState.isSearching -> Unit
                        else -> {
                            IconButton(onClick = viewModel::startSearch) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = stringResource(R.string.bookmarks_search),
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .imePadding(),
        ) {
            if (isIncognitoContext) {
                QiIncognitoContextBanner(text = stringResource(R.string.bookmarks_incognito_context))
            }
            if (!uiState.isSearching && uiState.breadcrumbs.isNotEmpty()) {
                LazyRow(
                    state = breadcrumbListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { viewModel.navigateToCrumb(-1) },
                            label = {
                                Text(
                                    text = rootLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 120.dp),
                                )
                            },
                        )
                    }
                    itemsIndexed(uiState.breadcrumbs) { idx, crumb ->
                        FilterChip(
                            selected = idx == uiState.breadcrumbs.lastIndex,
                            onClick = { viewModel.navigateToCrumb(idx) },
                            label = {
                                Text(
                                    text = crumb.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 160.dp),
                                )
                            },
                        )
                    }
                }
            }

            if (uiState.items.isEmpty()) {
                QiEmptyState(
                    title = if (uiState.isSearching) {
                        stringResource(R.string.bookmarks_no_results)
                    } else {
                        stringResource(R.string.bookmarks_empty)
                    },
                    icon = if (uiState.isSearching) Icons.Rounded.Search else Icons.Rounded.BookmarkBorder,
                    modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .qiMaxContentWidth()
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 8.dp,
                        bottom = innerPadding.calculateBottomPadding() + 88.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(items = uiState.items, key = { _, item -> item.id }) { idx, item ->
                        val isSelected = item.id in selectedIds
                        val parentName = if (uiState.isSearching && uiState.searchQuery.isNotBlank()) {
                            item.parentId?.let { uiState.folderNamesById[it] } ?: rootLabel
                        } else {
                            null
                        }
                        BookmarkItemCard(
                            item = item,
                            position = chromeCardPosition(idx, uiState.items.size),
                            isSelected = isSelected,
                            inSelectionMode = inSelectionMode,
                            parentName = parentName,
                            onClick = {
                                if (inSelectionMode) {
                                    selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                } else if (item.isFolder) {
                                    viewModel.enterFolder(item)
                                } else {
                                    onOpenUrl(item.url)
                                }
                            },
                            onLongClick = {
                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                            },
                            onOpenInIncognito = { onOpenUrlInNewTab(item.url, true) },
                            onEdit = { editingItem = item },
                            onMove = { moveTargetIds = setOf(item.id) },
                            onDelete = { requestDeleteItem(item) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            onConfirm = { name ->
                viewModel.createFolder(name)
                showCreateFolderDialog = false
            },
            onDismiss = { showCreateFolderDialog = false },
        )
    }

    if (showCreateBookmarkDialog) {
        CreateBookmarkDialog(
            onConfirm = { title, url ->
                viewModel.createBookmark(title, url)
                showCreateBookmarkDialog = false
            },
            onDismiss = { showCreateBookmarkDialog = false },
        )
    }

    editingItem?.let { item ->
        val targetFolders = remember(item, uiState.allFolders) {
            viewModel.availableTargetFolders(setOf(item.id))
        }
        EditBookmarkDialog(
            item = item,
            targetFolders = targetFolders,
            rootLabel = rootLabel,
            onConfirm = { title, url, parentId ->
                viewModel.updateItem(item, title, url, parentId)
                editingItem = null
            },
            onDismiss = { editingItem = null },
        )
    }

    moveTargetIds?.let { idsToMove ->
        val targetFolders = remember(idsToMove, uiState.allFolders) {
            viewModel.availableTargetFolders(idsToMove)
        }
        MoveBookmarksDialog(
            idsToMove = idsToMove,
            initialParentId = uiState.currentParentId,
            targetFolders = targetFolders,
            rootLabel = rootLabel,
            onConfirm = { targetParentId ->
                viewModel.moveItems(idsToMove, targetParentId)
                moveTargetIds = null
                selectedIds = emptySet()
            },
            onDismiss = { moveTargetIds = null },
        )
    }

    deleteFolderConfirm?.let { folder ->
        DeleteFolderConfirmDialog(
            folder = folder,
            onConfirm = {
                viewModel.delete(folder)
                deleteFolderConfirm = null
            },
            onDismiss = { deleteFolderConfirm = null },
        )
    }

    if (deleteSelectedConfirm) {
        DeleteSelectedBookmarksDialog(
            count = selectedIds.size,
            onConfirm = {
                viewModel.deleteMany(selectedIds)
                selectedIds = emptySet()
                deleteSelectedConfirm = false
            },
            onDismiss = { deleteSelectedConfirm = false },
        )
    }
}
