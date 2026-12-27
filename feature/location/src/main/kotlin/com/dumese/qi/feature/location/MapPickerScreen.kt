package com.dumese.qi.feature.location

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.location.CoordinateParser
import com.dumese.qi.core.location.LatLng as QiLatLng
import com.dumese.qi.core.location.PlaceSearchResult
import com.dumese.qi.core.location.TiandituApi
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiElevatedOverlay
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.ui.component.QiSnackbarHost
import com.dumese.qi.core.ui.component.QiTopAppBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import javax.inject.Inject

@HiltViewModel
class MapPickerViewModel @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val userSettingsRepository: UserSettingsRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val effectiveKey: StateFlow<String> = userSettingsRepository.userSettings
        .map { settings ->
            settings.location.customTiandituKey.ifBlank { BuildConfig.TIANDITU_KEY }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = BuildConfig.TIANDITU_KEY,
        )

    private val _searchResults = MutableStateFlow<List<PlaceSearchResult>>(emptyList())
    val searchResults: StateFlow<List<PlaceSearchResult>> = _searchResults

    private val _searchEmpty = MutableStateFlow(false)
    val searchEmpty: StateFlow<Boolean> = _searchEmpty

    private val _addressText = MutableStateFlow("")
    val addressText: StateFlow<String> = _addressText

    private val _recommendedTz = MutableStateFlow("")
    val recommendedTz: StateFlow<String> = _recommendedTz

    private var searchJob: Job? = null
    private var geocodeJob: Job? = null
    private var geocodeGeneration = 0L

    fun search(query: String, key: String, mapBound: String) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _searchResults.value = emptyList()
            _searchEmpty.value = false
            return
        }
        val parsedCoord = CoordinateParser.parse(trimmed)
        if (parsedCoord != null) {
            _searchEmpty.value = false
            _searchResults.value = listOf(
                PlaceSearchResult(
                    name = "%.6f, %.6f".format(parsedCoord.latitude, parsedCoord.longitude),
                    address = "WGS-84",
                    latitude = parsedCoord.latitude,
                    longitude = parsedCoord.longitude,
                ),
            )
            return
        }
        if (key.isBlank()) {
            _searchResults.value = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(400L)
            val results = withContext(ioDispatcher) {
                runCatching {
                    val url = TiandituApi.buildSearchUrl(trimmed, key, mapBound)
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "QiBrowser/1.0")
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) emptyList()
                        else TiandituApi.parseSearchResponse(resp.body.string())
                    }
                }.getOrDefault(emptyList())
            }
            _searchResults.value = results
            _searchEmpty.value = results.isEmpty()
        }
    }

    fun clearResults() {
        _searchResults.value = emptyList()
        _searchEmpty.value = false
    }

    fun clearResolvedLocation() {
        geocodeGeneration++
        geocodeJob?.cancel()
        geocodeJob = null
        _addressText.value = ""
        _recommendedTz.value = ""
    }

    fun reverseGeocode(lat: Double, lng: Double, key: String) {
        val generation = ++geocodeGeneration
        geocodeJob?.cancel()
        _addressText.value = ""
        _recommendedTz.value = ""
        if (key.isBlank()) {
            geocodeJob = null
            return
        }
        geocodeJob = viewModelScope.launch {
            delay(350L)
            val res = withContext(ioDispatcher) {
                runCatching {
                    val url = TiandituApi.buildReverseGeocodeUrl(lat, lng, key)
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "QiBrowser/1.0")
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) null
                        else TiandituApi.parseReverseGeocodeResponse(resp.body.string())
                    }
                }.getOrNull()
            }
            if (generation != geocodeGeneration) return@launch
            if (res != null) {
                _addressText.value = res.formattedAddress
                _recommendedTz.value = res.recommendedTimeZone
            } else {
                _addressText.value = ""
                _recommendedTz.value = ""
            }
        }
    }
}

