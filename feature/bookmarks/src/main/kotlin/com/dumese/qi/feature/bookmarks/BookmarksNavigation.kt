package com.dumese.qi.feature.bookmarks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.clip
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.chromeCardShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.data.repository.BookmarkRepository
import com.dumese.qi.core.model.Bookmark
import com.dumese.qi.core.ui.component.QiEmptyState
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
    onBack: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
) {
    entry<BookmarksNavKey> {
        BookmarksRoute(onBack = onBack, onOpenUrl = onOpenUrl)
    }
}

data class FolderCrumb(
    val id: Long?,
    val title: String,
)

data class BookmarksUiState(
    val breadcrumbs: List<FolderCrumb> = emptyList(),
    val items: List<Bookmark> = emptyList(),
    val searchQuery: String = "",
    val isSearching: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BookmarksViewModel @Inject constructor(
    private val bookmarkRepository: BookmarkRepository,
) : ViewModel() {

    private val folderStack = MutableStateFlow<List<FolderCrumb>>(emptyList())
    private val searchQuery = MutableStateFlow("")
    private val isSearching = MutableStateFlow(false)

    private val currentParentId = folderStack.map { it.lastOrNull()?.id }

    val uiState: StateFlow<BookmarksUiState> = combine(
        folderStack,
        searchQuery,
        isSearching,
        combine(currentParentId, searchQuery, isSearching) { parentId, query, searching ->
            Triple(parentId, query, searching)
        }.flatMapLatest { (parentId, query, searching) ->
            if (searching && query.isNotBlank()) {
                bookmarkRepository.observeAll().map { all ->
                    val q = query.trim().lowercase()
                    all.filter {
                        !it.isFolder &&
                            (it.title.lowercase().contains(q) || it.url.lowercase().contains(q))
                    }
                }
            } else {
                bookmarkRepository.observeByParent(parentId)
            }
        },
    ) { crumbs, query, searching, items ->
        BookmarksUiState(
            breadcrumbs = crumbs,
            items = items,
            searchQuery = query,
            isSearching = searching,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BookmarksUiState(),
    )

    fun enterFolder(folder: Bookmark) {
        if (!folder.isFolder) return
        folderStack.value = folderStack.value + FolderCrumb(folder.id, folder.title)
    }

    fun navigateToCrumb(index: Int) {
        folderStack.value = if (index < 0) emptyList() else folderStack.value.take(index + 1)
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
        val parentId = folderStack.value.lastOrNull()?.id
        viewModelScope.launch {
            bookmarkRepository.addFolder(name.trim(), parentId)
        }
    }

    fun rename(item: Bookmark, newTitle: String, newUrl: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            bookmarkRepository.update(
                item.copy(
                    title = newTitle.trim(),
                    url = if (item.isFolder) "" else newUrl.trim(),
                ),
            )
        }
    }

    fun delete(item: Bookmark) {
        viewModelScope.launch {
            bookmarkRepository.delete(item.id)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun BookmarksRoute(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    viewModel: BookmarksViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<Bookmark?>(null) }

    val pageBackground = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        containerColor = pageBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBackground,
                    scrolledContainerColor = pageBackground,
                ),
                title = {
                    AnimatedContent(
                        targetState = uiState.isSearching,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                        label = "bookmarks_search_title",
                    ) { searching ->
                        if (searching) {
                            TextField(
                                value = uiState.searchQuery,
                                onValueChange = viewModel::updateSearchQuery,
                                placeholder = { Text(stringResource(R.string.bookmarks_search_hint)) },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.fillMaxWidth(),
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
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (uiState.isSearching) viewModel.closeSearch()
                            else if (uiState.breadcrumbs.isNotEmpty()) {
                                viewModel.navigateToCrumb(uiState.breadcrumbs.lastIndex - 1)
                            } else {
                                onBack()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.bookmarks_back),
                        )
                    }
                },
                actions = {
                    if (uiState.isSearching) {
                        IconButton(onClick = viewModel::closeSearch) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.bookmarks_close_search),
                            )
                        }
                    } else {
                        IconButton(onClick = { showCreateFolderDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = stringResource(R.string.bookmarks_new_folder),
                            )
                        }
                        IconButton(onClick = viewModel::startSearch) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.bookmarks_search),
                            )
                        }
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
            if (!uiState.isSearching && uiState.breadcrumbs.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { viewModel.navigateToCrumb(-1) },
                            label = { Text(stringResource(R.string.bookmarks_root)) },
                        )
                    }
                    items(uiState.breadcrumbs.indices.toList()) { idx ->
                        val crumb = uiState.breadcrumbs[idx]
                        FilterChip(
                            selected = idx == uiState.breadcrumbs.lastIndex,
                            onClick = { viewModel.navigateToCrumb(idx) },
                            label = { Text(crumb.title) },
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
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(items = uiState.items, key = { _, item -> item.id }) { idx, item ->
                        var showMenu by remember { mutableStateOf(false) }
                        val shape = chromeCardShape(chromeCardPosition(idx, uiState.items.size))
                        Surface(
                            modifier = Modifier
                                .animateItem()
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(shape)
                                .combinedClickable(
                                    onClick = {
                                        if (item.isFolder) {
                                            viewModel.enterFolder(item)
                                        } else {
                                            onOpenUrl(item.url)
                                        }
                                    },
                                    onLongClick = { showMenu = true },
                                ),
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(10.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (item.isFolder) {
                                            Icons.Rounded.Folder
                                        } else {
                                            Icons.Rounded.Bookmark
                                        },
                                        contentDescription = null,
                                        tint = if (item.isFolder) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!item.isFolder) {
                                        Text(
                                            text = item.url,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Box {
                                    IconButton(onClick = { showMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = stringResource(R.string.bookmarks_edit),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    ChromePopupMenu(
                                        expanded = showMenu,
                                        onDismissRequest = { showMenu = false },
                                        minWidth = 172.dp,
                                    ) {
                                        ChromePopupMenuItem(
                                            text = stringResource(R.string.bookmarks_edit),
                                            leadingIcon = Icons.Rounded.Edit,
                                            onClick = {
                                                showMenu = false
                                                editingItem = item
                                            },
                                        )
                                        ChromePopupMenuItem(
                                            text = stringResource(R.string.bookmarks_delete),
                                            leadingIcon = Icons.Rounded.Delete,
                                            onClick = {
                                                showMenu = false
                                                viewModel.delete(item)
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

    if (showCreateFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text(stringResource(R.string.bookmarks_new_folder)) },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text(stringResource(R.string.bookmarks_folder_name)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createFolder(folderName)
                        showCreateFolderDialog = false
                    },
                    enabled = folderName.isNotBlank(),
                ) {
                    Text(stringResource(R.string.bookmarks_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) {
                    Text(stringResource(R.string.bookmarks_cancel))
                }
            },
        )
    }

    editingItem?.let { item ->
        var title by remember(item) { mutableStateOf(item.title) }
        var url by remember(item) { mutableStateOf(item.url) }
        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text(stringResource(R.string.bookmarks_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.bookmarks_field_title)) },
                        singleLine = true,
                    )
                    if (!item.isFolder) {
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            label = { Text(stringResource(R.string.bookmarks_field_url)) },
                            singleLine = true,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.rename(item, title, url)
                        editingItem = null
                    },
                    enabled = title.isNotBlank() && (item.isFolder || url.isNotBlank()),
                ) {
                    Text(stringResource(R.string.bookmarks_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingItem = null }) {
                    Text(stringResource(R.string.bookmarks_cancel))
                }
            },
        )
    }
}
