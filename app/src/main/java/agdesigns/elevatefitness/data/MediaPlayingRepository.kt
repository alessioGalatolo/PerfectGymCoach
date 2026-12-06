package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.shared.MEDIA_IMAGES_PATH
import agdesigns.elevatefitness.shared.bitmapArrayStore
import agdesigns.elevatefitness.shared.grpc.Media.MediaPlaying
import agdesigns.elevatefitness.service.NotificationListener
import agdesigns.elevatefitness.shared.UrgentWearLocalDataStore
import agdesigns.elevatefitness.shared.WearBitmapArrayStore
import agdesigns.elevatefitness.shared.urgentProtoDataStore
import agdesigns.elevatefitness.utils.notificationAccessFlow
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.android.horologist.datalayer.phone.PhoneDataLayerAppHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class NowPlaying(
    val mediaId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val artwork: Bitmap? = null,
    val isPlaying: Boolean = false,
    val hasAccess: Boolean = false,
    val hasSession: Boolean = false,
    val activityIntent: PendingIntent? = null,
    val packageName: String? = null,
    val appLabel: String? = null
)

data class SessionSummary(
    val packageName: String,
    val appLabel: String,
    val isSelected: Boolean,
    val title: String?,
    val artist: String?,
    val isPlaying: Boolean
)

/**
 * Tracks the device's media sessions. Tracking runs only while [nowPlaying] is being collected
 * (with a short grace period), so callers never start or stop it themselves: collect [nowPlaying]
 * to show it, or call [syncToWear] to mirror it to the watch. Session state is only touched on
 * the main thread.
 */
