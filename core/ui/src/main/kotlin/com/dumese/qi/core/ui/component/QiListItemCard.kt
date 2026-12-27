package com.dumese.qi.core.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.qiCardContainer
import com.dumese.qi.core.designsystem.theme.qiCardSelected

/**
 * Chrome 145 分组列表卡片：分段圆角 + 语义底色 + 统一行结构。
 *
 * 结构：`[leading 40dp 图标/头像]` — `14dp` — `[主标题 + 最多 2 行副标题/徽章]` — `8dp` — `[trailing 行尾区]`。
 * 行尾区最多 1 个主交互控件 + 1 个 `⋮` 溢出菜单按钮；删除等破坏性操作收入溢出菜单。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QiListItemCard(
    position: ChromeCardPosition,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    minHeight: Dp = 56.dp,
    horizontalInset: Dp = 16.dp,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
    leadingGap: Dp = 14.dp,
    trailingGap: Dp = 8.dp,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = chromeCardShape(position)
    val interactionModifier = when {
        onClick != null && onLongClick != null -> Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
        )
        onClick != null -> Modifier.clickable(onClick = onClick)
        else -> Modifier
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalInset)
            .clip(shape)
            .then(interactionModifier),
        shape = shape,
        color = if (selected) MaterialTheme.qiCardSelected else MaterialTheme.qiCardContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                leading()
                Spacer(modifier = Modifier.width(leadingGap))
            }
            Column(modifier = Modifier.weight(1f), content = content)
            if (trailing != null) {
                Spacer(modifier = Modifier.width(trailingGap))
                trailing()
            }
        }
    }
}
