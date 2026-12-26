package agdesigns.elevatefitness.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The widgets of the home screen. */
enum class HomeWidget(val provider: Class<out AppWidgetProvider>) {
    NEXT_WORKOUT(NextWorkoutWidgetProvider::class.java),
    WEEK(WeekWidgetProvider::class.java)
}

abstract class HomeWidgetProvider : AppWidgetProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WidgetEntryPoint {
        fun widgetUpdater(): WidgetUpdater
        fun scope(): CoroutineScope
    }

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
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext, WidgetEntryPoint::class.java
        )
        val pendingResult = goAsync()
        entryPoint.scope().launch {
            try {
                withTimeoutOrNull(UPDATE_TIMEOUT_MILLIS) { entryPoint.widgetUpdater().updateNow() }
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
