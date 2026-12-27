package agdesigns.elevatefitness.ui.screens.gym

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.GymLocator
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.entity.Gym
import agdesigns.elevatefitness.shared.R as sharedR
import android.content.Context
import android.location.Location
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey

// OpenFreeMap: free, open source and keyless vector tiles (https://openfreemap.org)
private const val MAP_STYLE_LIGHT = "https://tiles.openfreemap.org/styles/liberty"
private const val MAP_STYLE_DARK = "https://tiles.openfreemap.org/styles/dark"

/** Map style matching the app theme (which may differ from the system one). */
@Composable
fun mapStyleUri(): String =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) MAP_STYLE_DARK else MAP_STYLE_LIGHT

/**
 * Shared by the gyms map and the location picker: the gyms, and whether the user acknowledged
 * the map notice. Maps are never loaded before that, so nothing is downloaded without consent.
 */
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class GymMapViewModel(
    repository: Repository,
    private val preferences: PreferenceRepository,
    private val gymLocator: GymLocator,
) : ViewModel() {
    val gyms: StateFlow<List<Gym>?> = repository.getGyms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // null while loading
    val noticeAccepted: StateFlow<Boolean?> = preferences.getMapNoticeAccepted()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun acceptNotice() {
        viewModelScope.launch { preferences.setMapNoticeAccepted(true) }
    }

    val hasLocationPermission: Boolean get() = gymLocator.hasPermission()

    /** Current location, only if the permission was already granted (never asked from maps). */
    suspend fun currentLocation(): Location? =
        if (gymLocator.hasPermission()) gymLocator.getCurrentLocation() else null
}

/** Told once, before the first map is loaded: what the map server receives. */
@Composable
fun MapNoticeDialog(onAccept: () -> Unit, onDecline: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDecline,
        icon = { Icon(painterResource(sharedR.drawable.ic_info), contentDescription = null) },
        title = { Text(stringResource(R.string.map_notice_title)) },
        text = { Text(stringResource(R.string.map_notice_description)) },
        confirmButton = {
            TextButton(onClick = onAccept) { Text(stringResource(R.string.map_notice_accept)) }
        },
        dismissButton = {
            TextButton(onClick = onDecline) { Text(stringResource(R.string.dialog_cancel)) }
        }
    )
}

/** A MapLibre [MapView] following the lifecycle of the screen, destroyed with the composable. */
@Composable
fun rememberMapViewWithLifecycle(): MapView {
    val context = LocalContext.current
    val mapView = remember { createMapView(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        var state = Lifecycle.State.CREATED
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
            state = event.targetState
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }
    return mapView
}

private fun createMapView(context: Context): MapView {
    MapLibre.getInstance(context)
    // texture mode plays well with compose transitions and dialogs (unlike a SurfaceView)
    val options = MapLibreMapOptions.createFromAttributes(context).textureMode(true)
    return MapView(context, options).apply { onCreate(null) }
}