@OptIn(ExperimentalHorologistApi::class)
class MediaPlayingRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val registry: WearDataLayerRegistry,
    private val datalayerHelper: PhoneDataLayerAppHelper
) {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val wearImagesStoreDeferred = CompletableDeferred<WearBitmapArrayStore>()
    private val wearMediaStoreDeferred = CompletableDeferred<UrgentWearLocalDataStore<MediaPlaying>>()

    private val manager: MediaSessionManager =
        context.getSystemService(MediaSessionManager::class.java)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val component = ComponentName(context, NotificationListener::class.java)

    // mainly used to recycle bitmap if song has not changed
    private var lastEmission: NowPlaying = NowPlaying()

    private val _nowPlaying = MutableStateFlow(NowPlaying())
    val nowPlaying: StateFlow<NowPlaying> = _nowPlaying.asStateFlow()

    private val _sessions = MutableStateFlow<List<SessionSummary>>(emptyList())
    val sessions: StateFlow<List<SessionSummary>> = _sessions.asStateFlow()

    private var currentController: MediaController? = null
    private var controllerCallback: MediaController.Callback? = null
    private var selectedPackageName: String? = null
    private var hasAccess: Boolean = false
    // true while the sessions listener is registered, guards callbacks already posted after removal
    private var observingSessions: Boolean = false

    init {
        ioScope.launch {
            if (datalayerHelper.isAvailable()) {
                wearMediaStoreDeferred.complete(
                    registry.urgentProtoDataStore<MediaPlaying>(
                        coroutineScope = ioScope,
                    )
                )
                wearImagesStoreDeferred.complete(
                    registry.bitmapArrayStore(
                        coroutineScope = ioScope,
                        path = MEDIA_IMAGES_PATH
                    )
                )
            }
        }
        // Track sessions while anyone observes nowPlaying
        mainScope.launch {
            SharingStarted.WhileSubscribed(STOP_TRACKING_DELAY_MS)
                .command(_nowPlaying.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { if (it == SharingCommand.START) track() }
        }
    }

    /** Mirrors [nowPlaying] to the watch until cancelled. */
    suspend fun syncToWear() = withContext(Dispatchers.IO) {
        if (!datalayerHelper.isAvailable()) return@withContext
        val mediaStore = wearMediaStoreDeferred.await()
        val imagesStore = wearImagesStoreDeferred.await()
        nowPlaying.collect { media ->
            mediaStore.urgentUpdateData {
                MediaPlaying.newBuilder()
                    .setTitle(media.title ?: "")
                    .setArtist(media.artist ?: "")
                    .setIsPlaying(media.isPlaying)
                    .build()
            }

            if (media.artwork != null) {
                imagesStore.updateData {
                    // avoid sending if same bitmap
                    if (it.getOrNull(0) == media.artwork)
                        it
                    else
                        listOf(media.artwork)
                }
            }
        }
    }

    // --- Controls ---
    fun play() = withController { it.transportControls.play() }
    fun pause() = withController { it.transportControls.pause() }

    fun lowerVolume() = withController { it.adjustVolume(AudioManager.ADJUST_LOWER, 0) }

    fun raiseVolume() = withController { it.adjustVolume(AudioManager.ADJUST_RAISE, 0) }

    fun togglePlayPause() = withController { c ->
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        if (playing) c.transportControls.pause() else c.transportControls.play()
    }
    fun next() = withController { it.transportControls.skipToNext() }
    fun previous() = withController { it.transportControls.skipToPrevious() }

    // --- Session selection ---
    fun selectSession(packageName: String) = mainHandler.post {
        selectedPackageName = packageName
        if (!observingSessions) return@post
        val list = activeSessions()
        switchTo(list.firstOrNull { it.packageName == packageName })
        // Refresh summaries with new selection
        handleSessionsChanged(list)
    }

    fun selectNextSession() = rotateSelection(+1)
    fun selectPreviousSession() = rotateSelection(-1)

    // --- Internals ---

    private suspend fun track() {
        try {
            notificationAccessFlow(context, component)
                .flowOn(Dispatchers.IO)
                .collectLatest { access ->
                    hasAccess = access
                    if (access) observeSessions() else emitNoAccess()
                }
        } finally {
            switchTo(null)
        }
    }

    // Suspends until cancelled, or until the system refuses access
    private suspend fun observeSessions() {
        try {
            manager.addOnActiveSessionsChangedListener(
                sessionsChangedListener,
                component,
                mainHandler
            )
            observingSessions = true
            handleSessionsChanged(manager.getActiveSessions(component))
            awaitCancellation()
        } catch (e: SecurityException) {
            Log.w(TAG, "Media sessions access refused", e)
            hasAccess = false
            emitNoAccess()
        } finally {
            observingSessions = false
            runCatching { manager.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
        }
    }

    private fun activeSessions(): List<MediaController> =
        try {
            manager.getActiveSessions(component)
        } catch (e: SecurityException) {
            Log.w(TAG, "Media sessions access refused", e)
            emptyList()
        }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            if (observingSessions)
                handleSessionsChanged(controllers.orEmpty())
        }

    private fun handleSessionsChanged(controllers: List<MediaController>) {
        if (!hasAccess) {
            emitNoAccess()
            return
        }

        _sessions.value = controllers.map { c ->
            val md = c.metadata
            val pb = c.playbackState
            SessionSummary(
                packageName = c.packageName,
                appLabel = appLabel(c.packageName),
                isSelected = c.packageName == (currentController?.packageName ?: selectedPackageName),
                title = md?.description?.title?.toString(),
                artist = md?.description?.subtitle?.toString(),
                isPlaying = pb?.state == PlaybackState.STATE_PLAYING
            )
        }

        val bestController = pickBest(controllers)
        if (bestController?.sessionToken != currentController?.sessionToken) {
            switchTo(bestController)
        } else {
            // Same controller: update NowPlaying fields from latest metadata
            emitFrom(currentController)
        }
    }

    private fun pickBest(controllers: List<MediaController>): MediaController? =
        controllers.maxByOrNull {
            var score = 0
            // first check if request package
            if (it.packageName == selectedPackageName)
                score += 10
            // look for common music app names
            if (it.packageName.contains("music", ignoreCase = true))
                score += 5
            if (it.packageName.contains("spotify", ignoreCase = true))
                score += 5
            if (it.packageName.contains("tidal", ignoreCase = true))
                score += 5
            if (it.packageName.contains("youtube", ignoreCase = true))
                score += 2
            if (it.metadata?.description?.title != null)
                score += 1
            // add 1 to current controller so that if same score, we prefer current controller
            if (it.sessionToken == currentController?.sessionToken)
                score += 1
            score
        }

    private fun switchTo(controller: MediaController?) {
        // Unregister old
        controllerCallback?.let { cb ->
            currentController?.unregisterCallback(cb)
        }
        controllerCallback = null
        currentController = controller

        if (controller == null) {
            _nowPlaying.update {
                NowPlaying(hasAccess = hasAccess, hasSession = false)
            }
            return
        }
        selectedPackageName = controller.packageName

        controllerCallback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                emitFrom(controller)
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                emitFrom(controller)
            }

            override fun onSessionDestroyed() {
                // Current controller died; trigger refresh
                if (observingSessions)
                    handleSessionsChanged(activeSessions())
            }
        }.also { controller.registerCallback(it, mainHandler) }

        emitFrom(controller)
    }

    private fun emitFrom(controller: MediaController?) {
        if (controller == null) return
        val md = controller.metadata
        val pb = controller.playbackState

        // Identify the track robustly
        val mediaId = md?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
            ?: md?.description?.mediaId
            ?: buildString {
                append(md?.description?.title?.toString() ?: "")
                append("|")
                append(md?.description?.subtitle?.toString() ?: "")
            }
        val art = if (lastEmission.mediaId == mediaId && lastEmission.artwork != null)
            lastEmission.artwork
        else
            md?.description?.iconBitmap
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)

        _nowPlaying.update {
            NowPlaying(
                mediaId = mediaId,
                title = md?.description?.title?.toString(),
                artist = md?.description?.subtitle?.toString(),
                artwork = art,
                isPlaying = pb?.state == PlaybackState.STATE_PLAYING,
                hasAccess = hasAccess,
                hasSession = true,
                packageName = controller.packageName,
                activityIntent = controller.sessionActivity,
                appLabel = appLabel(controller.packageName)
            )
        }
        lastEmission = _nowPlaying.value
        // Also refresh session list flags (selected/playing) cheaply
        val currentPkg = controller.packageName
        _sessions.update { list ->
            list.map {
                if (it.packageName == currentPkg) {
                    it.copy(
                        isSelected = true,
                        title = _nowPlaying.value.title,
                        artist = _nowPlaying.value.artist,
                        isPlaying = _nowPlaying.value.isPlaying
                    )
                } else {
                    it.copy(isSelected = false)
                }
            }
        }
    }

    private fun emitNoAccess() {
        _sessions.value = emptyList()
        switchTo(null)
    }

    // Transport controls must be invoked on main. When nobody is observing (e.g. a command from
    // the watch with the phone UI closed) the session is resolved on demand.
    private fun withController(action: (MediaController) -> Unit) {
        mainHandler.post {
            val c = currentController ?: pickBest(activeSessions()) ?: return@post
            action(c)
        }
    }

    private fun rotateSelection(step: Int) = mainHandler.post {
        val list = activeSessions()
        if (list.isEmpty()) return@post
        val idx = list.indexOfFirst { it.sessionToken == currentController?.sessionToken }
        val nextIdx = if (idx == -1) 0 else (idx + step).floorMod(list.size)
        selectSession(list[nextIdx].packageName)
    }

    private fun Int.floorMod(m: Int): Int = ((this % m) + m) % m

    private fun appLabel(packageName: String): String =
        try {
            val ai = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(ai).toString()
        } catch (_: Throwable) {
            packageName
        }

    private companion object {
        const val TAG = "MediaPlayingRepository"
        const val STOP_TRACKING_DELAY_MS = 5_000L
    }
}
