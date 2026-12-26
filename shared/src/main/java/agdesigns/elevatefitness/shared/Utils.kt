package agdesigns.elevatefitness.shared

import agdesigns.elevatefitness.shared.grpc.Info
import android.net.Uri
import android.util.Log
import androidx.compose.ui.res.stringResource
import kotlin.math.round
import androidx.compose.runtime.Composable
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.ProtoDataStoreHelper.protoDataStore
import com.google.android.horologist.data.TargetNodeId
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.android.horologist.data.store.impl.WearLocalDataStore
import com.google.protobuf.Timestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

const val decimalPlaces = 100  // 2 decimal places


fun maybeKgToLb(kg: Float, useImperial: Boolean): Float {
    if (!useImperial)
        return round(kg * decimalPlaces) / decimalPlaces
    return round(kg * 2.20462f * decimalPlaces) / decimalPlaces
}

fun maybeKgToLb(kg: Double, useImperial: Boolean): Double {
    if (!useImperial)
        return round(kg * decimalPlaces) / decimalPlaces
    return round(kg * 2.20462f * decimalPlaces) / decimalPlaces
}


fun maybeLbToKg(weight: Float, useImperial: Boolean): Float {
    if (!useImperial)
        return weight
    return weight / 2.20462f
}

fun barbellResFromWeight(
    weight: Float,
): Int {
    var barbellResource = BarbellType.entries.find {
        it.weight[false] == weight ||
                it.weight[true] == maybeKgToLb(weight, true)
    }?.barbellResource
    if (barbellResource == null) {
        // return weight in any case
        barbellResource = BarbellType.OTHER.barbellResource
    }
    return barbellResource
}

fun barbellTypeFromWeight(
    weight: Float,
): BarbellType {
    return BarbellType.entries.find {
        it.weight[false] == weight ||
                it.weight[true] == maybeKgToLb(weight, true)
    } ?: BarbellType.OTHER
}

fun barbellIndexFromWeight(
    weight: Float,
): Int {
    val index = BarbellType.entries.indexOfFirst {
        it.weight[false] == weight ||
                it.weight[true] == maybeKgToLb(weight, true)
    }
    if (index == -1) {
        return BarbellType.OTHER.ordinal
    }
    return index
}


@Composable
fun weightAndUnit(
    weight: Float,  // weight in kg
    useImperial: Boolean,
    inParenthesis: Boolean = false
): String {
    val displayWeight = maybeKgToLb(weight, useImperial)
    val unit = if (useImperial) stringResource(R.string.lb) else stringResource(R.string.kg)
    return if (inParenthesis)
        "($displayWeight $unit)"
    else
        "$displayWeight $unit"
}

fun ZonedDateTime?.toProtoTimestamp(): Timestamp {
    val millis = this?.toInstant()?.toEpochMilli()
    return if (millis != null)
        Timestamp.newBuilder()
            .setSeconds(millis / 1000)
            .setNanos((millis % 1000).toInt() * 1000000)
            .build()
    else
        Timestamp.newBuilder()
            .setSeconds(0L)
            .setNanos(0)
            .build()
}

fun Timestamp.toZonedDateTime(): ZonedDateTime? {
    if (this.seconds == 0L && this.nanos == 0)
        return null
    val millis = this.seconds * 1000 + this.nanos / 1000000
    return ZonedDateTime.ofInstant(
        Instant.ofEpochMilli(millis),
        ZoneId.systemDefault()
    )
}

/**
 * Resolves the node advertising [capability].
 *
 * Horologist's TargetNodeId.PairedPhone uses FILTER_ALL + singleOrNull(), which returns null as
 * soon as a second node advertises the capability. That happens after switching phones (or
 * watches): the old device stays registered as an unreachable cloud node. Here, when more than one
 * node is known, we pick the reachable one (preferring a nearby one).
 */
@OptIn(ExperimentalHorologistApi::class)
private suspend fun resolvePairedNode(
    dataLayerRegistry: WearDataLayerRegistry,
    capability: String
): String? {
    return try {
        val client = dataLayerRegistry.capabilityClient
        val allNodes = client.getCapability(capability, CapabilityClient.FILTER_ALL).await().nodes
        if (allNodes.size <= 1) return allNodes.singleOrNull()?.id
        val reachable = client.getCapability(capability, CapabilityClient.FILTER_REACHABLE).await().nodes
        (reachable.firstOrNull { it.isNearby } ?: reachable.firstOrNull())?.id
    } catch (e: Exception) {
        Log.w("PairedNode", "Failed to resolve node for $capability", e)
        null
    }
}

// horologist has a TargetNodeId for paired phone but not for paired watch
object PairedWatch : TargetNodeId {
    @OptIn(ExperimentalHorologistApi::class)
    override suspend fun evaluate(dataLayerRegistry: WearDataLayerRegistry): String? =
        resolvePairedNode(dataLayerRegistry, TargetNodeId.HOROLOGIST_WATCH)
}

