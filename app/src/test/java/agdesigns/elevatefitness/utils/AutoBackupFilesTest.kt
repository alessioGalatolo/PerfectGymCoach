package agdesigns.elevatefitness.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atTime
import agdesigns.elevatefitness.shared.plusDays

class AutoBackupFilesTest {
    private val prefix = "elevate-fitness"
    private val start = LocalDate(2026, 12, 28)

    private fun backups(count: Int, file: AutoBackupFile = AutoBackupFile.WORKOUTS, prefix: String = this.prefix) =
        (0 until count).map { file.name(start.plusDays(it.toLong()).atTime(9, 5), prefix) }

    @Test
    fun nameHasTheDate() {
        assertEquals(
            "elevate-fitness-workouts-2026-12-28_09-05-00.db",
            AutoBackupFile.WORKOUTS.name(start.atTime(9, 5), prefix)
        )
    }

    @Test
    fun onlyTheOldestAreDeleted() {
        // across the end of the year, in no particular order
        val names = backups(AUTO_BACKUPS_KEPT + 2)
        assertEquals(names.take(2).toSet(), AutoBackupFile.WORKOUTS.toDelete(names.shuffled(), prefix).toSet())
        assertEquals(emptyList<String>(), AutoBackupFile.WORKOUTS.toDelete(names.take(AUTO_BACKUPS_KEPT), prefix))
    }

    @Test
    fun otherFilesAreNeverDeleted() {
        val others = backups(9, AutoBackupFile.SETTINGS) +
                backups(9, prefix = "elevate-fitness-debug") +
                backups(9).map { "copy of $it" } +
                backups(9).map { it.replace(".db", " (1).db") } +
                listOf("backup.db", "photo.jpg", "elevate-fitness-workouts-mine.db")
        assertEquals(emptyList<String>(), AutoBackupFile.WORKOUTS.toDelete(others, prefix))
    }
}
