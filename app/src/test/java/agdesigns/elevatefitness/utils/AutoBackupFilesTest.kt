package agdesigns.elevatefitness.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atTime
import agdesigns.elevatefitness.shared.plusDays

class AutoBackupFilesTest {
    private val prefix = "elevate-fitness"
    private val start = LocalDate(2026, 12, 28)

    private fun backups(count: Int, prefix: String = this.prefix) =
        (0 until count).map { AutoBackupFile.name(start.plusDays(it.toLong()).atTime(9, 5), prefix) }

    /** The two files older versions of the app wrote for each backup. */
    private fun oldBackups(count: Int) = backups(count).flatMap {
        listOf(
            it.replace("-backup-", "-workouts-").replace(".zip", ".db"),
            it.replace("-backup-", "-settings-").replace(".zip", ".json")
        )
    }

    @Test
    fun nameHasTheDate() {
        assertEquals(
            "elevate-fitness-backup-2026-12-28_09-05-00.zip",
            AutoBackupFile.name(start.atTime(9, 5), prefix)
        )
    }

    @Test
    fun onlyTheOldestAreDeleted() {
        // across the end of the year, in no particular order
        val names = backups(AUTO_BACKUPS_KEPT + 2)
        assertEquals(names.take(2).toSet(), AutoBackupFile.toDelete(names.shuffled(), prefix).toSet())
        assertEquals(emptyList<String>(), AutoBackupFile.toDelete(names.take(AUTO_BACKUPS_KEPT), prefix))
    }

    @Test
    fun backupsOfOlderVersionsAreReplacedByTheNewOnes() {
        val old = oldBackups(AUTO_BACKUPS_KEPT)
        val new = backups(AUTO_BACKUPS_KEPT + 1).takeLast(1)
        assertEquals(emptyList<String>(), AutoBackupFile.toDelete(old, prefix))
        // both files of the oldest one
        assertEquals(old.take(2).toSet(), AutoBackupFile.toDelete((old + new).shuffled(), prefix).toSet())
    }

    @Test
    fun otherFilesAreNeverDeleted() {
        val others = backups(9, prefix = "elevate-fitness-debug") +
                backups(9).map { "copy of $it" } +
                backups(9).map { it.replace(".zip", " (1).zip") } +
                backups(9).map { it.replace(".zip", ".db") } +
                // manual backups
                (10..19).map { "elevate-fitness-2026-12-$it.zip" } +
                listOf("backup.db", "photo.jpg", "elevate-fitness-backup-mine.zip")
        assertEquals(emptyList<String>(), AutoBackupFile.toDelete(others, prefix))
    }
}
