package agdesigns.elevatefitness.utils

import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.format.char
import kotlinx.datetime.format
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/** Backups kept in the folder, the older ones are deleted. */
const val AUTO_BACKUPS_KEPT = 5

object AutoBackupFile {
    const val MIME_TYPE = "application/zip"

    private val DATE_FORMAT: DateTimeFormat<LocalDateTime> = LocalDateTime.Format {
        date(LocalDate.Formats.ISO)
        char('_')
        hour(); char('-'); minute(); char('-'); second()
    }

    fun name(date: LocalDateTime, prefix: String): String =
        "$prefix-backup-${date.format(DATE_FORMAT)}.zip"

    /**
     * Which of the files in the folder are too old to keep. The folder is chosen by the user and may
     * have anything in it: only files with exactly the names given by [name] are ever returned, or
     * the ones of older versions of the app, where a backup was two files with the same date.
     */
    fun toDelete(names: List<String>, prefix: String): List<String> {
        val ours = Regex(
            Regex.escape(prefix) +
                    "-(?:backup-($DATE)\\.zip|workouts-($DATE)\\.db|settings-($DATE)\\.json)"
        )
        // the date is written so that sorting it as text also sorts by date
        val byDate = names.mapNotNull { name ->
            ours.matchEntire(name)?.let { match -> match.groupValues.drop(1).first { it.isNotEmpty() } to name }
        }.groupBy({ it.first }, { it.second })
        return byDate.keys.sortedDescending().drop(AUTO_BACKUPS_KEPT).flatMap(byDate::getValue)
    }

    private const val DATE = "\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}"
}
