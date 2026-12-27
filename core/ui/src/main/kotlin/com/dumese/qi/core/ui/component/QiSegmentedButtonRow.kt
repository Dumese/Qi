package com.dumese.qi.core.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.tabularNumbers

/**
 * 单选分段胶囊按钮组。
 *
 * 外框使用对称全圆角 `drawRoundRect(..., Stroke)` 统一绘制，内部使用垂直分割线，
 * 避免 Material 3 `SegmentedButton` 首尾非对称圆角触发 `Path.Op.DIFFERENCE` 在部分机型
 * 上丢边。
 */
@Composable
fun <T> QiSegmentedButtonRow(
    options: List<T>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showSelectedIcon: Boolean = true,
    tabularLabel: Boolean = false,
) {
    if (options.isEmpty()) return
    val outlineColor = if (enabled) {
        MaterialTheme.colorScheme.outline
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(40.dp)
            .drawWithContent {
                drawContent()
                val strokePx = 1.dp.toPx()
                if (options.size > 1) {
                    val segmentWidth = size.width / options.size
                    for (i in 1 until options.size) {
                        val x = segmentWidth * i
                        drawLine(
                            color = outlineColor,
                            start = Offset(x, strokePx),
                            end = Offset(x, size.height - strokePx),
                            strokeWidth = strokePx,
                        )
                    }
                }
                val halfStroke = strokePx / 2f
                val radius = ((size.height - strokePx) / 2f).coerceAtLeast(0f)
                drawRoundRect(
                    color = outlineColor,
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(width = strokePx),
                )
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                QiSegmentedButtonItem(
                    text = label(option),
                    selected = option == selectedOption,
                    enabled = enabled,
                    showSelectedIcon = showSelectedIcon,
                    tabularLabel = tabularLabel,
                    onClick = { onSelect(option) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun QiSegmentedButtonItem(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    showSelectedIcon: Boolean,
    tabularLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(containerColor)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showSelectedIcon) {
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(tween(150)) + expandHorizontally(tween(150)),
                exit = ExitTransition.None,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
            }
        }
        val baseStyle = MaterialTheme.typography.labelLarge
        Text(
            text = text,
            style = if (tabularLabel) baseStyle.tabularNumbers() else baseStyle,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
