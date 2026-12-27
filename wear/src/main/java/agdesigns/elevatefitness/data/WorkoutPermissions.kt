package agdesigns.elevatefitness.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.health.connect.HealthPermissions
import android.os.Build

/** Runtime permissions asked before a workout: calories, notification and heart rate. */
val WORKOUT_PERMISSIONS: List<String> = buildList {
    add(Manifest.permission.ACTIVITY_RECOGNITION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        add(Manifest.permission.POST_NOTIFICATIONS)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA)
        add(HealthPermissions.READ_HEART_RATE)
    else
        add(Manifest.permission.BODY_SENSORS)
}

fun Context.hasWorkoutPermissions(): Boolean = WORKOUT_PERMISSIONS.all {
    checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
}
