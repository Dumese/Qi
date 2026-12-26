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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.model.AddressSuggestion
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import kotlin.math.roundToInt

@Composable
internal fun AddressEditOverlay(
    visible: Boolean,
    isFromNewTab: Boolean,
    ntpSearchBoxTopPx: Float?,
    currentUrl: String,
    clipboardUrl: String?,
    suggestions: List<AddressSuggestion>,
    searchEngines: List<SearchEngine> = SearchEngine.BuiltIn,
    activeSearchEngine: SearchEngine,
    onQueryChanged: (String) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSubmit: (String) -> Unit,
    onCopyCurrentUrl: () -> Unit,
    onShareCurrentUrl: () -> Unit,
    onDismiss: () -> Unit,
) {
    val glide = remember { Animatable(0f) }
    var isMounted by remember { mutableStateOf(visible) }

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val restingTopBarTopPx = statusBarTopPx + with(density) { 10.dp.toPx() }
    val travelY = if (isFromNewTab && ntpSearchBoxTopPx != null && ntpSearchBoxTopPx > restingTopBarTopPx) {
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

    LaunchedEffect(visible) {
        if (visible) {
            isMounted = true
            // 等待首帧布局完成，确保滑动每一帧都平滑渲染
            withFrameNanos { }
            glide.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
            focusRequester.requestFocus()
        } else if (isMounted) {
            glide.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            )
            isMounted = false
        }
    }

    if (!isMounted && !visible) return

    // 所有逐帧动画值都延迟到 draw/layout 阶段读取，避免整个输入框与建议列表 60/120fps 重组
    val isVisibleNow by rememberUpdatedState(visible)
    val suggestionSlideMaxPx = with(density) { (-8.dp).toPx() }
    val startPadRestPx = with(density) { (if (travelY > 0f) 24.dp else 48.dp).toPx() }
    val endPadRestPx = with(density) { (if (travelY > 0f) 24.dp else 92.dp).toPx() }
    val padTargetPx = with(density) { 12.dp.toPx() }
    val pillHeightRestPx = with(density) { (if (travelY > 0f) 52.dp else 40.dp).toPx() }
    val pillHeightTargetPx = with(density) { 44.dp.toPx() }
    val topPadRestPx = with(density) { (if (travelY > 0f) 10.dp else 8.dp).toPx() }
    val topPadTargetPx = with(density) { 10.dp.toPx() }
    val bottomPadPx = with(density) { 10.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // 与 Chrome 145 一致：进入瞬间清场为纯底色，退出末段才快速淡出，杜绝双层搜索框与 Logo 重影
                val p = glide.value
                alpha = if (isVisibleNow) (p / 0.06f).coerceIn(0f, 1f) else (p / 0.22f).coerceIn(0f, 1f)
            }
            .background(MaterialTheme.colorScheme.surface)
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
                .imePadding(),
        ) {
            // 胶囊内部集成搜索引擎徽标（对齐 Chrome 145），布局阶段插值避免每帧重组
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val inv = 1f - glide.value
                        translationY = if (travelY > 0f) travelY * inv else 0f
                    }
                    .layout { measurable, constraints ->
                        val inv = 1f - glide.value
                        val startPx = (padTargetPx + (startPadRestPx - padTargetPx) * inv).roundToInt()
                        val endPx = (padTargetPx + (endPadRestPx - padTargetPx) * inv).roundToInt()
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
                    shape = RoundedCornerShape(percent = 50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable { showEngineMenu = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isFromNewTab) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .graphicsLayer { alpha = 1f - glide.value },
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .graphicsLayer { alpha = if (isFromNewTab) glide.value else 1f }
                                    .background(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = activeSearchEngine.name.take(1),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            ChromePopupMenu(
                                expanded = showEngineMenu,
                                onDismissRequest = { showEngineMenu = false },
                                minWidth = 176.dp,
                            ) {
                                searchEngines.forEach { engine ->
                                    ChromePopupMenuItem(
                                        text = engine.name,
                                        tint = if (engine.id == activeSearchEngine.id) {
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

            // Suggestions & quick actions fade in cleanly once the pill glides near the top
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .graphicsLayer {
                        val cAlpha = ((glide.value - 0.38f) / 0.62f).coerceIn(0f, 1f)
                        alpha = cAlpha
                        translationY = suggestionSlideMaxPx * (1f - cAlpha)
                    }
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Quick actions for current page URL (shown only before user edits input)
                if (currentUrl.isNotBlank() && fieldValue.text == currentUrl) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(onClick = onCopyCurrentUrl) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.browser_copy))
                            }
                            TextButton(onClick = onShareCurrentUrl) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.browser_share))
                            }
                            TextButton(
                                onClick = {
                                    fieldValue = TextFieldValue(
                                        text = currentUrl,
                                        selection = TextRange(currentUrl.length),
                                    )
                                    focusRequester.requestFocus()
                                    keyboardController?.show()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.browser_edit))
                            }
                        }
                    }
                }

                // Clipboard URL suggestion card (matches Chrome 145 rounded suggestion card)
                if (!clipboardUrl.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSubmit(clipboardUrl) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                    text = clipboardUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Local suggestions (bookmarks & history, grouped rounded cards matching Chrome 145)
                if (suggestions.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                        ) {
                            items(items = suggestions, key = { it.key }) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSubmit(item.url) }
                                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = when (item) {
                                            is AddressSuggestion.BookmarkItem -> Icons.Rounded.Bookmark
                                            is AddressSuggestion.HistoryItem -> Icons.Rounded.History
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = item.url,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            fieldValue = TextFieldValue(
                                                text = item.url,
                                                selection = TextRange(item.url.length),
                                            )
                                            onQueryChanged(item.url)
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.NorthWest,
                                            contentDescription = stringResource(R.string.browser_edit),
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
