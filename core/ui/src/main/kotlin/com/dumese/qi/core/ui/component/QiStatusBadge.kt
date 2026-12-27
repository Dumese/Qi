package com.dumese.qi.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiStatusColors
import com.dumese.qi.core.designsystem.theme.tabularNumbers

enum class QiStatusTone {
    Success,
    Warning,
    Danger,
    Neutral,
}

/**
 * 统一状态徽章：8dp 圆角、labelMedium + 等宽数字。
 * 用于延迟、连接态、M3U8、受保护、直播、不可续传等。
 */
@Composable
fun QiStatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: QiStatusTone = QiStatusTone.Neutral,
    icon: ImageVector? = null,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
) {
    val statusColors = MaterialTheme.qiStatusColors
    val resolvedContainer = if (containerColor == Color.Unspecified) {
        when (tone) {
            QiStatusTone.Success -> statusColors.successContainer
            QiStatusTone.Warning -> statusColors.warningContainer
            QiStatusTone.Danger -> statusColors.dangerContainer
            QiStatusTone.Neutral -> statusColors.neutralContainer
        }
    } else {
        containerColor
    }
    val resolvedContent = if (contentColor == Color.Unspecified) {
        when (tone) {
            QiStatusTone.Success -> statusColors.onSuccessContainer
            QiStatusTone.Warning -> statusColors.onWarningContainer
            QiStatusTone.Danger -> statusColors.onDangerContainer
            QiStatusTone.Neutral -> statusColors.onNeutralContainer
        }
    } else {
        contentColor
    }
    Row(
        modifier = modifier
            .background(color = resolvedContainer, shape = QiShapes.Compact)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedContent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.tabularNumbers(),
            color = resolvedContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
