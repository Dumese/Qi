package com.dumese.qi.feature.location

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditLocationAlt
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.data.repository.LocationProfileRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.location.CoordinateParser
import com.dumese.qi.core.location.LocationSpoofer
import com.dumese.qi.core.location.LocationProfileValidator
import com.dumese.qi.core.model.LocationProfile
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiCardContainer
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiAlertDialog
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.QiListItemCard
import com.dumese.qi.core.ui.component.QiModalBottomSheet
import com.dumese.qi.core.ui.component.QiSnackbarHost
import com.dumese.qi.core.ui.component.QiTopAppBar
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.qiMaxContentWidth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data object LocationNavKey : NavKey

@Serializable
data object MapPickerNavKey : NavKey

/** 跨 Navigation 3 页面传递地图选点草稿，返回后预填进方案编辑框。 */
@Singleton
class MapPickBridge @Inject constructor() {
    private val _pendingDraft = MutableStateFlow<LocationProfile?>(null)
    val pendingDraft: StateFlow<LocationProfile?> = _pendingDraft.asStateFlow()

    fun publish(draft: LocationProfile) {
        _pendingDraft.value = draft
    }

    fun consume() {
        _pendingDraft.value = null
    }
}

fun EntryProviderScope<NavKey>.locationEntries(
    onBack: () -> Unit = {},
    onOpenMapPicker: () -> Unit = {},
) {
    entry<LocationNavKey> {
        LocationRoute(
            onBack = onBack,
            onOpenMapPicker = onOpenMapPicker,
        )
    }
    entry<MapPickerNavKey> {
        val vm: LocationViewModel = hiltViewModel()
        MapPickerRoute(
            onBack = onBack,
            onPicked = { lat, lng, address, tz ->
                vm.publishPickedDraft(
                    LocationProfile(
                        name = address.ifBlank { "%.4f, %.4f".format(lat, lng) },
                        latitude = lat,
                        longitude = lng,
                        timeZone = tz,
                    ),
                )
                onBack()
            },
        )
    }
}

data class LocationUiState(
    val enabled: Boolean = false,
    val activeProfileId: Long? = null,
    val customTiandituKey: String = "",
    val profiles: List<LocationProfile> = emptyList(),
)

