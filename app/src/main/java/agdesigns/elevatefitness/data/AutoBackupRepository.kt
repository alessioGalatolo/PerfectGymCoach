package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.BuildConfig
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.service.AutoBackupWorker
import agdesigns.elevatefitness.utils.AutoBackupFile
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import agdesigns.elevatefitness.utils.Log
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.AppScope
import kotlin.time.Clock
import kotlinx.datetime.LocalDateTime
import agdesigns.elevatefitness.shared.toLocalDateTime

enum class AutoBackupInterval(val days: Long, @param:StringRes val displayRes: Int) {
    DAILY(1, R.string.auto_backup_daily),
    WEEKLY(7, R.string.auto_backup_weekly)
}

/** What the user chose, stored in the preferences. */
data class AutoBackupSettings(
    val folder: String, // uri of a document tree
    val interval: AutoBackupInterval,
    val lastFailed: Boolean
)

data class AutoBackupStatus(
    val interval: AutoBackupInterval,
    // null if the folder can't be opened anymore, e.g. it was deleted or the app was reinstalled
    val folderName: String?,
    val lastFailed: Boolean
) {
    val needsAttention: Boolean get() = folderName == null || lastFailed
}

/**
 * Periodic backups of the database and of the preferences in a folder chosen by the user, done by
 * [AutoBackupWorker]. The files are the same as the ones of a manual backup.
 */
@Inject
@SingleIn(AppScope::class)
class AutoBackupRepository(
    private val context: Context,
    private val backupRepository: BackupRepository,
    private val preferences: PreferenceRepository
) {
    private val resolver get() = context.contentResolver
    private val mutex = Mutex()
    private val refreshes = MutableStateFlow(0)

    // debug and release can use the same folder without deleting each other's backups
    private val filePrefix = if (BuildConfig.DEBUG) "elevate-fitness-debug" else "elevate-fitness"

    /** null if automatic backups are off */
    val status: Flow<AutoBackupStatus?> = combine(preferences.getAutoBackup(), refreshes) { settings, _ ->
        settings?.let {
            AutoBackupStatus(it.interval, folderName(it.folder.toUri()), it.lastFailed)
        }
    }.flowOn(Dispatchers.IO)

    /** Checks the folder again: it can be deleted or renamed outside of the app. */
    fun refreshStatus() = refreshes.update { it + 1 }

    /**
     * To call when the app starts: the scheduled work is not part of the Google backup, so it is
     * missing after moving to a new phone.
     */
    suspend fun ensureScheduled() {
        preferences.getAutoBackup().first()?.let { schedule(it.interval, ExistingPeriodicWorkPolicy.KEEP) }
    }

    /** Turns on automatic backups, or changes their folder. The first backup is done right away. */
    suspend fun enable(folder: Uri): Result<Unit> {
        val previous = preferences.getAutoBackup().first()
        try {
            resolver.takePersistableUriPermission(folder, PERMISSION_FLAGS)
        } catch (e: SecurityException) {
            return Result.failure(e)
        }
        preferences.setAutoBackupFolder(folder.toString())
        if (previous != null && previous.folder != folder.toString()) releasePermission(previous.folder)
        val result = backupNow()
        if (result.isFailure) preferences.setAutoBackupFailed(true)
        val interval = previous?.interval ?: DEFAULT_AUTO_BACKUP_INTERVAL
        schedule(interval, ExistingPeriodicWorkPolicy.UPDATE, delayDays = interval.days)
        return result
    }

    suspend fun setInterval(interval: AutoBackupInterval) {
        preferences.setAutoBackupInterval(interval)
        schedule(interval, ExistingPeriodicWorkPolicy.UPDATE, delayDays = interval.days)
    }

    /** The backups already in the folder are kept. */
    suspend fun disable() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        val previous = preferences.getAutoBackup().first()
        preferences.clearAutoBackup()
        previous?.let { releasePermission(it.folder) }
    }

    suspend fun backupNow(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val folder = preferences.getAutoBackup().first()?.folder?.toUri()
                ?: return@withContext Result.success(Unit)
            try {
                val now = Clock.System.now().toLocalDateTime()
                create(folder, AutoBackupFile.WORKOUTS, now) { backupRepository.backupDb(it) }
                create(folder, AutoBackupFile.SETTINGS, now) { backupRepository.backupPreferences(it) }
                preferences.setLastBackup(Clock.System.now())
                preferences.setAutoBackupFailed(false)
                deleteOld(folder)
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Automatic backup failed", e)
                Result.failure(e)
            }
        }
    }

    suspend fun canOpenFolder(): Boolean = withContext(Dispatchers.IO) {
        preferences.getAutoBackup().first()?.let { folderName(it.folder.toUri()) } != null
    }

    private fun schedule(
        interval: AutoBackupInterval,
        policy: ExistingPeriodicWorkPolicy,
        delayDays: Long = 0
    ) {
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(interval.days, TimeUnit.DAYS)
            .setInitialDelay(delayDays, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, policy, request)
    }

    private suspend fun create(
        folder: Uri,
        file: AutoBackupFile,
        date: LocalDateTime,
        write: suspend (Uri) -> Result<Unit>
    ) {
        val uri = DocumentsContract.createDocument(
            resolver, folder.rootDocument(), file.mimeType, file.name(date, filePrefix)
        ) ?: throw IOException("Could not create a file in the backup folder")
        var written = false
        try {
            write(uri).getOrThrow()
            written = true
        } finally {
            // an incomplete file would look like a good backup
            if (!written) runCatching { DocumentsContract.deleteDocument(resolver, uri) }
        }
    }

    /** The backup is already done: failing to clean up is not an error. */
    private fun deleteOld(folder: Uri) {
        try {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(
                folder, DocumentsContract.getTreeDocumentId(folder)
            )
            val idsByName = mutableMapOf<String, String>()
            resolver.query(
                children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(1)?.let { idsByName[it] = cursor.getString(0) }
                }
            }
            AutoBackupFile.entries.flatMap { it.toDelete(idsByName.keys.toList(), filePrefix) }.forEach { name ->
                DocumentsContract.deleteDocument(
                    resolver, DocumentsContract.buildDocumentUriUsingTree(folder, idsByName.getValue(name))
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not delete the old backups", e)
        }
    }

    private fun folderName(folder: Uri): String? {
        val allowed = resolver.persistedUriPermissions.any { it.uri == folder && it.isWritePermission }
        if (!allowed) return null
        return try {
            resolver.query(folder.rootDocument(), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (e: Exception) {
            // providers throw different exceptions if the folder is gone
            Log.w(TAG, "Backup folder not available", e)
            null
        }
    }

    private fun Uri.rootDocument(): Uri =
        DocumentsContract.buildDocumentUriUsingTree(this, DocumentsContract.getTreeDocumentId(this))

    private fun releasePermission(folder: String) {
        // already gone if the user removed it
        runCatching { resolver.releasePersistableUriPermission(folder.toUri(), PERMISSION_FLAGS) }
    }

    private companion object {
        const val TAG = "AutoBackupRepository"
        const val WORK_NAME = "auto-backup"
        const val PERMISSION_FLAGS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}

val DEFAULT_AUTO_BACKUP_INTERVAL = AutoBackupInterval.WEEKLY
