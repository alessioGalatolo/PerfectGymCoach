package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.data.db.entity.Gym
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Reads the device location, only on demand (when saving a gym's location or picking the gym of a
 * new workout) and only if the user granted the permission. The location never leaves the device.
 */
@Singleton
class GymLocator @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val locationManager: LocationManager?
        get() = ContextCompat.getSystemService(context, LocationManager::class.java)

    fun hasPermission(): Boolean = LOCATION_PERMISSIONS.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Current location, or null if permission is missing, location is off or it times out. */
    @SuppressLint("MissingPermission") // checked in hasPermission
    suspend fun getCurrentLocation(): Location? {
        if (!hasPermission()) return null
        val manager = locationManager ?: return null
        val providers = providers(manager)
        if (providers.isEmpty()) return null
        // a recent fix is good enough and avoids waiting for a new one
        val lastKnown = providers
            .mapNotNull { safely { manager.getLastKnownLocation(it) } }
            .maxByOrNull { it.time }
        if (lastKnown != null && System.currentTimeMillis() - lastKnown.time < MAX_LAST_KNOWN_AGE_MS)
            return lastKnown
        // ask every provider at once (e.g., fused may have no fix without network), first one wins
        return withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
            channelFlow {
                providers.forEach { provider ->
                    launch { safely { requestSingleLocation(manager, provider) }?.let { send(it) } }
                }
            }.firstOrNull()
        } ?: lastKnown
    }

    private inline fun <T> safely(block: () -> T?): T? = try {
        block()
    } catch (e: SecurityException) {
        Log.w("GymLocator", "Location permission missing", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w("GymLocator", "Location provider not available", e)
        null
    }

    /** The saved gym closest to the current location, if it is close enough. */
    suspend fun findNearbyGym(gyms: List<Gym>): Gym? {
        val gymsWithLocation = gyms.filter { it.hasLocation }
        if (gymsWithLocation.isEmpty()) return null
        val location = getCurrentLocation() ?: return null
        // approximate locations can be off by a lot, accept gyms within the reported accuracy
        val maxDistance = maxOf(NEARBY_GYM_RADIUS_M, if (location.hasAccuracy()) location.accuracy else 0f)
        return gymsWithLocation
            .map { gym -> gym to distanceMeters(location, gym.latitude!!, gym.longitude!!) }
            .filter { (_, distance) -> distance <= maxDistance }
            .minByOrNull { (_, distance) -> distance }
            ?.first
    }

    private fun providers(manager: LocationManager): List<String> {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            // before Android 12 the gps provider requires precise location
            if (hasFine || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.GPS_PROVIDER)
        }
        return candidates.filter {
            manager.allProviders.contains(it) && manager.isProviderEnabled(it)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleLocation(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                manager.getCurrentLocation(provider, signal, ContextCompat.getMainExecutor(context)) {
                    if (cont.isActive) cont.resume(it)
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (cont.isActive) cont.resume(location)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
                cont.invokeOnCancellation { manager.removeUpdates(listener) }
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
        }

    companion object {
        val LOCATION_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        const val NEARBY_GYM_RADIUS_M = 300f
        private const val MAX_LAST_KNOWN_AGE_MS = 2 * 60 * 1000L
        private const val LOCATION_TIMEOUT_MS = 10_000L

        fun distanceMeters(location: Location, latitude: Double, longitude: Double): Float {
            val result = FloatArray(1)
            Location.distanceBetween(location.latitude, location.longitude, latitude, longitude, result)
            return result[0]
        }
    }
}
