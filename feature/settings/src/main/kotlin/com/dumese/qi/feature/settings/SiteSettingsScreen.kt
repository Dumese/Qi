package com.dumese.qi.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.data.repository.LocationProfileRepository
import com.dumese.qi.core.data.repository.SiteSettingRepository
import com.dumese.qi.core.model.LocationProfile
import com.dumese.qi.core.model.LocationSitePolicy
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.SiteFavicon
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.chromeCardShape
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SiteSettingsViewModel @Inject constructor(
    private val repo: SiteSettingRepository,
    private val locationProfileRepository: LocationProfileRepository,
    private val adBlockEngine: AdBlockEngine,
) : ViewModel() {
    val sites: StateFlow<List<SiteSetting>> = repo.observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val locationProfiles: StateFlow<List<LocationProfile>> = locationProfileRepository.observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun update(setting: SiteSetting) {
        viewModelScope.launch {
            repo.upsert(setting)
            adBlockEngine.setSiteWhitelisted(setting.host, !setting.adBlockEnabled)
        }
    }

    fun delete(host: String) {
        viewModelScope.launch {
            repo.delete(host)
            adBlockEngine.setSiteWhitelisted(host, false)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SiteSettingsRoute(
    onBack: () -> Unit,
    viewModel: SiteSettingsViewModel = hiltViewModel(),
) {
    val sites by viewModel.sites.collectAsStateWithLifecycle()
    val profiles by viewModel.locationProfiles.collectAsStateWithLifecycle()
    var editingSite by remember { mutableStateOf<SiteSetting?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    val filteredSites = remember(sites, searchQuery, isSearching) {
        val q = searchQuery.trim().lowercase()
        if (isSearching && q.isNotEmpty()) sites.filter { it.host.lowercase().contains(q) }
        else sites
    }

    BackHandler(enabled = isSearching) {
        isSearching = false
        searchQuery = ""
    }

    LaunchedEffect(isSearching) {
        if (isSearching) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val pageBackground = MaterialTheme.colorScheme.surfaceContainer
    val adblockOnLabel = stringResource(R.string.settings_site_adblock_on)
    val adblockOffLabel = stringResource(R.string.settings_site_adblock_off)
    val desktopOnLabel = stringResource(R.string.settings_site_desktop_on)
    val desktopOffLabel = stringResource(R.string.settings_site_desktop_off)
    val darkOnLabel = stringResource(R.string.settings_site_dark_on)
    val darkOffLabel = stringResource(R.string.settings_site_dark_off)
    val externalOnLabel = stringResource(R.string.settings_site_external_on)

    Scaffold(
        containerColor = pageBackground,
        floatingActionButton = {
            if (!isSearching) {
                FloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.settings_site_add),
                    )
                }
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBackground,
                    scrolledContainerColor = pageBackground,
                ),
                title = {
                    AnimatedContent(
                        targetState = isSearching,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                        label = "site_settings_search_title",
                    ) { searching ->
                        if (searching) {
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(stringResource(R.string.settings_site_search_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester),
                            )
                        } else {
                            Text(stringResource(R.string.settings_site_settings))
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (isSearching) {
                                isSearching = false
                                searchQuery = ""
                            } else {
                                onBack()
                            }
                        },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                actions = {
                    if (isSearching) {
                        IconButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) {
                                    searchQuery = ""
                                } else {
                                    isSearching = false
                                }
                            },
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.settings_cancel),
                            )
                        }
                    } else if (sites.isNotEmpty()) {
                        IconButton(onClick = { isSearching = true }) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.settings_site_search_hint),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (filteredSites.isEmpty()) {
            QiEmptyState(
                title = if (isSearching && searchQuery.isNotBlank()) {
                    stringResource(R.string.settings_site_no_results)
                } else {
                    stringResource(R.string.settings_site_settings_empty)
                },
                icon = if (isSearching) Icons.Rounded.Search else Icons.Rounded.Public,
                modifier = Modifier.padding(innerPadding),
            )
        } else LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(items = filteredSites, key = { _, s -> s.host }) { idx, site ->
                val shape = chromeCardShape(chromeCardPosition(idx, filteredSites.size))
                val locLabel = locationPolicyLabel(site.locationPolicy)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(shape)
                        .clickable { editingSite = site },
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(10.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            SiteFavicon(
                                url = "https://${site.host}",
                                modifier = Modifier.size(20.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = site.host,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = buildList {
                                    add(if (site.adBlockEnabled) adblockOnLabel else adblockOffLabel)
                                    site.desktopMode?.let { add(if (it) desktopOnLabel else desktopOffLabel) }
                                    site.forceDark?.let { add(if (it) darkOnLabel else darkOffLabel) }
                                    if (site.externalAppAllowed) add(externalOnLabel)
                                    if (site.locationPolicy != LocationSitePolicy.UseGlobal) add(locLabel)
                                }.joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        // 删除操作收进编辑弹窗，避免紧贴广告拦截开关引发误触
                        Switch(
                            checked = site.adBlockEnabled,
                            onCheckedChange = { viewModel.update(site.copy(adBlockEnabled = it)) },
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddSiteDialog(
            onConfirm = { host ->
                val fresh = SiteSetting(host = host)
                viewModel.update(fresh)
                showAddDialog = false
                editingSite = fresh
            },
            onDismiss = { showAddDialog = false },
        )
    }

    editingSite?.let { site ->
        SiteSettingEditDialog(
            site = site,
            profiles = profiles,
            onSave = { updated ->
                viewModel.update(updated)
                editingSite = null
            },
            onDelete = {
                viewModel.delete(site.host)
                editingSite = null
            },
            onDismiss = { editingSite = null },
        )
    }
}

@Composable
private fun AddSiteDialog(
    onConfirm: (host: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val normalizedHost = UrlResolver.extractHost(input.trim()).trim().lowercase()
        .takeIf { it.isNotBlank() && it.contains('.') && !it.contains(' ') }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_site_add)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.settings_site_host_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = normalizedHost != null,
                onClick = { normalizedHost?.let(onConfirm) },
            ) {
                Text(stringResource(R.string.settings_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_cancel))
            }
        },
    )
}

@Composable
private fun SiteSettingEditDialog(
    site: SiteSetting,
    profiles: List<LocationProfile>,
    onSave: (SiteSetting) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var adBlock by remember(site) { mutableStateOf(site.adBlockEnabled) }
    var externalAllowed by remember(site) { mutableStateOf(site.externalAppAllowed) }
    var desktopOverride by remember(site) { mutableStateOf(site.desktopMode) }
    var darkOverride by remember(site) { mutableStateOf(site.forceDark) }
    var locPolicy by remember(site) { mutableStateOf(site.locationPolicy) }
    var locProfileId by remember(site) { mutableStateOf(site.locationProfileId) }
    var cameraPermission by remember(site) { mutableStateOf(site.cameraPermission) }
    var microphonePermission by remember(site) { mutableStateOf(site.microphonePermission) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(site.host) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { adBlock = !adBlock },
                ) {
                    Text(stringResource(R.string.settings_site_adblock), modifier = Modifier.weight(1f))
                    Switch(checked = adBlock, onCheckedChange = { adBlock = it })
                }
                TriStateSegmentedField(
                    label = stringResource(R.string.settings_site_desktop_mode),
                    value = desktopOverride,
                    onValueChange = { desktopOverride = it },
                )
                TriStateSegmentedField(
                    label = stringResource(R.string.settings_site_force_dark),
                    value = darkOverride,
                    onValueChange = { darkOverride = it },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { externalAllowed = !externalAllowed },
                ) {
                    Text(stringResource(R.string.settings_site_allow_external_apps), modifier = Modifier.weight(1f))
                    Switch(checked = externalAllowed, onCheckedChange = { externalAllowed = it })
                }
                PermissionPolicyField(
                    label = stringResource(R.string.settings_site_camera_permission),
                    value = cameraPermission,
                    onValueChange = { cameraPermission = it },
                )
                PermissionPolicyField(
                    label = stringResource(R.string.settings_site_microphone_permission),
                    value = microphonePermission,
                    onValueChange = { microphonePermission = it },
                )
                Text(
                    stringResource(R.string.settings_site_location_policy),
                    style = MaterialTheme.typography.labelLarge,
                )
                LocationSitePolicy.entries.forEach { p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = locPolicy == p,
                                onClick = {
                                    locPolicy = p
                                    if (p == LocationSitePolicy.UseProfile && locProfileId == null) {
                                        locProfileId = profiles.firstOrNull()?.id
                                    }
                                },
                                role = Role.RadioButton,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = locPolicy == p, onClick = null)
                        Text(locationPolicyLabel(p), modifier = Modifier.padding(start = 8.dp))
                    }
                }
                if (locPolicy == LocationSitePolicy.UseProfile) {
                    if (profiles.isEmpty()) {
                        Text(
                            text = stringResource(R.string.settings_site_no_profiles),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        profiles.forEach { prof ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .selectable(
                                        selected = locProfileId == prof.id,
                                        onClick = { locProfileId = prof.id },
                                        role = Role.RadioButton,
                                    )
                                    .padding(start = 24.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = locProfileId == prof.id, onClick = null)
                                Text(
                                    text = prof.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                TextButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.settings_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        site.copy(
                            adBlockEnabled = adBlock,
                            desktopMode = desktopOverride,
                            forceDark = darkOverride,
                            externalAppAllowed = externalAllowed,
                            locationPolicy = locPolicy,
                            locationProfileId = if (locPolicy == LocationSitePolicy.UseProfile) locProfileId else null,
                            cameraPermission = cameraPermission,
                            microphonePermission = microphonePermission,
                        ),
                    )
                },
            ) { Text(stringResource(R.string.settings_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_cancel))
            }
        },
    )
}
