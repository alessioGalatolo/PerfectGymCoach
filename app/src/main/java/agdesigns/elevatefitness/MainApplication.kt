package agdesigns.elevatefitness

import agdesigns.elevatefitness.di.AppGraph
import android.app.Application
import dev.zacsweers.metro.createGraphFactory
import android.content.res.Configuration
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class MainApplication: Application() {
    /** Lazy: content providers and receivers can need it before [onCreate]. */
    val graph: AppGraph by lazy { createGraphFactory<AppGraph.Factory>().create(this) }

    override fun onCreate() {
        super.onCreate()
        graph.phoneWorkoutRepository.clearStaleWatchWorkout()
        graph.widgetUpdater.start()
        graph.scope.launch { graph.autoBackupRepository.ensureScheduled() }
        // Crashlytics persists this flag itself, keeping it in sync also covers preference imports
        graph.scope.launch {
            graph.preferences.getCrashReporting().distinctUntilChanged().collect {
                FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = it
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // language, colors and font size are part of what is drawn in the widgets
        graph.widgetUpdater.refresh()
    }
}
