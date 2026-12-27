package agdesigns.elevatefitness.widget

import agdesigns.elevatefitness.ui.theme.elevateFitnessColorScheme
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.get
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.roundToInt
import kotlinx.datetime.LocalDate
import agdesigns.elevatefitness.shared.plusDays

/**
 * Draws the widgets as a launcher would: the player of the system does not support everything the
 * library can write, and only fails when drawing (with a warning sign in place of the widget).
 * The drawings are kept in the files of the app, in "widgets".
 */
@RunWith(AndroidJUnit4::class)
class WidgetRendererTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private val monday = LocalDate(2026, 12, 21)
    private val state = WidgetState(
        nextWorkout = NextWorkout(
            programId = 1,
            name = "Chest, Shoulders, Triceps",
            exerciseNames = listOf(
                "Dumbbell bench press", "Chest press", "Machine fly", "Dumbbell shoulder press",
                "Dumbbell skull crusher"
            )
        ),
        workoutInProgress = false,
        week = WeekProgress(
            today = monday.plusDays(3),
            weekStart = monday,
            workoutDays = setOf(monday, monday.plusDays(2)),
            workoutsDone = 2,
            target = 3,
            currentStreak = 4
        )
    )
    private val states = mapOf(
        "next" to state,
        "progress" to state.copy(workoutInProgress = true),
        "empty" to state.copy(nextWorkout = null)
    )
    private val sizes = mapOf(
        "large" to WidgetSize(330f, 220f),
        "medium" to WidgetSize(216f, 200f),
        "row" to WidgetSize(330f, 80f),
        "small" to WidgetSize(110f, 80f),
        // one row in landscape
        "flat" to WidgetSize(487f, 51f)
    )

    @Test
    fun drawnBySystemPlayer() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA)
        drawAll(asDocument = true)
    }

    @Test
    fun drawnAsBitmap() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        drawAll(asDocument = false)
    }

    private fun drawAll(asDocument: Boolean) {
        val failed = mutableListOf<String>()
        for (night in listOf(false, true)) {
            val themed = context.createConfigurationContext(
                Configuration(context.resources.configuration).apply {
                    uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or
                            if (night) Configuration.UI_MODE_NIGHT_YES
                            else Configuration.UI_MODE_NIGHT_NO
                }
            )
            val container =
                elevateFitnessColorScheme(themed, darkTheme = night).surfaceContainer.toArgb()
            for (widget in HomeWidget.entries) for ((sizeName, size) in sizes)
                for ((stateName, state) in states) {
                    // the week does not depend on the next workout
                    if (widget == HomeWidget.WEEK && stateName != "next") continue
                    val views = runBlocking {
                        renderWidget(themed, listOf(size), widget, state, asDocument)
                    }
                    val name = listOf(
                        if (asDocument) "document" else "bitmap",
                        widget.name.lowercase(), sizeName, stateName, if (night) "dark" else "light"
                    ).joinToString("-")
                    val drawing = draw(themed, views, size)
                    save(drawing, name)
                    // the background, above any content
                    if (drawing[drawing.width / 2, 4] != container) failed += name
                }
        }
        assertEquals("Not drawn", emptyList<String>(), failed)
    }

    private fun draw(context: Context, views: RemoteViews, size: WidgetSize): Bitmap {
        val density = context.resources.displayMetrics.density
        return WidgetHost.draw(
            context, views, (size.width * density).roundToInt(), (size.height * density).roundToInt()
        )
    }

    private fun save(bitmap: Bitmap, name: String) {
        val folder = File(context.filesDir, "widgets").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
