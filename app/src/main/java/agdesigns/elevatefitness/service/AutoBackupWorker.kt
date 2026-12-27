package agdesigns.elevatefitness.service

import agdesigns.elevatefitness.data.AutoBackupRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import agdesigns.elevatefitness.di.appGraph

/** Periodic backup, scheduled by [AutoBackupRepository]. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = applicationContext.appGraph
        val repository = graph.autoBackupRepository
        if (repository.backupNow().isSuccess) return Result.success()
        // without the folder only the user can fix it, anything else may be temporary
        if (repository.canOpenFolder() && runAttemptCount < MAX_RETRIES) return Result.retry()
        graph.preferences.setAutoBackupFailed(true)
        // the next periodic backup still runs
        return Result.failure()
    }

    private companion object {
        const val MAX_RETRIES = 3
    }
}
