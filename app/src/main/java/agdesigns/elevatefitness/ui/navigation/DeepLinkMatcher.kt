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
        // try match: workout/{programId}
        if (requestUri.authority == "workout") {
            return WorkoutDestination(
                programId = requestUri.pathSegments.firstOrNull()?.toLongOrNull() ?: 0L
            )
        }
        if (requestUri.authority == "bringtoforeground") {
            return NoDestination
        }
        return null
    }
}