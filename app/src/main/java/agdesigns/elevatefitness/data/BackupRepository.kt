package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.data.db.ExerciseDataMigrator
import agdesigns.elevatefitness.data.db.WorkoutDatabase
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.AppScope
import kotlin.time.Clock
import kotlin.time.Instant


@Serializable
data class PreferencesBackup(
    val stringPrefs: Map<String, String> = emptyMap(),
    val intPrefs: Map<String, Int> = emptyMap(),
    val booleanPrefs: Map<String, Boolean> = emptyMap(),
    val floatPrefs: Map<String, Float> = emptyMap(),
    val longPrefs: Map<String, Long> = emptyMap(),
    val timestamp: Long = System.currentTimeMillis()
)

/** The two files older versions of the app wrote for each backup. */
enum class OldBackupFile { WORKOUTS, SETTINGS }

/** What [DatabaseBackupManager.restore] did. */
sealed interface RestoreResult {
    /** It replaced the database if [needsRestart]. */
    data class Restored(
        val needsRestart: Boolean,
        // the workouts were restored, but not the settings of the same backup
        val settingsFailed: Boolean = false
    ) : RestoreResult

    /** Nothing was changed: the backup is of an older version and also needs the [missing] file. */
    data class Incomplete(val missing: OldBackupFile) : RestoreResult
}

/**
 * This handles the actual backup/restore operations. A backup is a zip with the database and the
 * settings. Older versions of the app wrote them as two separate files, which can still be restored.
 */
