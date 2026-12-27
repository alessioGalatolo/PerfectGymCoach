package agdesigns.elevatefitness.ui.common

import agdesigns.elevatefitness.data.MediaPlayingRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import android.app.PendingIntent
import android.graphics.Bitmap
import agdesigns.elevatefitness.utils.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey


data class MediaPlayingState(
    val title: String? = null,
    val artist: String? = null,
    val artwork: Bitmap? = null,
    val packageName: String? = null,
    val isPlaying: Boolean = false,
    val needsAccess: Boolean = true,
    val hasSession: Boolean = false,
    val canAskAccess: Boolean = false,
    val activityIntent: PendingIntent? = null
)

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class MediaViewModel(
    private val medias: MediaPlayingRepository,
    private val preferences: PreferenceRepository
) : ViewModel() {

    val state: StateFlow<MediaPlayingState> =
        combine(
            medias.nowPlaying,
            preferences.getDontWantNotificationAccess()
        ) { np, dontWantAccess ->
            Log.d("MediaViewModel", "Received $np")
            MediaPlayingState(
                title = np.title,
                artist = np.artist,
                artwork = np.artwork,
                packageName = np.packageName,
                isPlaying = np.isPlaying,
                needsAccess = !np.hasAccess,
                canAskAccess = !dontWantAccess,
                hasSession = np.hasSession,
                activityIntent = np.activityIntent
            )
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            MediaPlayingState()
        )

    init {
        // mirror media to the watch while this screen exists (the ViewModel outlives screen-off).
        // Overlapping ViewModels each run their own sync, cancelled with their own scope.
        viewModelScope.launch { medias.syncToWear() }
    }

    fun togglePlayPause() {
        medias.togglePlayPause()
    }

    fun playNext() {
        medias.next()
    }

    fun resetCanRequestAccess() {
        viewModelScope.launch {
            preferences.setDontWantNotificationAccess(false)
        }
    }
}
