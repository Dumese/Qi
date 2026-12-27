package com.dumese.qi.feature.proxy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.proxy.DefaultProxyController
import com.dumese.qi.core.proxy.ProxyShareLinkParser
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiListItemCard
import com.dumese.qi.core.ui.component.QiStatusBadge
import com.dumese.qi.core.ui.component.QiStatusTone
import com.dumese.qi.core.ui.component.chromeCardPosition

/**
 * 可折叠订阅分组头：左侧标题 + 一行精简副信息，行尾仅保留
 * 刷新按钮 + ⋮（编辑/删除）+ 折叠箭头，符合设计规范的行尾上限。
 */
@Composable
internal fun SubscriptionGroupHeader(
    title: String,
    subtitle: String,
    collapsed: Boolean,
    isRefreshing: Boolean,
    onToggleCollapse: () -> Unit,
    onEdit: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleCollapse)
            .padding(start = 28.dp, end = 24.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRefresh, enabled = !isRefreshing, modifier = Modifier.size(40.dp)) {
            if (isRefreshing) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.proxy_refresh_subscription),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Box {
            IconButton(onClick = { showMenu = true }, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.proxy_more_options),
                    modifier = Modifier.size(18.dp),
                )
            }
            ChromePopupMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                minWidth = 176.dp,
            ) {
                ChromePopupMenuItem(
                    text = stringResource(R.string.proxy_edit_subscription),
                    leadingIcon = Icons.Rounded.Edit,
                    onClick = {
                        showMenu = false
                        onEdit()
                    },
                )
                ChromePopupMenuItem(
                    text = stringResource(R.string.proxy_delete),
                    leadingIcon = Icons.Rounded.Delete,
                    tint = MaterialTheme.colorScheme.error,
                    onClick = {
                        showMenu = false
                        onDelete()
                    },
                )
            }
        }
        Icon(
            imageVector = if (collapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun ProxyNodeCard(
    positionIndex: Int,
    groupSize: Int,
    node: ProxyNode,
    selected: Boolean,
    onSelect: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    QiListItemCard(
        position = chromeCardPosition(positionIndex, groupSize),
        modifier = modifier,
        selected = selected,
        minHeight = 64.dp,
        contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        leadingGap = 6.dp,
        onClick = onSelect,
        onLongClick = { showMenu = true },
        leading = { RadioButton(selected = selected, onClick = null) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val latencyText = when (val ms = node.latencyMs) {
                    null -> "—"
                    DefaultProxyController.LATENCY_UDP_UNSUPPORTED -> "UDP"
                    in 0..Int.MAX_VALUE -> "${ms}ms"
                    else -> stringResource(R.string.proxy_timeout)
                }
                val latencyTone = when (val ms = node.latencyMs) {
                    null, DefaultProxyController.LATENCY_UDP_UNSUPPORTED -> QiStatusTone.Neutral
                    in 0..149 -> QiStatusTone.Success
                    in 150..399 -> QiStatusTone.Warning
                    else -> QiStatusTone.Danger
                }
                QiStatusBadge(
                    text = latencyText,
                    tone = latencyTone,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.proxy_more_options),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    ChromePopupMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        minWidth = 172.dp,
                    ) {
                        ChromePopupMenuItem(
                            text = stringResource(R.string.proxy_test_node),
                            leadingIcon = Icons.Rounded.Speed,
                            onClick = {
                                showMenu = false
                                onTest()
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.proxy_delete),
                            leadingIcon = Icons.Rounded.Delete,
                            tint = MaterialTheme.colorScheme.error,
                            onClick = {
                                showMenu = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        },
    ) {
        Text(
            text = node.name,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val hasPinSha256 = remember(node.outboundJson) {
            ProxyShareLinkParser.hasPinSha256(node.outboundJson)
        }
        Text(
            text = if (hasPinSha256) "${node.protocol} · pinSHA256" else node.protocol,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) {
                contentColor.copy(alpha = 0.8f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