@Inject
@SingleIn(AppScope::class)
class DatabaseBackupManager(
    private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val database: WorkoutDatabase
) {
    private val MAX_DATASTORE_BACKUP_BYTES = 5L * 1024 * 1024 // 5 MB

    // keeps its version in its own (older) preferences, not in dataStore. Replaced by the tests
    @VisibleForTesting
    internal var dataMigrator = ExerciseDataMigrator(context)

    /** Writes everything to a single file. */
    suspend fun backup(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        val snapshot = File.createTempFile("backup", ".sqlite", context.cacheDir)
        try {
            snapshotDatabase(snapshot)
            val settings = Json.encodeToString(readPreferences())
            // "t": the user may have picked an existing, longer file
            val output = context.contentResolver.openOutputStream(uri, "wt")
                ?: throw IOException("Failed to open output stream")
            ZipOutputStream(output.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(SETTINGS_ENTRY))
                zip.write(settings.toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(WORKOUTS_ENTRY))
                snapshot.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            snapshot.delete()
        }
    }

    /**
     * Restores a file written by [backup], or the two files of the older versions of the app, in any
     * order: the kind of file is found from its content. With only one of the two nothing is
     * restored, unless [allowIncomplete]. Nothing is changed if a file is not valid.
     */
    suspend fun restore(
        uris: List<Uri>,
        allowIncomplete: Boolean = false
    ): Result<RestoreResult> = withContext(Dispatchers.IO) {
        val temporary = mutableListOf<File>()
        fun newTemporary() = File.createTempFile("restore-", ".tmp", context.cacheDir).also { temporary += it }
        try {
            val files = uris.map { uri -> newTemporary().also { copyUriToFile(uri, it).getOrThrow() } }
            val zip = files.firstOrNull(::isZip)
            val workouts: File?
            val settings: PreferencesBackup?
            if (zip != null) {
                workouts = newTemporary()
                settings = extractBackup(zip, workouts)
            } else {
                val (databases, others) = files.partition(::isLikelySqlite)
                workouts = databases.firstOrNull()
                settings = others.map { file ->
                    require(file.length() <= MAX_DATASTORE_BACKUP_BYTES) { "Not a backup file" }
                    parsePreferences(file.readText())
                }.firstOrNull()
                if (!allowIncomplete) {
                    val missing = when {
                        workouts == null -> OldBackupFile.WORKOUTS
                        settings == null -> OldBackupFile.SETTINGS
                        else -> null
                    }
                    if (missing != null) {
                        return@withContext Result.success(RestoreResult.Incomplete(missing))
                    }
                }
            }
            Result.success(restore(workouts, settings))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            temporary.forEach { it.delete() }
        }
    }

    /** The settings are applied after the workouts: they refer to the ids of the restored database. */
    private suspend fun restore(workouts: File?, settings: PreferencesBackup?): RestoreResult {
        if (workouts == null) {
            applyPreferences(requireNotNull(settings) { "Nothing to restore" })
            return RestoreResult.Restored(needsRestart = false)
        }
        restoreDatabase(workouts).getOrThrow()
        val settingsResult = runCatching { settings?.let { applyPreferences(it) } }
        return RestoreResult.Restored(needsRestart = true, settingsFailed = settingsResult.isFailure)
    }

    private fun isZip(file: File): Boolean = file.inputStream().use { input ->
        ZIP_HEADER.all { it == input.read() }
    }

    /** Writes the database of the backup to [workouts] and returns the settings. */
    private fun extractBackup(backup: File, workouts: File): PreferencesBackup {
        var settings: PreferencesBackup? = null
        var hasWorkouts = false
        ZipInputStream(backup.inputStream().buffered()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                when (entry.name) {
                    SETTINGS_ENTRY -> settings = parsePreferences(zip.readBytes().decodeToString())
                    WORKOUTS_ENTRY -> {
                        workouts.outputStream().use { zip.copyTo(it) }
                        hasWorkouts = true
                    }
                }
            }
        }
        require(hasWorkouts) { "The backup has no workouts" }
        return requireNotNull(settings) { "The backup has no settings" }
    }

    /**
     * Writes a consistent copy of the database to [temp] *without* closing the Room database.
     */
    @VisibleForTesting
    internal fun snapshotDatabase(temp: File) {
        val db = database.openHelper.writableDatabase // SupportSQLiteDatabase

        // Try VACUUM INTO (best: atomic, consistent snapshot)
        val vacuumOk = try {
            db.execSQL("VACUUM INTO ?", arrayOf(temp.absolutePath))
            true
        } catch (e: Exception) {
            false
        }

        if (!vacuumOk) {
            // Fallback: checkpoint the WAL (it can't complete inside a transaction), then
            // take a brief write lock and copy the main file together with whatever got
            // into the WAL in the meantime, so that no committed data is missed.
            db.query("PRAGMA wal_checkpoint(TRUNCATE)").close()
            val liveFile = context.getDatabasePath(database.openHelper.databaseName)
            val liveWal = File(liveFile.path + "-wal")
            val tempWal = File(temp.path + "-wal")
            db.execSQL("BEGIN IMMEDIATE")
            try {
                liveFile.inputStream().use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                if (liveWal.sizeOrZero() > 0) {
                    liveWal.inputStream().use { input ->
                        tempWal.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            } finally {
                db.execSQL("COMMIT")
            }
            // merge the copied WAL into the copy, leaving a single self-contained file
            try {
                SQLiteDatabase.openDatabase(temp.path, null, SQLiteDatabase.OPEN_READWRITE)
                    .use { copy ->
                        copy.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
                    }
            } finally {
                tempWal.delete()
                File(temp.path + "-shm").delete()
            }
        }
    }

    // --- Helpers ---
    fun File.sizeOrZero(): Long = runCatching { length() }.getOrElse { 0L }

    fun isLikelySqlite(file: File): Boolean {
        if (!file.exists() || file.sizeOrZero() < 100) return false // SQLite header + minimum size
        return runCatching {
            file.inputStream().use { ins ->
                val header = ByteArray(16)
                if (ins.read(header) == 16) {
                    val text = String(header, Charsets.US_ASCII)
                    text.startsWith("SQLite format 3\u0000")
                } else false
            }
        }.getOrDefault(false)
    }

    fun copyUriToFile(uri: Uri, out: File): Result<Unit> = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: error("Failed to open input stream")
    }

    fun openReadonlySqlite(path: String): android.database.sqlite.SQLiteDatabase =
        android.database.sqlite.SQLiteDatabase.openDatabase(
            path,
            null,
            android.database.sqlite.SQLiteDatabase.OPEN_READONLY
        )

    fun runIntegrityCheck(db: android.database.sqlite.SQLiteDatabase): Boolean = try {
        db.rawQuery("PRAGMA integrity_check;", null).use { c ->
            if (c.moveToFirst()) c.getString(0).equals("ok", ignoreCase = true) else false
        }
    } catch (_: Exception) { false }

    fun hasRequiredTables(
        db: android.database.sqlite.SQLiteDatabase,
        requiredTables: List<String>
    ): Boolean = try {
        requiredTables.all { table ->
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                arrayOf(table)
            ).use { it.moveToFirst() }
        }
    } catch (_: Exception) { false }

    fun readRoomIdentityHash(db: android.database.sqlite.SQLiteDatabase): String? = try {
        db.rawQuery(
            "SELECT identity_hash FROM room_master_table WHERE id=42 LIMIT 1",
            null
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (_: Exception) { null }

    fun readCurrentVersionOrNull(): Int? = try {
        database.openHelper.writableDatabase.version
    } catch (_: Exception) { null }

    fun readCurrentIdentityHashOrNull(): String? = try {
        // Ensure the DB is open before reading.
        val wdb = database.openHelper.writableDatabase
        wdb.query("SELECT identity_hash FROM room_master_table WHERE id=42 LIMIT 1").use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) { null }

    fun deleteSidecars(dbFile: File) {
        File("${dbFile.absolutePath}-wal").takeIf { it.exists() }?.delete()
        File("${dbFile.absolutePath}-shm").takeIf { it.exists() }?.delete()
    }

    /** [backup] is only read, it can be from an older version of the app. */
    private suspend fun restoreDatabase(backup: File): Result<Unit> {
        val dbName = database.openHelper.databaseName
        val dbFile = context.getDatabasePath(dbName)
        val backupOfCurrent = File(dbFile.parentFile, "${dbFile.name}.pre-restore.bak")

        val requiredTables = listOf(
            "room_master_table",
        )

        // Capture identity hash and version of the *current* DB (if any), before we close it.
        val currentIdentityHash = readCurrentIdentityHashOrNull()
        val currentVersion = readCurrentVersionOrNull()
        var restoredVersion = 0

        try {
            // 1) Quick check
            if (!isLikelySqlite(backup)) {
                return Result.failure(IllegalArgumentException("Selected file is not a valid SQLite database"))
            }

            // 2) Open it read-only and validate
            val roDb = runCatching { openReadonlySqlite(backup.absolutePath) }.getOrElse { e ->
                return Result.failure(IllegalArgumentException("Cannot open selected file as a database", e))
            }

            roDb.use { candidate ->
                // a) integrity check
                if (!runIntegrityCheck(candidate)) {
                    return Result.failure(IllegalStateException("Database integrity check failed"))
                }
                // b) schema presence
                if (requiredTables.isNotEmpty() && !hasRequiredTables(candidate, requiredTables)) {
                    return Result.failure(IllegalStateException("Database does not contain required tables"))
                }
                // c) Room identity hash check (optional but recommended)
                val restoredIdentity = readRoomIdentityHash(candidate)
                if (restoredIdentity == null) {
                    return Result.failure(IllegalStateException("Not a Room database (missing identity hash)"))
                }
                // d) Version check: a backup from an older schema is migrated by Room when it
                // gets opened below, a newer one cannot be handled
                restoredVersion = candidate.version
                if (currentVersion != null && restoredVersion > currentVersion) {
                    return Result.failure(IllegalStateException("Backup was made with a newer version of the app"))
                }
                val isOlderSchema = currentVersion != null && restoredVersion < currentVersion
                // Same schema version: hashes must match
                if (!isOlderSchema && currentIdentityHash != null && currentIdentityHash != restoredIdentity) {
                    return Result.failure(IllegalStateException("Incompatible database version (identity hash mismatch)"))
                }
            }

            // 3) Close current Room/SQLite and prepare replacement
            database.close()

            // Remove WAL/SHM of the target before replacing
            deleteSidecars(dbFile)

            // 4) Create a backup of the current DB (for rollback)
            if (dbFile.exists()) {
                // Best effort backup (overwrite old .bak)
                runCatching {
                    dbFile.copyTo(backupOfCurrent, overwrite = true)
                }
            }

            // 5) Replace DB atomically (best effort)
            runCatching {
                // Replace file contents
                backup.inputStream().use { ins ->
                    dbFile.outputStream().use { outs ->
                        ins.copyTo(outs)
                    }
                }
            }.onFailure { e ->
                // Rollback on replace failure
                if (backupOfCurrent.exists()) {
                    runCatching { backupOfCurrent.copyTo(dbFile, overwrite = true) }
                }
                return Result.failure(IOException("Failed to replace database", e))
            }

            // 6) Clean sidecars again (in case source had WAL mode)
            deleteSidecars(dbFile)

            // 7) Try opening the restored DB to ensure it’s usable
            val sanityOpen = runCatching {
                database.openHelper.writableDatabase // Reopens via Room
            }
            if (sanityOpen.isFailure) {
                // Rollback to previous DB
                if (backupOfCurrent.exists()) {
                    runCatching {
                        database.close()
                        deleteSidecars(dbFile)
                        backupOfCurrent.copyTo(dbFile, overwrite = true)
                        deleteSidecars(dbFile)
                        database.openHelper.writableDatabase
                    }
                }
                return Result.failure(IllegalStateException("Restored database could not be opened; rolled back", sanityOpen.exceptionOrNull()))
            }

            // 8) Clear prefs referencing stale IDs
            runCatching { dataStore.edit { it.remove(PrefKeys.currentPlan) } }
            runCatching { dataStore.edit { it.remove(PrefKeys.currentWorkout) } }

            // 8b) An older backup also needs the data migrations of the versions after it,
            // they run when the db is opened after the restart
            if (currentVersion != null && restoredVersion < currentVersion) {
                runCatching { dataMigrator.requireDataMigrationFrom(restoredVersion) }
            }

            // The caller must restart the app (restartApp) to drop everything still holding
            // the old data, after telling the user the restore worked
            return Result.success(Unit)
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    // needed after replacing the db, nothing in memory refers to the old data then
    fun restartApp() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        intent?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(it)
            Runtime.getRuntime().exit(0)
        }
    }

    private suspend fun readPreferences(): PreferencesBackup {
        val currentPrefs = dataStore.data.first()
        val now = Clock.System.now()

        val stringPrefs = mutableMapOf<String, String>()
        val intPrefs = mutableMapOf<String, Int>()
        val booleanPrefs = mutableMapOf<String, Boolean>()
        val floatPrefs = mutableMapOf<String, Float>()
        val longPrefs = mutableMapOf<String, Long>()

        currentPrefs.asMap().filterKeys { it !in PrefKeys.autoBackupKeys }.forEach { (key, value) ->
            when (value) {
                is String -> stringPrefs[key.name] = value
                is Int -> intPrefs[key.name] = value
                is Boolean -> booleanPrefs[key.name] = value
                is Float -> floatPrefs[key.name] = value
                is Long -> longPrefs[key.name] = value
            }
        }

        // once restored, the last backup is this one
        longPrefs[PrefKeys.lastBackup.name] = now.epochSeconds

        return PreferencesBackup(
            stringPrefs = stringPrefs,
            intPrefs = intPrefs,
            booleanPrefs = booleanPrefs,
            floatPrefs = floatPrefs,
            longPrefs = longPrefs,
            timestamp = now.toEpochMilliseconds()
        )
    }

    /** Throws if [json] is not a backup of the preferences. */
    private fun parsePreferences(json: String): PreferencesBackup {
        val backup = LENIENT_JSON.decodeFromString<PreferencesBackup>(json)

        // Minimal validation to avoid random JSON being applied
        val hasAnyData =
            backup.stringPrefs.isNotEmpty() ||
                    backup.intPrefs.isNotEmpty() ||
                    backup.booleanPrefs.isNotEmpty() ||
                    backup.floatPrefs.isNotEmpty() ||
                    backup.longPrefs.isNotEmpty()

        if (!hasAnyData) {
            throw IllegalArgumentException("Selected file doesn't look like a preferences backup")
        }

        // (Optional but helpful) ensure keys aren't blank – avoids weird keys
        fun Map<String, *>.hasBlankKeys() = keys.any { it.isBlank() }
        if (backup.stringPrefs.hasBlankKeys() ||
            backup.intPrefs.hasBlankKeys() ||
            backup.booleanPrefs.hasBlankKeys() ||
            backup.floatPrefs.hasBlankKeys() ||
            backup.longPrefs.hasBlankKeys()
        ) {
            throw IllegalArgumentException("Backup contains invalid keys")
        }

        return backup
    }

    private suspend fun applyPreferences(backup: PreferencesBackup) {
        // ids in the backup may not exist in the current database: an ongoing workout is
        // never restored, the current plan only if it still exists
        val backupCurrentPlan = backup.longPrefs[PrefKeys.currentPlan.name]
        val restoreCurrentPlan = backupCurrentPlan != null &&
                planExists(backupCurrentPlan)
        val skippedLongPrefs = buildSet {
            add(PrefKeys.currentWorkout.name)
            if (!restoreCurrentPlan) add(PrefKeys.currentPlan.name)
        }

        // Apply atomically – if anything throws inside, nothing is committed
        dataStore.edit { preferences ->
            // everything is replaced, except the automatic backups of this phone
            preferences.asMap().keys
                .filter { it !in PrefKeys.autoBackupKeys }
                .forEach { preferences.remove(it) }

            backup.stringPrefs.forEach { (keyName, value) ->
                preferences[stringPreferencesKey(keyName)] = value
            }
            backup.intPrefs.forEach { (keyName, value) ->
                preferences[intPreferencesKey(keyName)] = value
            }
            backup.booleanPrefs.forEach { (keyName, value) ->
                preferences[booleanPreferencesKey(keyName)] = value
            }
            backup.floatPrefs.forEach { (keyName, value) ->
                preferences[floatPreferencesKey(keyName)] = value
            }
            backup.longPrefs.forEach { (keyName, value) ->
                if (keyName !in skippedLongPrefs)
                    preferences[longPreferencesKey(keyName)] = value
            }
        }
    }

    // not with the DAO: Room is closed once the database is replaced, only its open helper still works
    private fun planExists(planId: Long): Boolean =
        database.openHelper.writableDatabase
            .query("SELECT 1 FROM `plan` WHERE planId = ?", arrayOf(planId))
            .use { it.moveToFirst() }

    suspend fun validateBackupFile(uri: Uri): Result<BackupInfo> = withContext(Dispatchers.IO) {
        try {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = it.getColumnIndex(OpenableColumns.SIZE)

                    val fileName = if (nameIndex >= 0) it.getString(nameIndex) else "Unknown"
                    val size = if (sizeIndex >= 0) it.getLong(sizeIndex) else 0L

                    val backupInfo = BackupInfo(
                        fileName = fileName,
                        filePath = uri.toString(),
                        size = size,
                        createdDate = Clock.System.now()
                    )

                    Result.success(backupInfo)
                } else {
                    Result.failure(Exception("Could not read file information"))
                }
            } ?: Result.failure(Exception("Could not access file"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private companion object {
        // names of the files in the zip
        const val WORKOUTS_ENTRY = "workouts.db"
        const val SETTINGS_ENTRY = "settings.json"
        val ZIP_HEADER = listOf('P'.code, 'K'.code, 3, 4)
        val LENIENT_JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}

data class BackupInfo(
    val fileName: String,
    val filePath: String,
    val size: Long,
    val createdDate: Instant
)

@Inject
@SingleIn(AppScope::class)
class BackupRepository(
    private val backupManager: DatabaseBackupManager
) {
    suspend fun backup(path: Uri): Result<Unit> = backupManager.backup(path)

    /** The app must be restarted with [restartApp] if [RestoreResult.Restored.needsRestart]. */
    suspend fun restore(backupPaths: List<Uri>, allowIncomplete: Boolean): Result<RestoreResult> =
        backupManager.restore(backupPaths, allowIncomplete)

    fun restartApp() = backupManager.restartApp()

    suspend fun validateBackup(uri: Uri): Result<BackupInfo> {
        return backupManager.validateBackupFile(uri)
    }
}