// replaces TargetNodeId.PairedPhone, which breaks when an old phone is still registered
object PairedPhone : TargetNodeId {
    @OptIn(ExperimentalHorologistApi::class)
    override suspend fun evaluate(dataLayerRegistry: WearDataLayerRegistry): String? =
        resolvePairedNode(dataLayerRegistry, TargetNodeId.HOROLOGIST_PHONE)
}

data class PlateChange(
    val add: Map<Float, Int>,
    val remove: Map<Float, Int>
)


fun getPlates(weight: Float): Map<Float, Int> {
    // Standard barbell plates in kg (or lbs)
    val availablePlates = listOf(25f, 20f, 15f, 10f, 5f, 2.5f, 1.25f)

    val plates = mutableMapOf<Float, Int>()
    var remaining = weight

    for (plate in availablePlates) {
        val count = (remaining / plate).toInt()
        if (count > 0) {
            plates[plate] = count
            remaining -= count * plate
        }
    }

    return plates
}

fun calculatePlateChange(oldWeight: Float, newWeight: Float): PlateChange {
    val oldPlates = getPlates(oldWeight)
    val newPlates = getPlates(newWeight)

    val add = mutableMapOf<Float, Int>()
    val remove = mutableMapOf<Float, Int>()

    // Find plates to add
    newPlates.forEach { (plate, newCount) ->
        val oldCount = oldPlates[plate] ?: 0
        if (newCount > oldCount) {
            add[plate] = newCount - oldCount
        }
    }

    // Find plates to remove
    oldPlates.forEach { (plate, oldCount) ->
        val newCount = newPlates[plate] ?: 0
        if (oldCount > newCount) {
            remove[plate] = oldCount - newCount
        }
    }

    return PlateChange(add, remove)
}

/*
 * Same as Horologist's WearLocalDataStore but with urgent flag to send to wear immediately
 */
@ExperimentalHorologistApi
class UrgentWearLocalDataStore<T>(
    private val delegate: WearLocalDataStore<T>,
    private val registry: WearDataLayerRegistry,
    private val serializer: Serializer<T>,
    private val path: String,
) : DataStore<T> by delegate {

    private val mutex = Mutex()

    override suspend fun updateData(transform: suspend (t: T) -> T): T =
        update(urgent = false, transform)

    suspend fun urgentUpdateData(transform: suspend (t: T) -> T): T =
        update(urgent = true, transform)

    private suspend fun update(urgent: Boolean, transform: suspend (t: T) -> T): T = mutex.withLock {
        // Compare against the stored data item, not delegate.data: that flow is not updated by
        // our own writes, so a stale value could make us skip a write
        // (e.g. activeWorkout=false never reaching the watch)
        val oldT = readExistingValue()
        val newT = transform(oldT)

        if (newT == null) {
            delegate.dataClient.deleteDataItems(buildUri(path))
                .await()
        } else if (newT != oldT) {
            val request = PutDataRequest.create(path).apply {
                data = writeBytes(newT)
                if (urgent)
                    setUrgent() // Add urgency flag
            }

            delegate.dataClient.putDataItem(request).await()
        }

        return newT
    }

    private suspend fun readExistingValue(): T {
        try {
            val nodeId = TargetNodeId.ThisNodeId.evaluate(registry)
            val data = delegate.dataClient.getDataItem(WearDataLayerRegistry.buildUri(nodeId, path))
                .await()?.data
            if (data != null)
                return serializer.readFrom(ByteArrayInputStream(data))
        } catch (e: Exception) {
            Log.w("UrgentWearLocalDataStore", "Could not read existing value for $path", e)
        }
        return serializer.defaultValue
    }

    private suspend fun writeBytes(t: T): ByteArray {
        return ByteArrayOutputStream().apply {
            serializer.writeTo(t, this)
        }.toByteArray()
    }

    private fun buildUri(path: String): Uri {
        return Uri.Builder()
            .scheme(PutDataRequest.WEAR_URI_SCHEME)
            .path(path)
            .build()
    }
}

@OptIn(ExperimentalHorologistApi::class)
inline fun <reified T : Any> WearDataLayerRegistry.urgentProtoDataStore(coroutineScope: CoroutineScope) =
    UrgentWearLocalDataStore(
        WearLocalDataStore(
            this,
            coroutineScope = coroutineScope,
            serializer = serializers.serializerForType<T>(),
            path = WearDataLayerRegistry.dataStorePath(T::class),
        ),
        this,
        serializers.serializerForType<T>(),
        WearDataLayerRegistry.dataStorePath(T::class),
    )

operator fun Info.VersionName.compareTo(other: Info.VersionName): Int {
    if (this.major != other.major)
        return this.major - other.major
    if (this.minor != other.minor)
        return this.minor - other.minor
    if (this.patch != other.patch)
        return this.patch - other.patch
    return 0
}
// range of motion and other short distances: centimeters, or inches with the imperial system
fun metersToCmOrIn(meters: Float, useImperial: Boolean): Double =
    if (useImperial) meters * 39.3701 else meters * 100.0
