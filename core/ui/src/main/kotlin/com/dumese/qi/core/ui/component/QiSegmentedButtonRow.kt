package com.dumese.qi.core.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import kotlin.math.roundToInt

/**
 * M3E 风格无边框 Tonal 单选分段胶囊：底层托盘搭配弹性滑动选中滑块，
 * 避免传统硬描边与分段竖线的机械感，并与标签切换器胶囊视觉同源。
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
    val selectedIndex = options.indexOf(selectedOption).coerceAtLeast(0)
    val motionScheme = MaterialTheme.motionScheme
    val animatedIndex = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = motionScheme.fastSpatialSpec(),
        label = "segmented_indicator",
    )
    val trackColor = if (enabled) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
    }
    val indicatorColor = if (enabled) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(40.dp),
        shape = CircleShape,
        color = trackColor,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
        ) {
            val segmentWidth = maxWidth / options.size
            Box(
                modifier = Modifier
                    .offset {
                        val widthPx = segmentWidth.toPx()
                        val maxOffsetPx = (options.size - 1) * widthPx
                        IntOffset(
                            x = (animatedIndex.value * widthPx).coerceIn(0f, maxOffsetPx).roundToInt(),
                            y = 0,
                        )
                    }
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .background(
                        color = indicatorColor,
                        shape = CircleShape,
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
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
    val motionScheme = MaterialTheme.motionScheme
    val targetContentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val contentColor by animateColorAsState(
        targetValue = targetContentColor,
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "segmented_item_color",
    )
    Row(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showSelectedIcon) {
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(motionScheme.fastEffectsSpec()) +
                    expandHorizontally(motionScheme.fastSpatialSpec()),
                exit = ExitTransition.None,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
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
