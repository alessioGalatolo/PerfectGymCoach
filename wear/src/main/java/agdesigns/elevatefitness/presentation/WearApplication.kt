package agdesigns.elevatefitness.presentation

import agdesigns.elevatefitness.service.setPhoneWorkoutNotificationBridging
import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class WearApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // no workout can be running in a new process: if the previous one died mid-workout, it
        // left the phone's workout notification unbridged
        setPhoneWorkoutNotificationBridging(this, bridged = true)
    }
}
