package agdesigns.elevatefitness.ui.screens.gym

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.Gym
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.EditGymDestination
import agdesigns.elevatefitness.ui.navigation.PickGymLocationDestination
import android.graphics.RectF
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.coroutines.resume

private const val GYMS_SOURCE = "gyms"
private const val GYMS_PIN_LAYER = "gyms-pins"
private const val GYMS_LABEL_LAYER = "gyms-labels"
private const val GYM_ID_PROPERTY = "gymId"
private const val GYM_NAME_PROPERTY = "name"
// font available on OpenFreeMap
private const val LABEL_FONT = "Noto Sans Regular"
private const val GYM_ZOOM = 15.0

private suspend fun MapView.awaitMap(): MapLibreMap =
    suspendCancellableCoroutine { cont -> getMapAsync { cont.resume(it) } }

private suspend fun MapLibreMap.awaitStyle(uri: String): Style =
    suspendCancellableCoroutine { cont -> setStyle(Style.Builder().fromUri(uri)) { cont.resume(it) } }

/** Loads the map (with the app's style) and returns it once ready, null before. */
@Composable
private fun rememberLoadedMap(mapView: MapView): Pair<MapLibreMap, Style>? {
    val styleUri = mapStyleUri()
    var loaded by remember { mutableStateOf<Pair<MapLibreMap, Style>?>(null) }
    LaunchedEffect(mapView, styleUri) {
        val map = mapView.awaitMap()
        map.uiSettings.isRotateGesturesEnabled = false
        map.uiSettings.isTiltGesturesEnabled = false
        loaded = map to map.awaitStyle(styleUri)
    }
    return loaded
}

