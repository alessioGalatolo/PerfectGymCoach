package agdesigns.elevatefitness.service

import agdesigns.elevatefitness.data.AutoBackupRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** Periodic backup, scheduled by [AutoBackupRepository]. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun autoBackupRepository(): AutoBackupRepository
        fun preferenceRepository(): PreferenceRepository
    }

    override suspend fun doWork(): Result {
        val dependencies = EntryPointAccessors.fromApplication<Dependencies>(applicationContext)
        val repository = dependencies.autoBackupRepository()
        if (repository.backupNow().isSuccess) return Result.success()
        // without the folder only the user can fix it, anything else may be temporary
        if (repository.canOpenFolder() && runAttemptCount < MAX_RETRIES) return Result.retry()
        dependencies.preferenceRepository().setAutoBackupFailed(true)
        // the next periodic backup still runs
        return Result.failure()
    }

    private companion object {
        const val MAX_RETRIES = 3
    }
}
