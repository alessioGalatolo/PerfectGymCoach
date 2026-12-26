package agdesigns.elevatefitness.utils

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Backups of each kind kept in the folder, the older ones are deleted. */
const val AUTO_BACKUPS_KEPT = 5

enum class AutoBackupFile(private val kind: String, private val extension: String, val mimeType: String) {
    // not application/x-sqlite3: the system would add a second extension to the name
    WORKOUTS("workouts", "db", "application/octet-stream"),
    SETTINGS("settings", "json", "application/json");

    // the date is written so that sorting by name also sorts by date
    fun name(date: LocalDateTime, prefix: String): String =
        "$prefix-$kind-${date.format(DATE_FORMAT)}.$extension"

    /**
     * Which of the files in the folder are too old to keep. The folder is chosen by the user and may
     * have anything in it: only files with exactly the names given by [name] are ever returned.
     */
    fun toDelete(names: List<String>, prefix: String): List<String> {
        val ours = Regex("${Regex.escape("$prefix-$kind")}-\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}\\.$extension")
        return names.filter { ours.matches(it) }.sortedDescending().drop(AUTO_BACKUPS_KEPT)
    }

    private companion object {
        val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT)
    }
}
