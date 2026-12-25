package com.dumese.qi.feature.location

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import com.dumese.qi.core.model.LocationProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data object LocationNavKey : NavKey

@Serializable
data object MapPickerNavKey : NavKey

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
                vm.saveProfile(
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
) : ViewModel() {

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
        viewModelScope.launch {
            val id = locationRepo.save(profile)
            if (uiState.value.activeProfileId == null) {
                userSettingsRepository.update { it.copy(location = it.location.copy(activeProfileId = id)) }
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

    fun saveTiandituKey(key: String) {
        viewModelScope.launch {
            userSettingsRepository.update {
                it.copy(location = it.location.copy(customTiandituKey = key.trim()))
            }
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
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showAddDialog by remember { mutableStateOf(false) }

    val invalidCoordText = stringResource(R.string.location_invalid_coords)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.location_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.location_back))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.location_add))
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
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
                item {
                    Text(
                        text = stringResource(R.string.location_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            } else {
                items(items = uiState.profiles, key = { it.id }) { profile ->
                    val selected = profile.id == uiState.activeProfileId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectProfile(profile) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = { viewModel.selectProfile(profile) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "%.5f, %.5f (WGS-84)%s".format(
                                    profile.latitude,
                                    profile.longitude,
                                    if (profile.timeZone.isNotBlank()) " · ${profile.timeZone}" else "",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { viewModel.deleteProfile(profile.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            item {
                var keyInput by remember(uiState.customTiandituKey) { mutableStateOf(uiState.customTiandituKey) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.location_tianditu_key),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        placeholder = { Text(stringResource(R.string.location_tianditu_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { viewModel.saveTiandituKey(keyInput) }) {
                        Text(stringResource(R.string.location_save_key))
                    }
                    TextButton(onClick = onOpenMapPicker) {
                        Text(stringResource(R.string.location_open_map_picker))
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        val clipCoords = remember {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            if (CoordinateParser.parse(clip) != null) clip else ""
        }
        var name by remember { mutableStateOf("") }
        var coords by remember { mutableStateOf(clipCoords) }
        var accuracy by remember { mutableStateOf("15") }
        var altitude by remember { mutableStateOf("0") }
        var timeZone by remember { mutableStateOf("") }
        var locale by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(stringResource(R.string.location_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.location_name)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = coords,
                        onValueChange = { coords = it },
                        label = { Text(stringResource(R.string.location_coords_hint)) },
                        singleLine = true,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = accuracy,
                            onValueChange = { accuracy = it },
                            label = { Text(stringResource(R.string.location_accuracy_m)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = altitude,
                            onValueChange = { altitude = it },
                            label = { Text(stringResource(R.string.location_altitude_m)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = timeZone,
                        onValueChange = { timeZone = it },
                        label = { Text(stringResource(R.string.location_timezone_hint)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = locale,
                        onValueChange = { locale = it },
                        label = { Text(stringResource(R.string.location_locale_hint)) },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val parsed = CoordinateParser.parse(coords)
                        if (parsed == null) {
                            scope.launch { snackbarHostState.showSnackbar(invalidCoordText) }
                        } else {
                            viewModel.saveProfile(
                                LocationProfile(
                                    name = name.ifBlank { "%.4f, %.4f".format(parsed.latitude, parsed.longitude) },
                                    latitude = parsed.latitude,
                                    longitude = parsed.longitude,
                                    accuracy = accuracy.toFloatOrNull()?.takeIf { it > 0f } ?: 15f,
                                    altitude = altitude.toDoubleOrNull() ?: 0.0,
                                    timeZone = timeZone.trim(),
                                    locale = locale.trim(),
                                ),
                            )
                            showAddDialog = false
                        }
                    },
                ) {
                    Text(stringResource(R.string.location_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(stringResource(R.string.location_cancel))
                }
            },
        )
    }
}
