package agdesigns.elevatefitness.di

import agdesigns.elevatefitness.shared.MediaSerializer
import agdesigns.elevatefitness.shared.PairedWatch
import agdesigns.elevatefitness.shared.WidgetDataSerializer
import android.content.Context
import agdesigns.elevatefitness.shared.WorkoutDataDynamicSerializer
import agdesigns.elevatefitness.shared.WorkoutDataStaticSerializer
import agdesigns.elevatefitness.shared.grpc.WearInfoServiceGrpcKt
import agdesigns.elevatefitness.shared.grpc.WorkoutWearServiceGrpcKt
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.android.horologist.datalayer.grpc.GrpcExtensions.grpcClient
import com.google.android.horologist.datalayer.phone.PhoneDataLayerAppHelper
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope

/** Communication with the watch. */
@ContributesTo(AppScope::class)
@OptIn(ExperimentalHorologistApi::class)
interface DataLayerBindings {

    @Provides
    @SingleIn(AppScope::class)
    fun phoneDataLayerAppHelper(
        applicationContext: Context,
        wearDataLayerRegistry: WearDataLayerRegistry,
    ): PhoneDataLayerAppHelper = PhoneDataLayerAppHelper(
        context = applicationContext,
        registry = wearDataLayerRegistry,
    )

    @Provides
    @SingleIn(AppScope::class)
    fun wearDataLayerRegistry(
        applicationContext: Context,
        coroutineScope: CoroutineScope,
    ): WearDataLayerRegistry = WearDataLayerRegistry.fromContext(
        application = applicationContext,
        coroutineScope = coroutineScope,
    ).apply {
        registerSerializer(WorkoutDataStaticSerializer)

        registerSerializer(WorkoutDataDynamicSerializer)

        registerSerializer(MediaSerializer)

        registerSerializer(WidgetDataSerializer)
    }

    @Provides
    @SingleIn(AppScope::class)
    fun wearWorkoutService(
        wearDataLayerRegistry: WearDataLayerRegistry,
        coroutineScope: CoroutineScope,
    ): WorkoutWearServiceGrpcKt.WorkoutWearServiceCoroutineStub =
        wearDataLayerRegistry.grpcClient(
            nodeId = PairedWatch,
            coroutineScope = coroutineScope,
        ) {
            WorkoutWearServiceGrpcKt.WorkoutWearServiceCoroutineStub(it)
        }


    @Provides
    @SingleIn(AppScope::class)
    fun wearInfoService(
        wearDataLayerRegistry: WearDataLayerRegistry,
        coroutineScope: CoroutineScope,
    ): WearInfoServiceGrpcKt.WearInfoServiceCoroutineStub =
        wearDataLayerRegistry.grpcClient(
            nodeId = PairedWatch,
            coroutineScope = coroutineScope,
        ) {
            WearInfoServiceGrpcKt.WearInfoServiceCoroutineStub(it)
        }
}
