package agdesigns.elevatefitness.ui.navigation

import agdesigns.elevatefitness.BuildConfig

import android.net.Uri

class DeepLinkMatcher(
    val requestUri: Uri
) {
    fun match(): Route? {
        if (requestUri.scheme != BuildConfig.PHONE_SCHEME) return null
        if (requestUri.authority == "autoopenworkout") {
            return WorkoutDestination(
                programId = 0L
            )
        }
        // try match: workout/{programId}[?start=true], start skips the preview (e.g., from the watch)
        if (requestUri.authority == "workout") {
            return WorkoutDestination(
                programId = requestUri.pathSegments.firstOrNull()?.toLongOrNull() ?: 0L,
                quickStart = requestUri.getQueryParameter("start") == "true"
            )
        }
        // the workout in progress, e.g., the phone app was closed during it
        if (requestUri.authority == "resumeworkout") {
            return WorkoutDestination(
                programId = 0L,
                resumeWorkout = true
            )
        }
        if (requestUri.authority == "bringtoforeground") {
            return NoDestination
        }
        return null
    }
}