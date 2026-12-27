package com.dumese.qi.feature.proxy

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.ProxySubscription
import com.dumese.qi.core.proxy.ProxyShareLinkParser
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiCardContainer
import com.dumese.qi.core.designsystem.theme.qiElevatedOverlay
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.QiSectionHeader
import com.dumese.qi.core.ui.component.QiSegmentedButtonRow
import com.dumese.qi.core.ui.component.QiSnackbarHost
import com.dumese.qi.core.ui.component.QiStatusBadge
import com.dumese.qi.core.ui.component.QiStatusTone
import com.dumese.qi.core.ui.component.QiTopAppBar
import com.dumese.qi.core.ui.component.qiMaxContentWidth
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProxyRoute(
    onBack: () -> Unit,
    viewModel: ProxyViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showAddMenu by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var editingSub by remember { mutableStateOf<ProxySubscription?>(null) }
    var deleteSubConfirm by remember { mutableStateOf<ProxySubscription?>(null) }
    val collapsedGroups = remember { mutableStateMapOf<Long, Boolean>() }

    val importedFormat = stringResource(R.string.proxy_imported_count)
    val refreshFailedText = stringResource(R.string.proxy_subscription_refresh_failed)
    val refreshFailedReasonFormat = stringResource(R.string.proxy_subscription_refresh_failed_reason)

    val pageBackground = MaterialTheme.qiListBackdrop
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pageBackground,
        snackbarHost = { QiSnackbarHost(snackbarHostState) },
        topBar = {
            QiTopAppBar(
                scrollBehavior = scrollBehavior,
                title = {
                    Text(
                        text = stringResource(R.string.proxy_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.proxy_back),
                        )
                    }
                },
                actions = {
                    Box {
                        FilledTonalIconButton(onClick = { showAddMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.proxy_add),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        ChromePopupMenu(
                            expanded = showAddMenu,
                            onDismissRequest = { showAddMenu = false },
                            minWidth = 200.dp,
                        ) {
                            ChromePopupMenuItem(
                                text = stringResource(R.string.proxy_add_subscription),
                                onClick = {
                                    showAddMenu = false
                                    showSubDialog = true
                                },
                            )
                            ChromePopupMenuItem(
                                text = stringResource(R.string.proxy_import_clipboard),
                                onClick = {
                                    showAddMenu = false
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    viewModel.importClipboard(text) { count ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(importedFormat.format(count))
                                        }
                                    }
                                },
                            )
                            ChromePopupMenuItem(
                                text = stringResource(R.string.proxy_manual_node),
                                onClick = {
                                    showAddMenu = false
                                    showManualDialog = true
                                },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.qiElevatedOverlay, tonalElevation = 0.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    Row(
                        modifier = Modifier
                            .qiMaxContentWidth()
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = viewModel::testAllNodes,
                            enabled = !uiState.isTesting && uiState.nodes.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (uiState.isTesting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.proxy_test_all))
                        }
                        Button(
                            onClick = { viewModel.setAutoSelect(!uiState.autoSelect) },
                            enabled = uiState.nodes.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(
                                    if (uiState.autoSelect) {
                                        R.string.proxy_auto_select_on
                                    } else {
                                        R.string.proxy_auto_select
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        val isStarting = uiState.status.runtimeState == ProxyRuntimeState.Starting
        val isRunning = uiState.status.runtimeState == ProxyRuntimeState.Running
        val nodeUnreachable = isRunning && uiState.status.forwardingHealthy == false
        val hasPinSha256Nodes = remember(uiState.nodes) {
            uiState.nodes.any { ProxyShareLinkParser.hasPinSha256(it.outboundJson) }
        }
        val nodesBySub = remember(uiState.nodes) { uiState.nodes.groupBy { it.subscriptionId } }
        val manualNodes = nodesBySub[null].orEmpty()

        LazyColumn(
            modifier = Modifier
                .qiMaxContentWidth()
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "status_card") {
                val statusTitle = when (uiState.status.runtimeState) {
                    ProxyRuntimeState.Running -> stringResource(R.string.proxy_status_on)
                    ProxyRuntimeState.Starting -> stringResource(R.string.proxy_status_starting)
                    ProxyRuntimeState.Error -> stringResource(R.string.proxy_status_error)
                    ProxyRuntimeState.Stopped -> stringResource(R.string.proxy_status_off)
                }
                val statusBadgeText = when (uiState.status.runtimeState) {
                    ProxyRuntimeState.Running -> if (nodeUnreachable) {
                        stringResource(R.string.proxy_badge_unreachable)
                    } else {
                        stringResource(R.string.proxy_badge_connected)
                    }
                    ProxyRuntimeState.Starting -> stringResource(R.string.proxy_badge_connecting)
                    ProxyRuntimeState.Error -> stringResource(R.string.proxy_badge_error)
                    ProxyRuntimeState.Stopped -> stringResource(R.string.proxy_badge_disconnected)
                }
                val statusBadgeTone = when (uiState.status.runtimeState) {
                    ProxyRuntimeState.Running -> if (nodeUnreachable) QiStatusTone.Warning else QiStatusTone.Neutral
                    ProxyRuntimeState.Starting -> QiStatusTone.Warning
                    ProxyRuntimeState.Error -> QiStatusTone.Danger
                    ProxyRuntimeState.Stopped -> QiStatusTone.Neutral
                }
                Surface(
                    shape = QiShapes.GroupOuter,
                    color = MaterialTheme.qiCardContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = statusTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    QiStatusBadge(text = statusBadgeText, tone = statusBadgeTone)
                                }
                                uiState.status.selectedNodeName?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (isStarting) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .padding(end = 10.dp)
                                        .size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                            Switch(
                                checked = isRunning || isStarting,
                                enabled = !isStarting,
                                onCheckedChange = viewModel::toggleProxy,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        QiSegmentedButtonRow(
                            options = ProxyMode.entries,
                            selectedOption = uiState.status.mode,
                            onSelect = viewModel::setMode,
                            label = { mode ->
                                when (mode) {
                                    ProxyMode.Rule -> stringResource(R.string.proxy_mode_rule)
                                    ProxyMode.Global -> stringResource(R.string.proxy_mode_global)
                                    ProxyMode.Direct -> stringResource(R.string.proxy_mode_direct)
                                }
                            },
                        )
                        uiState.status.lastError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        if (nodeUnreachable) {
                            Text(
                                text = stringResource(R.string.proxy_error_node_unreachable),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        if (hasPinSha256Nodes) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isStarting) {
                                        viewModel.setAllowPinSha256Insecure(!uiState.status.allowPinSha256Insecure)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.proxy_allow_pin_sha256_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = stringResource(R.string.proxy_allow_pin_sha256_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = uiState.status.allowPinSha256Insecure,
                                    enabled = !isStarting,
                                    onCheckedChange = viewModel::setAllowPinSha256Insecure,
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.subscriptions.isEmpty() && uiState.nodes.isEmpty()) {
                item(key = "empty") {
                    Box(modifier = Modifier.fillParentMaxHeight(0.6f)) {
                        QiEmptyState(
                            title = stringResource(R.string.proxy_empty_nodes),
                            icon = Icons.Rounded.VpnKey,
                            description = stringResource(R.string.proxy_empty_nodes_desc),
                            actionLabel = stringResource(R.string.proxy_add_subscription),
                            onAction = { showSubDialog = true },
                        )
                    }
                }
            } else {
                uiState.subscriptions.forEach { sub ->
                    val subNodes = nodesBySub[sub.id].orEmpty()
                    val isCollapsed = collapsedGroups[sub.id] == true
                    val isRefreshing = sub.id in uiState.refreshingSubIds
                    item(key = "sub_header_${sub.id}") {
                        SubscriptionGroupHeader(
                            title = sub.name,
                            subtitle = subscriptionSubtitle(
                                nodeCount = subNodes.size,
                                updateViaProxy = sub.updateViaProxy,
                                lastUpdatedAt = sub.lastUpdatedAt,
                            ),
                            collapsed = isCollapsed,
                            isRefreshing = isRefreshing,
                            onToggleCollapse = { collapsedGroups[sub.id] = !isCollapsed },
                            onEdit = { editingSub = sub },
                            onRefresh = {
                                viewModel.refreshSubscription(sub) { result ->
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            when {
                                                result.success -> importedFormat.format(result.importedCount)
                                                !result.errorReason.isNullOrBlank() ->
                                                    refreshFailedReasonFormat.format(result.errorReason)
                                                else -> refreshFailedText
                                            },
                                        )
                                    }
                                }
                            },
                            onDelete = { deleteSubConfirm = sub },
                        )
                    }
                    if (!isCollapsed) {
                        itemsIndexed(
                            items = subNodes,
                            key = { _, n -> "node_${n.id}" },
                        ) { idx, node ->
                            ProxyNodeCard(
                                positionIndex = idx,
                                groupSize = subNodes.size,
                                node = node,
                                selected = node.id == uiState.status.selectedNodeId,
                                onSelect = { viewModel.selectNode(node) },
                                onTest = { viewModel.testSingleNode(node) },
                                onDelete = { viewModel.deleteNode(node.id) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }

                if (manualNodes.isNotEmpty()) {
                    val manualCollapsed = collapsedGroups[MANUAL_GROUP_KEY] == true
                    item(key = "manual_header") {
                        QiSectionHeader(
                            title = stringResource(R.string.proxy_manual_group),
                            trailing = {
                                Icon(
                                    imageVector = if (manualCollapsed) {
                                        Icons.Rounded.ExpandMore
                                    } else {
                                        Icons.Rounded.ExpandLess
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            modifier = Modifier.clickable {
                                collapsedGroups[MANUAL_GROUP_KEY] = !manualCollapsed
                            },
                        )
                    }
                    if (!manualCollapsed) {
                        itemsIndexed(
                            items = manualNodes,
                            key = { _, n -> "node_${n.id}" },
                        ) { idx, node ->
                            ProxyNodeCard(
                                positionIndex = idx,
                                groupSize = manualNodes.size,
                                node = node,
                                selected = node.id == uiState.status.selectedNodeId,
                                onSelect = { viewModel.selectNode(node) },
                                onTest = { viewModel.testSingleNode(node) },
                                onDelete = { viewModel.deleteNode(node.id) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSubDialog) {
        AddSubscriptionDialog(
            onConfirm = { name, url ->
                viewModel.addSubscription(name, url) { result ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            when {
                                result.success -> importedFormat.format(result.importedCount)
                                !result.errorReason.isNullOrBlank() ->
                                    refreshFailedReasonFormat.format(result.errorReason)
                                else -> refreshFailedText
                            },
                        )
                    }
                }
                showSubDialog = false
            },
            onDismiss = { showSubDialog = false },
        )
    }

    if (showManualDialog) {
        AddManualNodeDialog(
            onConfirm = { name, link ->
                viewModel.addManualNode(name, link) { count ->
                    scope.launch { snackbarHostState.showSnackbar(importedFormat.format(count)) }
                }
                showManualDialog = false
            },
            onDismiss = { showManualDialog = false },
        )
    }

    editingSub?.let { sub ->
        EditSubscriptionDialog(
            subscription = sub,
            onConfirm = { updated ->
                viewModel.updateSubscription(updated)
                editingSub = null
            },
            onDismiss = { editingSub = null },
        )
    }

    deleteSubConfirm?.let { sub ->
        DeleteSubscriptionConfirmDialog(
            subscription = sub,
            onConfirm = {
                viewModel.deleteSubscription(sub.id)
                deleteSubConfirm = null
            },
            onDismiss = { deleteSubConfirm = null },
        )
    }
}

private const val MANUAL_GROUP_KEY = -1L

/** 订阅分组头副信息：`12 节点 · 走代理 · 2 小时前更新`。 */
@Composable
private fun subscriptionSubtitle(
    nodeCount: Int,
    updateViaProxy: Boolean,
    lastUpdatedAt: Long,
): String = buildString {
    append(stringResource(R.string.proxy_sub_nodes_short, nodeCount))
    append(" · ")
    append(
        if (updateViaProxy) {
            stringResource(R.string.proxy_via_proxy_short)
        } else {
            stringResource(R.string.proxy_via_direct_short)
        },
    )
    append(" · ")
    append(relativeUpdatedAt(lastUpdatedAt))
}

@Composable
private fun relativeUpdatedAt(timestamp: Long): String {
    if (timestamp <= 0L) return stringResource(R.string.proxy_updated_never)
    val elapsedMinutes = ((System.currentTimeMillis() - timestamp) / 60_000L).coerceAtLeast(0L)
    return when {
        elapsedMinutes < 1L -> stringResource(R.string.proxy_updated_just_now)
        elapsedMinutes < 60L -> stringResource(R.string.proxy_updated_minutes, elapsedMinutes)
        elapsedMinutes < 24L * 60L -> stringResource(R.string.proxy_updated_hours, elapsedMinutes / 60L)
        else -> stringResource(R.string.proxy_updated_days, elapsedMinutes / (24L * 60L))
    }
}