private fun buildTiandituStyleJson(
    key: String,
    satellite: Boolean,
    englishLabels: Boolean,
): String {
    val baseUrl = TiandituApi.tileUrlTemplate(key, satellite = satellite, englishLabels = englishLabels)
    val labelUrl = TiandituApi.labelTileUrlTemplate(key, satellite = satellite, englishLabels = englishLabels)
    return """
        {
          "version": 8,
          "sources": {
            "tianditu-base": {
              "type": "raster",
              "tiles": ["$baseUrl"],
              "tileSize": 256,
              "maxzoom": 18,
              "attribution": "© 天地图"
            },
            "tianditu-label": {
              "type": "raster",
              "tiles": ["$labelUrl"],
              "tileSize": 256,
              "maxzoom": 18
            }
          },
          "layers": [
            { "id": "base-layer", "type": "raster", "source": "tianditu-base" },
            { "id": "label-layer", "type": "raster", "source": "tianditu-label" }
          ]
        }
    """.trimIndent()
}

@Composable
internal fun MapPickerRoute(
    onBack: () -> Unit,
    onPicked: (lat: Double, lng: Double, address: String, recommendedTz: String) -> Unit,
    viewModel: MapPickerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val apiKey by viewModel.effectiveKey.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val searchEmpty by viewModel.searchEmpty.collectAsStateWithLifecycle()
    val addressText by viewModel.addressText.collectAsStateWithLifecycle()
    val recommendedTz by viewModel.recommendedTz.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var bottomCardHeightPx by remember { mutableIntStateOf(0) }

    BackHandler(enabled = searchResults.isNotEmpty() || searchEmpty) {
        viewModel.clearResults()
    }

    // Tianditu English label layers (eva_w / eia_w) currently return HTTP 418;
    // always use cva_w / cia_w so street and POI labels render reliably.
    val isEnglishLabels = false

    var satellite by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var centerLat by remember { mutableDoubleStateOf(39.908720) }
    var centerLng by remember { mutableDoubleStateOf(116.397500) }
    var isDragging by remember { mutableStateOf(false) }
    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }

    val clipboardCoordsFormat = stringResource(R.string.location_clipboard_coords, "%s")
    val goLabel = stringResource(R.string.location_go)
    val invalidCoordsMsg = stringResource(R.string.location_invalid_coords)
    val copiedMsg = stringResource(R.string.location_copied)

    // Offer clipboard coordinate jump on entry
    LaunchedEffect(Unit) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val parsed: QiLatLng? = CoordinateParser.parse(clip)
        if (parsed != null) {
            val coordsText = "%.5f, %.5f".format(parsed.latitude, parsed.longitude)
            val res = snackbarHostState.showSnackbar(
                message = clipboardCoordsFormat.format(coordsText),
                actionLabel = goLabel,
            )
            if (res == SnackbarResult.ActionPerformed) {
                centerLat = parsed.latitude
                centerLng = parsed.longitude
                viewModel.clearResolvedLocation()
                mapRef?.animateCamera(
                    CameraUpdateFactory.newLatLngZoom(LatLng(parsed.latitude, parsed.longitude), 15.0),
                )
            }
        }
    }

    if (apiKey.isBlank()) {
        Scaffold(
            containerColor = MaterialTheme.qiListBackdrop,
            snackbarHost = { QiSnackbarHost(snackbarHostState) },
            topBar = {
                QiTopAppBar(
                    title = { Text(stringResource(R.string.location_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.location_back),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.location_map_key_missing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                var coordInput by remember { mutableStateOf("%.6f, %.6f".format(centerLat, centerLng)) }
                OutlinedTextField(
                    value = coordInput,
                    onValueChange = { coordInput = it },
                    label = { Text(stringResource(R.string.location_coords_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        val parsed = CoordinateParser.parse(coordInput)
                        if (parsed != null) {
                            onPicked(parsed.latitude, parsed.longitude, "", "")
                        } else {
                            scope.launch {
                                snackbarHostState.showSnackbar(invalidCoordsMsg)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.location_save))
                }
            }
        }
        return
    }

    val mapView = remember(context) {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(Bundle()) }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapRef, apiKey, satellite, isEnglishLabels) {
        val map = mapRef ?: return@LaunchedEffect
        val styleJson = buildTiandituStyleJson(apiKey, satellite, isEnglishLabels)
        map.setStyle(Style.Builder().fromJson(styleJson))
    }

    val pinLift by animateDpAsState(targetValue = if (isDragging) (-14).dp else 0.dp, label = "pinLift")

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            QiSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(
                    bottom = with(density) { bottomCardHeightPx.toDp() },
                ),
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { mapView },
                update = { mv ->
                    if (mapRef == null) {
                        mv.getMapAsync { map ->
                            mapRef = map
                            map.uiSettings.setLogoEnabled(false)
                            map.uiSettings.setAttributionEnabled(false)
                            val styleJson = buildTiandituStyleJson(apiKey, satellite, isEnglishLabels)
                            map.setStyle(Style.Builder().fromJson(styleJson))
                            map.cameraPosition = CameraPosition.Builder()
                                .target(LatLng(centerLat, centerLng))
                                .zoom(12.0)
                                .build()
                            map.addOnCameraMoveStartedListener {
                                isDragging = true
                                viewModel.clearResolvedLocation()
                            }
                            map.addOnCameraIdleListener {
                                isDragging = false
                                val target = map.cameraPosition.target ?: return@addOnCameraIdleListener
                                centerLat = target.latitude
                                centerLng = target.longitude
                                viewModel.reverseGeocode(centerLat, centerLng, apiKey)
                            }
                            viewModel.reverseGeocode(centerLat, centerLng, apiKey)
                        }
                    }
                },
            )

            // Fixed center pin
            Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(0, ((-20).dp + pinLift).roundToPx()) }
                    .size(40.dp),
            )

            // 顶部状态栏渐变保护罩，保证复杂矢量/影像地图瓦片下状态栏图标清晰可读
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.76f),
                                Color.Transparent,
                            ),
                        ),
                    )
                    .statusBarsPadding()
                    .height(24.dp),
            )

            // Top search bar + separated layer toggle
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = QiShapes.Sheet,
                        color = MaterialTheme.qiElevatedOverlay,
                        tonalElevation = 3.dp,
                        shadowElevation = 2.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.location_back),
                                )
                            }
                            TextField(
                                value = searchQuery,
                                onValueChange = { q ->
                                    searchQuery = q
                                    val bounds = mapRef?.projection?.visibleRegion?.latLngBounds
                                    val boundStr = if (bounds != null) {
                                        "${bounds.longitudeWest},${bounds.latitudeSouth},${bounds.longitudeEast},${bounds.latitudeNorth}"
                                    } else {
                                        "-180,-90,180,90"
                                    }
                                    viewModel.search(q, apiKey, boundStr)
                                },
                                placeholder = {
                                    Text(
                                        stringResource(R.string.location_coords_hint),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        searchQuery = ""
                                        viewModel.clearResults()
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.location_clear_search),
                                    )
                                }
                            }
                        }
                    }
                    FilledTonalIconButton(
                        onClick = { satellite = !satellite },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Layers,
                            contentDescription = stringResource(R.string.location_toggle_layer),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                if (searchResults.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = QiShapes.Card,
                        color = MaterialTheme.qiElevatedOverlay,
                        tonalElevation = 3.dp,
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                    ) {
                        LazyColumn {
                            items(searchResults) { item ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem()
                                        .clickable {
                                            centerLat = item.latitude
                                            centerLng = item.longitude
                                            viewModel.clearResults()
                                            searchQuery = item.name
                                            mapRef?.animateCamera(
                                                CameraUpdateFactory.newLatLngZoom(
                                                    LatLng(item.latitude, item.longitude),
                                                    15.0,
                                                ),
                                            )
                                            viewModel.reverseGeocode(item.latitude, item.longitude, apiKey)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                ) {
                                    Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (item.address.isNotBlank()) {
                                        Text(
                                            item.address,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                            }
                        }
                    }
                } else if (searchEmpty && searchQuery.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = QiShapes.Card,
                        color = MaterialTheme.qiElevatedOverlay,
                        tonalElevation = 3.dp,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.location_search_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            // Bottom coordinate card
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.qiElevatedOverlay,
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { bottomCardHeightPx = it.height },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = addressText.ifBlank { stringResource(R.string.location_map_pick_hint) },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (addressText.isBlank()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val coordText = "%.6f, %.6f (WGS-84)".format(centerLat, centerLng)
                    Text(
                        text = coordText,
                        style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("WGS-84", "%.6f, %.6f".format(centerLat, centerLng)))
                            scope.launch {
                                snackbarHostState.showSnackbar(copiedMsg)
                            }
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "© 天地图 MapLibre",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { onPicked(centerLat, centerLng, addressText, recommendedTz) }) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.location_save))
                        }
                    }
                }
            }
        }
    }
}
