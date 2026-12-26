package agdesigns.elevatefitness

import agdesigns.elevatefitness.data.AutoBackupRepository
import agdesigns.elevatefitness.data.PhoneWorkoutRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.widget.WidgetUpdater
import android.app.Application
import android.content.res.Configuration
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MainApplication: Application() {
    @Inject lateinit var preferences: PreferenceRepository
    @Inject lateinit var scope: CoroutineScope
    @Inject lateinit var phoneWorkoutRepository: PhoneWorkoutRepository
    @Inject lateinit var widgetUpdater: WidgetUpdater
    @Inject lateinit var autoBackupRepository: AutoBackupRepository

    override fun onCreate() {
        super.onCreate()
        phoneWorkoutRepository.clearStaleWatchWorkout()
        widgetUpdater.start()
        scope.launch { autoBackupRepository.ensureScheduled() }
        // Crashlytics persists this flag itself, keeping it in sync also covers preference imports
        scope.launch {
            preferences.getCrashReporting().distinctUntilChanged().collect {
                FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = it
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // language, colors and font size are part of what is drawn in the widgets
        widgetUpdater.refresh()
    }
}
