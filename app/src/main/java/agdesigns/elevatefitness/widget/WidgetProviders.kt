package agdesigns.elevatefitness.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import agdesigns.elevatefitness.di.appGraph

/** The widgets of the home screen. */
enum class HomeWidget(val provider: Class<out AppWidgetProvider>) {
    NEXT_WORKOUT(NextWorkoutWidgetProvider::class.java),
    WEEK(WeekWidgetProvider::class.java)
}

abstract class HomeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        update(context)

    // drawn for a specific size
    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        newOptions: Bundle
    ) = update(context)

    private fun update(context: Context) {
        val graph = context.appGraph
        val pendingResult = goAsync()
        graph.scope.launch {
            try {
                withTimeoutOrNull(UPDATE_TIMEOUT_MILLIS) { graph.widgetUpdater.updateNow() }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        // receivers have 10 seconds
        const val UPDATE_TIMEOUT_MILLIS = 9_000L
    }
}

class NextWorkoutWidgetProvider : HomeWidgetProvider()

class WeekWidgetProvider : HomeWidgetProvider()