/** All the gyms with a saved location, tapping one shows it and lets the user edit it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GymsMap(
    navigator: DestinationsNavigator,
    viewModel: GymMapViewModel = hiltViewModel()
) {
    val noticeAccepted by viewModel.noticeAccepted.collectAsState()
    val allGyms by viewModel.gyms.collectAsState()
    val gyms = allGyms?.filter { it.hasLocation }
    var selectedGymId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedGym = gyms?.find { it.gymId == selectedGymId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.gyms_map)) },
                navigationIcon = { CloseButton { navigator.navigateUp() } }
            )
        }
    ) { innerPadding ->
        Box(
            Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            when (noticeAccepted) {
                null -> {}
                false -> MapNoticeDialog(
                    onAccept = viewModel::acceptNotice,
                    onDecline = { navigator.navigateUp() }
                )
                true -> if (gyms != null) {
                    GymsMapView(
                        gyms = gyms,
                        onGymClick = { selectedGymId = it },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            if (noticeAccepted == true && gyms != null && gyms.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                        .widthIn(max = 480.dp)
                ) {
                    Text(
                        stringResource(R.string.gyms_map_empty),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            if (selectedGym != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                    ) {
                        Icon(painterResource(sharedR.drawable.ic_location_on), contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            selectedGym.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = { navigator.navigate(EditGymDestination(gymId = selectedGym.gymId)) },
                            shapes = ButtonDefaults.shapes()
                        ) {
                            Text(stringResource(R.string.edit_gym))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GymsMapView(
    gyms: List<Gym>,
    onGymClick: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mapView = rememberMapViewWithLifecycle()
    val loaded = rememberLoadedMap(mapView)
    val pinColor = MaterialTheme.colorScheme.primary.toArgb()
    val pinStrokeColor = MaterialTheme.colorScheme.onPrimary.toArgb()
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val haloColor = MaterialTheme.colorScheme.surface.toArgb()
    val boundsPadding = with(LocalDensity.current) { 64.dp.roundToPx() }
    // frame the gyms once per map (a new map is created when coming back to this screen)
    var cameraFitted by remember(mapView) { mutableStateOf(false) }

    LaunchedEffect(loaded) {
        val (_, style) = loaded ?: return@LaunchedEffect
        if (style.getSource(GYMS_SOURCE) != null) return@LaunchedEffect
        style.addSource(GeoJsonSource(GYMS_SOURCE))
        style.addLayer(
            CircleLayer(GYMS_PIN_LAYER, GYMS_SOURCE).withProperties(
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleColor(pinColor),
                PropertyFactory.circleStrokeWidth(3f),
                PropertyFactory.circleStrokeColor(pinStrokeColor),
            )
        )
        style.addLayer(
            SymbolLayer(GYMS_LABEL_LAYER, GYMS_SOURCE).withProperties(
                PropertyFactory.textField(Expression.get(GYM_NAME_PROPERTY)),
                PropertyFactory.textFont(arrayOf(LABEL_FONT)),
                PropertyFactory.textSize(14f),
                PropertyFactory.textAnchor("top"),
                PropertyFactory.textOffset(arrayOf(0f, 1.2f)),
                PropertyFactory.textColor(textColor),
                PropertyFactory.textHaloColor(haloColor),
                PropertyFactory.textHaloWidth(1.5f),
            )
        )
    }
    LaunchedEffect(loaded, gyms) {
        val (map, style) = loaded ?: return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(GYMS_SOURCE) ?: return@LaunchedEffect
        source.setGeoJson(
            FeatureCollection.fromFeatures(
                gyms.map { gym ->
                    Feature.fromGeometry(Point.fromLngLat(gym.longitude!!, gym.latitude!!)).apply {
                        addNumberProperty(GYM_ID_PROPERTY, gym.gymId)
                        addStringProperty(GYM_NAME_PROPERTY, gym.name)
                    }
                }
            )
        )
        if (!cameraFitted && gyms.isNotEmpty()) {
            cameraFitted = true
            val points = gyms.map { LatLng(it.latitude!!, it.longitude!!) }
            map.moveCamera(
                if (points.size == 1) CameraUpdateFactory.newLatLngZoom(points.first(), GYM_ZOOM)
                else CameraUpdateFactory.newLatLngBounds(
                    LatLngBounds.Builder().includes(points).build(),
                    boundsPadding
                )
            )
        }
    }
    val touchSlop = with(LocalDensity.current) { 24.dp.toPx() }
    DisposableEffect(loaded) {
        val map = loaded?.first ?: return@DisposableEffect onDispose {}
        val listener = MapLibreMap.OnMapClickListener { latLng ->
            val point = map.projection.toScreenLocation(latLng)
            val area = RectF(point.x - touchSlop, point.y - touchSlop, point.x + touchSlop, point.y + touchSlop)
            val gymId = map.queryRenderedFeatures(area, GYMS_PIN_LAYER, GYMS_LABEL_LAYER)
                .firstOrNull()
                ?.getNumberProperty(GYM_ID_PROPERTY)
                ?.toLong()
            onGymClick(gymId)
            true
        }
        map.addOnMapClickListener(listener)
        onDispose { map.removeOnMapClickListener(listener) }
    }
    AndroidView(factory = { mapView }, modifier = modifier)
}

/**
 * Picks a gym's location by moving the map under a fixed pin, so the user doesn't need to be at
 * the gym (nor to grant location permission). Returns it through [PickGymLocationDestination.PICKED_LOCATION_KEY].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PickGymLocation(
    navigator: DestinationsNavigator,
    latitude: Double?,
    longitude: Double?,
    viewModel: GymMapViewModel = hiltViewModel()
) {
    val noticeAccepted by viewModel.noticeAccepted.collectAsState()
    val scope = rememberCoroutineScope()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pick_gym_location)) },
                navigationIcon = { CloseButton { navigator.navigateUp() } }
            )
        }
    ) { innerPadding ->
        Box(
            Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            when (noticeAccepted) {
                null -> {}
                false -> MapNoticeDialog(
                    onAccept = viewModel::acceptNotice,
                    onDecline = { navigator.navigateUp() }
                )
                true -> {
                    val mapView = rememberMapViewWithLifecycle()
                    val loaded = rememberLoadedMap(mapView)
                    // start from the saved location, or from where the user is (if allowed)
                    var cameraSet by remember(mapView) { mutableStateOf(false) }
                    LaunchedEffect(loaded) {
                        val loadedMap = loaded?.first ?: return@LaunchedEffect
                        map = loadedMap
                        if (cameraSet) return@LaunchedEffect
                        cameraSet = true
                        val start = if (latitude != null && longitude != null) LatLng(latitude, longitude)
                            else viewModel.currentLocation()?.let { LatLng(it.latitude, it.longitude) }
                        if (start != null)
                            loadedMap.moveCamera(CameraUpdateFactory.newLatLngZoom(start, GYM_ZOOM + 1))
                    }
                    AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
                    // the pin's tip marks the center of the map
                    Icon(
                        painterResource(sharedR.drawable.ic_location_on),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(y = (-20).dp)
                            .size(44.dp)
                    )
                }
            }
            if (noticeAccepted == true) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                        .widthIn(max = 480.dp)
                ) {
                    Text(
                        stringResource(R.string.pick_gym_location_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(16.dp)
                ) {
                    if (viewModel.hasLocationPermission) {
                        SmallFloatingActionButton(
                            onClick = {
                                scope.launch {
                                    val location = viewModel.currentLocation() ?: return@launch
                                    map?.animateCamera(
                                        CameraUpdateFactory.newCameraPosition(
                                            CameraPosition.Builder()
                                                .target(LatLng(location.latitude, location.longitude))
                                                .zoom(GYM_ZOOM + 1)
                                                .build()
                                        )
                                    )
                                }
                            }
                        ) {
                            Icon(
                                painterResource(sharedR.drawable.ic_my_location),
                                contentDescription = stringResource(R.string.use_current_location)
                            )
                        }
                    }
                    Button(
                        enabled = map != null,
                        shapes = ButtonDefaults.shapes(),
                        onClick = {
                            val target = map?.cameraPosition?.target ?: return@Button
                            navigator.observeResult(PickGymLocationDestination.PICKED_LOCATION_KEY).value =
                                target.latitude to target.longitude
                            navigator.navigateUp()
                        }
                    ) {
                        Icon(
                            painterResource(sharedR.drawable.ic_check),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.set_gym_location))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CloseButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        )
    ) {
        Icon(painterResource(sharedR.drawable.ic_close), contentDescription = stringResource(R.string.close_icon))
    }
}