@HiltViewModel
class LocationViewModel @Inject constructor(
    private val locationRepo: LocationProfileRepository,
    private val userSettingsRepository: UserSettingsRepository,
    private val locationSpoofer: LocationSpoofer,
    private val mapPickBridge: MapPickBridge,
) : ViewModel() {

    val pendingDraft: StateFlow<LocationProfile?> = mapPickBridge.pendingDraft

    val uiState: StateFlow<LocationUiState> = combine(
        userSettingsRepository.userSettings,
        locationRepo.observeAll(),
    ) { settings, profiles ->
        val active = if (settings.location.enabled) {
            profiles.firstOrNull { it.id == settings.location.activeProfileId }
        } else null
        locationSpoofer.setActiveProfile(active)
        LocationUiState(
            enabled = settings.location.enabled,
            activeProfileId = settings.location.activeProfileId,
            customTiandituKey = settings.location.customTiandituKey,
            profiles = profiles,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LocationUiState(),
    )

    fun publishPickedDraft(draft: LocationProfile) {
        mapPickBridge.publish(draft)
    }

    fun consumePickedDraft() {
        mapPickBridge.consume()
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userSettingsRepository.update { it.copy(location = it.location.copy(enabled = enabled)) }
        }
    }

    fun selectProfile(profile: LocationProfile) {
        viewModelScope.launch {
            userSettingsRepository.update {
                it.copy(location = it.location.copy(enabled = true, activeProfileId = profile.id))
            }
        }
    }

    fun saveProfile(profile: LocationProfile) {
        if (!LocationProfileValidator.isValid(profile)) return
        viewModelScope.launch {
            val id = locationRepo.save(profile)
            if (uiState.value.activeProfileId == null) {
                userSettingsRepository.update { it.copy(location = it.location.copy(activeProfileId = id)) }
            }
        }
    }

    fun restoreProfile(profile: LocationProfile) {
        viewModelScope.launch {
            val restoredId = locationRepo.save(profile.copy(id = 0))
            val settings = userSettingsRepository.userSettings.first()
            if (settings.location.enabled && settings.location.activeProfileId == null) {
                userSettingsRepository.update {
                    it.copy(location = it.location.copy(activeProfileId = restoredId))
                }
            }
        }
    }

    fun deleteProfile(id: Long) {
        viewModelScope.launch {
            locationRepo.delete(id)
            if (uiState.value.activeProfileId == id) {
                userSettingsRepository.update { it.copy(location = it.location.copy(activeProfileId = null)) }
            }
        }
    }

    fun saveTiandituKey(key: String, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            userSettingsRepository.update {
                it.copy(location = it.location.copy(customTiandituKey = key.trim()))
            }
            onSaved()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocationRoute(
    onBack: () -> Unit,
    onOpenMapPicker: () -> Unit = {},
    viewModel: LocationViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingDraft by viewModel.pendingDraft.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showFabMenu by remember { mutableStateOf(false) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<LocationProfile?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }

    val invalidCoordText = stringResource(R.string.location_invalid_coords)
    val invalidProfileText = stringResource(R.string.location_invalid_profile)
    val keySavedText = stringResource(R.string.location_key_saved)
    val deletedText = stringResource(R.string.location_deleted)
    val undoText = stringResource(R.string.location_undo)

    LaunchedEffect(pendingDraft) {
        pendingDraft?.let { draft ->
            viewModel.consumePickedDraft()
            isCreatingNew = true
            editingProfile = draft
        }
    }

    val pageBackground = MaterialTheme.qiListBackdrop
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pageBackground,
        snackbarHost = { QiSnackbarHost(snackbarHostState) },
        topBar = {
            QiTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text(stringResource(R.string.location_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.location_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showKeyDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.location_tianditu_key),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            Box {
                FloatingActionButton(
                    onClick = { showFabMenu = true },
                    shape = QiShapes.Card,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.location_add))
                }
                ChromePopupMenu(
                    expanded = showFabMenu,
                    onDismissRequest = { showFabMenu = false },
                    minWidth = 196.dp,
                ) {
                    ChromePopupMenuItem(
                        text = stringResource(R.string.location_open_map_picker),
                        leadingIcon = Icons.Rounded.Map,
                        onClick = {
                            showFabMenu = false
                            onOpenMapPicker()
                        },
                    )
                    ChromePopupMenuItem(
                        text = stringResource(R.string.location_manual_input),
                        leadingIcon = Icons.Rounded.EditLocationAlt,
                        onClick = {
                            showFabMenu = false
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            val parsed = CoordinateParser.parse(clip)
                            isCreatingNew = true
                            editingProfile = LocationProfile(
                                name = "",
                                latitude = parsed?.latitude ?: 39.908720,
                                longitude = parsed?.longitude ?: 116.397500,
                            )
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .qiMaxContentWidth()
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 88.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "spoofing_toggle") {
                Surface(
                    shape = QiShapes.GroupOuter,
                    color = MaterialTheme.qiCardContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.location_spoofing),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.location_scope_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = uiState.enabled, onCheckedChange = viewModel::setEnabled)
                    }
                }
            }

            if (uiState.profiles.isEmpty()) {
                item(key = "empty") {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp)) {
                        QiEmptyState(
                            title = stringResource(R.string.location_empty),
                            icon = Icons.Rounded.LocationOn,
                            description = stringResource(R.string.location_empty_desc),
                            actionLabel = stringResource(R.string.location_add),
                            onAction = { showFabMenu = true },
                        )
                    }
                }
            } else {
                itemsIndexed(items = uiState.profiles, key = { _, p -> p.id }) { idx, profile ->
                    val selected = profile.id == uiState.activeProfileId
                    val contentColor = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    var rowMenu by remember(profile.id) { mutableStateOf(false) }
                    QiListItemCard(
                        position = chromeCardPosition(idx, uiState.profiles.size),
                        modifier = Modifier.animateItem(),
                        selected = selected,
                        minHeight = 64.dp,
                        contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        leadingGap = 6.dp,
                        onClick = { viewModel.selectProfile(profile) },
                        leading = { RadioButton(selected = selected, onClick = null) },
                        trailing = {
                            Box {
                                IconButton(onClick = { rowMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = stringResource(R.string.location_more_options),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                ChromePopupMenu(
                                    expanded = rowMenu,
                                    onDismissRequest = { rowMenu = false },
                                    minWidth = 172.dp,
                                ) {
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.location_edit_profile),
                                        leadingIcon = Icons.Rounded.Edit,
                                        onClick = {
                                            rowMenu = false
                                            isCreatingNew = false
                                            editingProfile = profile
                                        },
                                    )
                                    ChromePopupMenuItem(
                                        text = stringResource(R.string.location_delete),
                                        leadingIcon = Icons.Rounded.Delete,
                                        tint = MaterialTheme.colorScheme.error,
                                        onClick = {
                                            rowMenu = false
                                            val snapshot = profile
                                            viewModel.deleteProfile(profile.id)
                                            scope.launch {
                                                val res = snackbarHostState.showSnackbar(
                                                    message = deletedText,
                                                    actionLabel = undoText,
                                                    duration = SnackbarDuration.Short,
                                                )
                                                if (res == SnackbarResult.ActionPerformed) {
                                                    viewModel.restoreProfile(snapshot)
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        },
                    ) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = buildString {
                                append("%.5f, %.5f (WGS-84)".format(profile.latitude, profile.longitude))
                                if (profile.timeZone.isNotBlank()) append(" · ${profile.timeZone}")
                                if (profile.locale.isNotBlank()) append(" · ${profile.locale}")
                            },
                            style = MaterialTheme.typography.bodySmall.tabularNumbers(),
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
            }

        }
    }

    editingProfile?.let { initial ->
        var name by remember(initial) { mutableStateOf(initial.name) }
        var coords by remember(initial) {
            mutableStateOf("%.6f, %.6f".format(initial.latitude, initial.longitude))
        }
        var accuracy by remember(initial) { mutableStateOf(initial.accuracy.toInt().toString()) }
        var altitude by remember(initial) { mutableStateOf(initial.altitude.toString()) }
        var timeZone by remember(initial) { mutableStateOf(initial.timeZone) }
        var locale by remember(initial) { mutableStateOf(initial.locale) }
        var formError by remember(initial) { mutableStateOf<String?>(null) }

        QiModalBottomSheet(onDismissRequest = { editingProfile = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isCreatingNew) R.string.location_add else R.string.location_edit_profile,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.location_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = coords,
                    onValueChange = {
                        coords = it
                        formError = null
                    },
                    label = { Text(stringResource(R.string.location_coords_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = accuracy,
                        onValueChange = {
                            accuracy = it
                            formError = null
                        },
                        label = { Text(stringResource(R.string.location_accuracy_m)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = altitude,
                        onValueChange = {
                            altitude = it
                            formError = null
                        },
                        label = { Text(stringResource(R.string.location_altitude_m)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = timeZone,
                    onValueChange = {
                        timeZone = it
                        formError = null
                    },
                    label = { Text(stringResource(R.string.location_timezone_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = locale,
                    onValueChange = {
                        locale = it
                        formError = null
                    },
                    label = { Text(stringResource(R.string.location_locale_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                formError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        onClick = { editingProfile = null },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.location_cancel))
                    }
                    Button(
                        onClick = {
                            val parsed = CoordinateParser.parse(coords)
                            if (parsed == null) {
                                formError = invalidCoordText
                            } else {
                                val parsedAccuracy = LocationProfileValidator.parseAccuracy(accuracy)
                                val parsedAltitude = LocationProfileValidator.parseAltitude(altitude)
                                val normalizedTimeZone = LocationProfileValidator.normalizeTimeZone(timeZone)
                                val normalizedLocale = LocationProfileValidator.normalizeLocale(locale)
                                if (parsedAccuracy == null || parsedAltitude == null ||
                                    normalizedTimeZone == null || normalizedLocale == null
                                ) {
                                    formError = invalidProfileText
                                } else {
                                    viewModel.saveProfile(
                                        initial.copy(
                                            id = if (isCreatingNew) 0 else initial.id,
                                            name = name.trim().ifBlank {
                                                "%.4f, %.4f".format(parsed.latitude, parsed.longitude)
                                            },
                                            latitude = parsed.latitude,
                                            longitude = parsed.longitude,
                                            accuracy = parsedAccuracy,
                                            altitude = parsedAltitude,
                                            timeZone = normalizedTimeZone,
                                            locale = normalizedLocale,
                                        ),
                                    )
                                    editingProfile = null
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.location_save))
                    }
                }
            }
        }
    }

    if (showKeyDialog) {
        var keyInput by remember(uiState.customTiandituKey) { mutableStateOf(uiState.customTiandituKey) }
        QiAlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text(stringResource(R.string.location_tianditu_key)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        placeholder = { Text(stringResource(R.string.location_tianditu_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        viewModel.saveTiandituKey(keyInput) {
                            scope.launch { snackbarHostState.showSnackbar(keySavedText) }
                        }
                        showKeyDialog = false
                    },
                ) {
                    Text(stringResource(R.string.location_save_key))
                }
            },
            dismissButton = {
                TextButton(onClick = { showKeyDialog = false }) {
                    Text(stringResource(R.string.location_cancel))
                }
            },
        )
    }
}
