package agdesigns.elevatefitness.service

import agdesigns.elevatefitness.shared.grpc.Media
import agdesigns.elevatefitness.shared.grpc.MediaServiceGrpcKt
import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.shared.grpc.WorkoutServiceGrpcKt
import agdesigns.elevatefitness.data.MediaPlayingRepository
import agdesigns.elevatefitness.data.PhoneWorkoutRepository
import agdesigns.elevatefitness.utils.Log
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.android.horologist.datalayer.grpc.server.BaseGrpcDataService
import com.google.protobuf.Empty
import agdesigns.elevatefitness.di.appGraph

@OptIn(ExperimentalHorologistApi::class)
class WearMediaDataService: BaseGrpcDataService<MediaServiceGrpcKt.MediaServiceCoroutineImplBase>() {

    override val registry: WearDataLayerRegistry by lazy {
        appGraph.registry
    }

    override fun buildService(): MediaServiceGrpcKt.MediaServiceCoroutineImplBase {
        val repository = appGraph.mediaPlayingRepository

        return object : MediaServiceGrpcKt.MediaServiceCoroutineImplBase() {

            override suspend fun playPause(request: Empty): Media.setMediaResponse {
                repository.togglePlayPause()
                return Media.setMediaResponse.newBuilder()
                    .setSuccess(true)
                    .setMessage("Media toggled")
                    .build()
            }

            override suspend fun next(request: Empty): Media.setMediaResponse {
                repository.next()
                return Media.setMediaResponse.newBuilder()
                    .setSuccess(true)
                    .setMessage("Media next")
                    .build()
            }

            override suspend fun previous(request: Empty): Media.setMediaResponse {
                repository.previous()
                return Media.setMediaResponse.newBuilder()
                    .setSuccess(true)
                    .setMessage("Media previous")
                    .build()
            }

            override suspend fun raiseVolume(request: Empty): Media.setMediaResponse {
                repository.raiseVolume()
                return Media.setMediaResponse.newBuilder()
                    .setSuccess(true)
                    .setMessage("Volume raised")
                    .build()
            }

            override suspend fun lowerVolume(request: Empty): Media.setMediaResponse {
                repository.lowerVolume()
                return Media.setMediaResponse.newBuilder()
                    .setSuccess(true)
                    .setMessage("Volume lowered")
                    .build()
            }

        }
    }

}