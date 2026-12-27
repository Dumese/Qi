package com.dumese.qi.feature.browser

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.common.url.ResolvedInput
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.model.AddressSuggestion
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiCardContainer
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import com.dumese.qi.core.designsystem.theme.qiPillContainer
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiAlertDialog
import com.dumese.qi.core.ui.component.QiListItemCard
import com.dumese.qi.core.ui.component.QiSiteAvatar
import com.dumese.qi.core.ui.component.chromeCardPosition
import kotlin.math.roundToInt

@Composable
internal fun AddressEditOverlay(
    visible: Boolean,
    bottomToolbar: Boolean,
    isFromNewTab: Boolean,
    isIncognito: Boolean,
    ntpSearchBoxTopPx: Float?,
    currentTitle: String,
    currentUrl: String,
    clipboardUrl: String?,
    suggestions: List<AddressSuggestion>,
    searchEngines: List<SearchEngine> = SearchEngine.BuiltIn,
    activeSearchEngine: SearchEngine,
    onQueryChanged: (String) -> Unit,
    onDeleteHistorySuggestion: (id: Long, currentQuery: String) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSelectOpenTab: (String) -> Unit = {},
    onSubmit: (String) -> Unit,
    onCopyCurrentUrl: () -> Unit,
    onShareCurrentUrl: () -> Unit,
    onDismiss: () -> Unit,
) {
    val glide = remember { Animatable(0f) }
    var isMounted by remember { mutableStateOf(visible) }
    var deleteCandidate by remember { mutableStateOf<AddressSuggestion.HistoryItem?>(null) }

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val restingTopBarTopPx = statusBarTopPx + with(density) { 10.dp.toPx() }
    val travelY = if (!bottomToolbar && isFromNewTab && ntpSearchBoxTopPx != null && ntpSearchBoxTopPx > restingTopBarTopPx) {
        ntpSearchBoxTopPx - restingTopBarTopPx
    } else {
        0f
    }

    var fieldValue by remember(currentUrl, visible) {
        mutableStateOf(
            TextFieldValue(
                text = currentUrl,
                selection = TextRange(0, currentUrl.length),
            ),
        )
    }
    var showEngineMenu by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val motionScheme = MaterialTheme.motionScheme

    LaunchedEffect(visible) {
        if (visible) {
            isMounted = true
            withFrameNanos { }
            glide.animateTo(
                targetValue = 1f,
                animationSpec = motionScheme.defaultSpatialSpec(),
            )
            focusRequester.requestFocus()
        } else if (isMounted) {
            glide.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
            )
            isMounted = false
        }
    }

    if (!isMounted && !visible) return

    val isVisibleNow by rememberUpdatedState(visible)
    val suggestionSlideMaxPx = with(density) { (if (bottomToolbar) 8.dp else -8.dp).toPx() }
    val startPadRestPx = with(density) { (if (travelY > 0f) 24.dp else 48.dp).toPx() }
    val endPadRestPx = with(density) { (if (travelY > 0f) 24.dp else 92.dp).toPx() }
    val padTargetPx = with(density) { 12.dp.toPx() }
    val pillHeightRestPx = with(density) { (if (travelY > 0f) 52.dp else 40.dp).toPx() }
    val pillHeightTargetPx = with(density) { 44.dp.toPx() }
    val topPadRestPx = with(density) { (if (travelY > 0f) 10.dp else 8.dp).toPx() }
    val topPadTargetPx = with(density) { 10.dp.toPx() }
    val bottomPadPx = with(density) { 10.dp.toPx() }

    val inputPill: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val inv = 1f - glide.value
                    translationY = if (travelY > 0f) travelY * inv else 0f
                }
                .layout { measurable, constraints ->
                    val inv = 1f - glide.value
                    val startPx = if (bottomToolbar) padTargetPx.roundToInt()
                    else (padTargetPx + (startPadRestPx - padTargetPx) * inv).roundToInt()
                    val endPx = if (bottomToolbar) padTargetPx.roundToInt()
                    else (padTargetPx + (endPadRestPx - padTargetPx) * inv).roundToInt()
                    val topPx = (topPadTargetPx + (topPadRestPx - topPadTargetPx) * inv).roundToInt()
                    val heightPx = (pillHeightTargetPx + (pillHeightRestPx - pillHeightTargetPx) * inv).roundToInt()
                    val innerWidth = (constraints.maxWidth - startPx - endPx).coerceAtLeast(0)
                    val placeable = measurable.measure(
                        constraints.copy(
                            minWidth = innerWidth,
                            maxWidth = innerWidth,
                            minHeight = heightPx,
                            maxHeight = heightPx,
                        ),
                    )
                    layout(constraints.maxWidth, heightPx + topPx + bottomPadPx.roundToInt()) {
                        placeable.placeRelative(startPx, topPx)
                    }
                },
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = QiShapes.Pill,
                color = MaterialTheme.qiPillContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.height(32.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(QiShapes.Pill)
                                .clickable { showEngineMenu = true },
                            shape = QiShapes.Pill,
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.size(18.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isFromNewTab && !bottomToolbar) {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .graphicsLayer { alpha = 1f - glide.value },
                                        )
                                    }
                                    Text(
                                        text = activeSearchEngine.name.take(1),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.graphicsLayer {
                                            alpha = if (isFromNewTab && !bottomToolbar) glide.value else 1f
                                        },
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                        ChromePopupMenu(
                            expanded = showEngineMenu,
                            onDismissRequest = { showEngineMenu = false },
                            minWidth = 176.dp,
                        ) {
                            searchEngines.forEach { engine ->
                                val isCurrent = engine.id == activeSearchEngine.id
                                ChromePopupMenuItem(
                                    text = engine.name,
                                    leadingIcon = if (isCurrent) Icons.Rounded.Check else null,
                                    tint = if (isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    onClick = {
                                        showEngineMenu = false
                                        onSelectSearchEngine(engine)
                                    },
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Box(modifier = Modifier.weight(1f)) {
                        if (fieldValue.text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.browser_address_hint),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        IncognitoImeScope(isIncognito = isIncognito) {
                            BasicTextField(
                                value = fieldValue,
                                onValueChange = {
                                    fieldValue = it
                                    onQueryChanged(it.text)
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    imeAction = ImeAction.Go,
                                    keyboardType = KeyboardType.Uri,
                                ),
                                keyboardActions = KeyboardActions(
                                    onGo = {
                                        if (fieldValue.text.isNotBlank()) {
                                            onSubmit(fieldValue.text)
                                        }
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                            )
                        }
                    }
                    if (fieldValue.text.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                fieldValue = TextFieldValue("")
                                onQueryChanged("")
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.browser_clear),
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    val suggestionPanel: @Composable (Modifier) -> Unit = { panelModifier ->
        Column(
            modifier = panelModifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val cAlpha = ((glide.value - 0.38f) / 0.62f).coerceIn(0f, 1f)
                    alpha = cAlpha
                    translationY = suggestionSlideMaxPx * (1f - cAlpha)
                }
                .padding(horizontal = 16.dp),
            verticalArrangement = if (bottomToolbar) {
                Arrangement.spacedBy(10.dp, Alignment.Bottom)
            } else {
                Arrangement.spacedBy(10.dp)
            },
        ) {
            if (currentUrl.isNotBlank() && fieldValue.text == currentUrl) {
                CurrentUrlHeaderCard(
                    title = currentTitle,
                    url = currentUrl,
                    isIncognito = isIncognito,
                    onCopy = onCopyCurrentUrl,
                    onShare = onShareCurrentUrl,
                    onEdit = {
                        fieldValue = TextFieldValue(
                            text = currentUrl,
                            selection = TextRange(currentUrl.length),
                        )
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    },
                )
            }

            if (!clipboardUrl.isNullOrBlank()) {
                Surface(
                    shape = QiShapes.GroupOuter,
                    color = MaterialTheme.qiCardContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(QiShapes.GroupOuter)
                        .clickable { onSubmit(clipboardUrl) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.browser_clipboard_visit),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = if (isIncognito) {
                                    stringResource(R.string.browser_incognito_clipboard_hidden)
                                } else {
                                    clipboardUrl
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            val trimmedQuery = fieldValue.text.trim()
            val showDirectAction = trimmedQuery.isNotEmpty() && trimmedQuery != currentUrl
            if (showDirectAction || suggestions.isNotEmpty()) {
                val rowCount = (if (showDirectAction) 1 else 0) + suggestions.size
                // 底栏模式下 LazyColumn 反向排布，需反转视觉索引以确保顶部上圆角、底部下圆角正确
                fun visualPosition(logicalIndex: Int): ChromeCardPosition {
                    val visualIndex = if (bottomToolbar) rowCount - 1 - logicalIndex else logicalIndex
                    return chromeCardPosition(visualIndex, rowCount)
                }
                LazyColumn(
                    reverseLayout = bottomToolbar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (showDirectAction) {
                        item(key = "__direct_action__") {
                            DirectActionRow(
                                position = visualPosition(0),
                                query = trimmedQuery,
                                engineName = activeSearchEngine.name,
                                onClick = { onSubmit(trimmedQuery) },
                            )
                        }
                    }
                    itemsIndexed(
                        items = suggestions,
                        key = { _, item -> item.key },
                    ) { idx, item ->
                        SuggestionItemRow(
                            position = visualPosition((if (showDirectAction) 1 else 0) + idx),
                            item = item,
                            query = trimmedQuery,
                            isIncognito = isIncognito,
                            onClick = {
                                when (item) {
                                    is AddressSuggestion.OpenTabItem -> onSelectOpenTab(item.tabId)
                                    is AddressSuggestion.RemoteSearchItem -> onSubmit(item.query)
                                    else -> onSubmit(item.url)
                                }
                            },
                            onLongClick = if (item is AddressSuggestion.HistoryItem && item.id > 0L) {
                                { deleteCandidate = item }
                            } else null,
                            onFill = {
                                val fillText = when (item) {
                                    is AddressSuggestion.RemoteSearchItem -> item.query
                                    else -> item.url
                                }
                                fieldValue = TextFieldValue(
                                    text = fillText,
                                    selection = TextRange(fillText.length),
                                )
                                onQueryChanged(fillText)
                            },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = glide.value
                alpha = if (isVisibleNow) (p / 0.06f).coerceIn(0f, 1f) else (p / 0.22f).coerceIn(0f, 1f)
            }
            .background(MaterialTheme.qiListBackdrop)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (bottomToolbar) {
                suggestionPanel(Modifier.weight(1f).padding(top = 8.dp))
                inputPill()
            } else {
                inputPill()
                suggestionPanel(Modifier.weight(1f))
            }
        }
    }

    deleteCandidate?.let { target ->
        QiAlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.browser_remove_suggestion_title)) },
            text = {
                Text(
                    text = target.title.ifBlank { target.url },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteHistorySuggestion(target.id, fieldValue.text)
                        deleteCandidate = null
                    },
                ) {
                    Text(stringResource(R.string.browser_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(stringResource(R.string.browser_cancel))
                }
            },
        )
    }
}

@Composable
private fun CurrentUrlHeaderCard(
    title: String,
    url: String,
    isIncognito: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    Surface(
        shape = QiShapes.GroupOuter,
        color = MaterialTheme.qiCardContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QiSiteAvatar(
                url = url,
                isIncognito = isIncognito,
                fallbackIcon = Icons.Rounded.Public,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title.ifBlank { UrlResolver.extractHost(url) },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.browser_copy),
                    modifier = Modifier.size(18.dp),
                )
            }
            Box {
                IconButton(onClick = { showMenu = true }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.browser_more),
                        modifier = Modifier.size(20.dp),
                    )
                }
                ChromePopupMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    minWidth = 168.dp,
                ) {
                    ChromePopupMenuItem(
                        text = stringResource(R.string.browser_share),
                        leadingIcon = Icons.Rounded.Share,
                        onClick = {
                            showMenu = false
                            onShare()
                        },
                    )
                    ChromePopupMenuItem(
                        text = stringResource(R.string.browser_edit),
                        leadingIcon = Icons.Rounded.Edit,
                        onClick = {
                            showMenu = false
                            onEdit()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectActionRow(
    position: ChromeCardPosition,
    query: String,
    engineName: String,
    onClick: () -> Unit,
) {
    val resolved = remember(query) { UrlResolver.resolve(query) }
    val isUrl = resolved is ResolvedInput.Url
    QiListItemCard(
        position = position,
        horizontalInset = 0.dp,
        minHeight = 64.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = onClick,
        leading = {
            QiSiteAvatar(
                url = if (isUrl) resolved.url else "",
                fallbackIcon = if (isUrl) Icons.Rounded.Public else Icons.Rounded.Search,
            )
        },
    ) {
        Text(
            text = if (isUrl) {
                resolved.url
            } else {
                query
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (isUrl) {
                stringResource(R.string.browser_open_url_action)
            } else {
                stringResource(R.string.browser_search_with_engine, engineName)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SuggestionItemRow(
    position: ChromeCardPosition,
    item: AddressSuggestion,
    query: String,
    isIncognito: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onFill: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val highlightColor = MaterialTheme.colorScheme.primary
    val titleText = remember(item.title, query, highlightColor) {
        highlightMatch(item.title, query, highlightColor)
    }
    val urlText = remember(item.url, query, highlightColor) {
        highlightMatch(UrlResolver.displayUrl(item.url), query, highlightColor)
    }
    QiListItemCard(
        position = position,
        modifier = modifier,
        horizontalInset = 0.dp,
        minHeight = 64.dp,
        contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        onClick = onClick,
        onLongClick = onLongClick,
        leading = {
            QiSiteAvatar(
                url = if (item is AddressSuggestion.RemoteSearchItem) "" else item.url,
                isIncognito = isIncognito,
                fallbackIcon = when (item) {
                    is AddressSuggestion.BookmarkItem -> Icons.Rounded.Bookmark
                    is AddressSuggestion.HistoryItem -> Icons.Rounded.History
                    is AddressSuggestion.OpenTabItem -> Icons.Rounded.Tab
                    is AddressSuggestion.RemoteSearchItem -> Icons.Rounded.Search
                },
            )
        },
        trailing = {
            IconButton(onClick = onFill, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.NorthWest,
                    contentDescription = stringResource(R.string.browser_edit),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        Text(
            text = titleText,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        when (item) {
            is AddressSuggestion.OpenTabItem -> {
                Text(
                    text = "${stringResource(R.string.browser_switch_to_open_tab)} · ${UrlResolver.displayUrl(item.url)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            is AddressSuggestion.RemoteSearchItem -> Unit
            else -> {
                Text(
                    text = urlText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun highlightMatch(
    text: String,
    query: String,
    highlightColor: androidx.compose.ui.graphics.Color,
): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    val startIdx = text.indexOf(query, ignoreCase = true)
    if (startIdx < 0) return AnnotatedString(text)
    val endIdx = (startIdx + query.length).coerceAtMost(text.length)
    return buildAnnotatedString {
        append(text)
        addStyle(
            style = SpanStyle(
                fontWeight = FontWeight.SemiBold,
                color = highlightColor,
            ),
            start = startIdx,
            end = endIdx,
        )
    }
}
