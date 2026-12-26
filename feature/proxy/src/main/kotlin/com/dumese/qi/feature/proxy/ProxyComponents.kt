package com.dumese.qi.feature.proxy

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.proxy.DefaultProxyController
import com.dumese.qi.core.proxy.ProxyShareLinkParser
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.chromeCardShape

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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleCollapse)
            .padding(start = 28.dp, end = 8.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onEdit) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.proxy_edit_subscription),
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onRefresh, enabled = !isRefreshing) {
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
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = stringResource(R.string.proxy_delete),
                modifier = Modifier.size(18.dp),
            )
        }
        Icon(
            imageVector = if (collapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ProxyNodeCard(
    positionIndex: Int,
    groupSize: Int,
    node: ProxyNode,
    selected: Boolean,
    onSelect: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    val shape = chromeCardShape(chromeCardPosition(positionIndex, groupSize))
    Box {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(shape)
                .combinedClickable(
                    onClick = onSelect,
                    onLongClick = { showMenu = true },
                ),
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected, onClick = null)
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = node.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val hasPinSha256 = remember(node.outboundJson) {
                        ProxyShareLinkParser.hasPinSha256(node.outboundJson)
                    }
                    Text(
                        text = if (hasPinSha256) "${node.protocol} · pinSHA256" else node.protocol,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val latencyText = when (val ms = node.latencyMs) {
                    null -> "—"
                    DefaultProxyController.LATENCY_UDP_UNSUPPORTED -> "UDP"
                    in 0..Int.MAX_VALUE -> "${ms}ms"
                    else -> stringResource(R.string.proxy_timeout)
                }
                val latencyColor = when (val ms = node.latencyMs) {
                    null, DefaultProxyController.LATENCY_UDP_UNSUPPORTED -> MaterialTheme.colorScheme.onSurfaceVariant
                    in 0..149 -> Color(0xFF2E7D32)
                    in 150..399 -> Color(0xFFEF6C00)
                    else -> MaterialTheme.colorScheme.error
                }
                Text(
                    text = latencyText,
                    color = latencyColor,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.proxy_delete),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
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
