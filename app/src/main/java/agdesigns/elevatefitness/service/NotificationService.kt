package agdesigns.elevatefitness.service

import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.MainActivity
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.WORKOUT_NOTIFICATION_BRIDGE_TAG
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmapOrNull
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.NumberFormat
import java.util.logging.Level
import java.util.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

private const val TRACKER_SIZE_DP = 20
private const val TRACKER_GLYPH_INSET_DP = 3


data class WorkoutNotificationState(
    val setsPerExercise: List<Int> = emptyList(),
    val setsDonePerExercise: List<Int> = emptyList(),
    val currentExercise: Int = 0,
    val restTimeSecs: Long? = null,
    val restTimestamp: Long = 0L,
    val totalRest: Long? = null,
    val workoutStarted: Boolean = false,
    val currentExerciseImage: Int? = null,
)

fun getTintedIcon(context: Context, iconId: Int): Icon {
    // change icon tint depending on theme
    val tintColor = if (context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) {
        Color.WHITE
    } else {
        Color.BLACK
    }

    val drawable = ContextCompat.getDrawable(context, iconId)?.mutate()
    drawable?.setTint(tintColor)
    return Icon.createWithBitmap(
        drawable?.toBitmapOrNull(
            drawable.intrinsicWidth,
            drawable.intrinsicHeight
        )
    )
}

@Singleton
class NotificationService @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val notificationManager: NotificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val CHANNEL_NAME = context.getString(R.string.workout_notification_name)

    val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, IMPORTANCE_DEFAULT)

    @Volatile
    private var foregroundStarted = false

    // last notification built by updateNotification. The service starts asynchronously, so its
    // startForeground runs after our first notify: it must post this one, not a bare placeholder
    @Volatile
    var latestNotification: Notification? = null
        private set
    private val mainHandler = Handler(Looper.getMainLooper())

    // cache the last decoded exercise image to avoid decoding it on every notification update
    private var cachedImageRes: Int? = null
    private var cachedImage: Bitmap? = null

    init {
        notificationManager.createNotificationChannel(channel)
    }

    fun startForegroundService() {
        val intent = Intent(context, WorkoutForegroundService::class.java).apply {
            action = WorkoutForegroundService.ACTION_START
        }

        context.startForegroundService(intent)
        foregroundStarted = true
    }

    fun stopForegroundService() {
        val intent = Intent(context, WorkoutForegroundService::class.java).apply {
            action = WorkoutForegroundService.ACTION_STOP
        }
        context.startService(intent)
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    fun canPostPromotedNotifications() = notificationManager.canPostPromotedNotifications()

    fun buildBaseProgressStyle(state: WorkoutNotificationState): NotificationCompat.ProgressStyle {
        if (state.restTimeSecs != null && state.totalRest != null && state.restTimeSecs != 0L && state.totalRest != 0L) {
            return NotificationCompat.ProgressStyle()
                .setProgress((state.restTimeSecs * 100 / state.totalRest).toInt())
        }

        val totalSets = state.setsPerExercise.sum()
        if (totalSets == 0)
            return NotificationCompat.ProgressStyle().setProgressIndeterminate(true)

        val pointColor = Color.valueOf(
            236f / 255f, // Normalize red value to be between 0.0 and 1.0
            183f / 255f, // Normalize green value to be between 0.0 and 1.0
            255f / 255f, // Normalize blue value to be between 0.0 and 1.0
            1f,
        ).toArgb()
        val segmentColor = Color.valueOf(
            134f / 255f, // Normalize red value to be between 0.0 and 1.0
            247f / 255f, // Normalize green value to be between 0.0 and 1.0
            250f / 255f, // Normalize blue value to be between 0.0 and 1.0
            1f,
        ).toArgb()
        // color for exercises with complete sets (greenish)
        val segmentFinishedColor = Color.GREEN
        // color for exercises missing at least a set
        val segmentUnfinishedColor = Color.YELLOW

        // TODO: these don't work as intended. Only 4 points get drawn at wrong places
//                .setProgressPoints(
//                    notificationState.setsPerExercise.runningFold(
//                        initial = 0
//                    ) { acc, it ->
//                        acc + it
//                    }.map {
//                        NotificationCompat.ProgressStyle.Point(it * 100 / totalSets).setColor(pointColor)
//                    }
//                )
        // segments are styled by completion rather than by position: exercises can be done out of
        // order (e.g. 1 -> 3 -> 2), so one after the tracker may already be complete. Hence
        // styledByProgress = false (the system would fade everything after the tracker) and the
        // fading of not-yet-started exercises is done by hand
        val segmentNotStartedColor = Color.argb(
            Color.alpha(segmentColor) / 2,
            Color.red(segmentColor),
            Color.green(segmentColor),
            Color.blue(segmentColor)
        )
        val progressStyle = NotificationCompat.ProgressStyle()
            .setStyledByProgress(false)
            .setProgressSegments(
                state.setsPerExercise.mapIndexed { index, sets ->
                    val setsDone = state.setsDonePerExercise.getOrNull(index) ?: 0
                    val color = when {
                        setsDone >= sets -> segmentFinishedColor
                        index <= state.currentExercise || setsDone > 0 -> segmentUnfinishedColor
                        else -> segmentNotStartedColor
                    }
                    NotificationCompat.ProgressStyle.Segment(sets * 100 / totalSets).setColor(color)
                }
            )

        // the tracker marks where the user is: the current exercise
        var progress = 0
        for (i in 0 until state.currentExercise) {
            progress += state.setsPerExercise.getOrNull(i) ?: 0
        }
        progress += state.setsDonePerExercise.getOrNull(state.currentExercise) ?: 0
        return progressStyle.setProgress(progress * 100 / totalSets)
            .setProgressTrackerIcon(IconCompat.createWithBitmap(getTrackerBitmap()))
    }

    private var cachedTracker: Pair<Boolean, Bitmap>? = null

    /**
     * Tracker icon: the exercise glyph on a disc contrasting with the notification background,
     * so it stays readable on top of the (brightly colored) bar.
     */
    private fun getTrackerBitmap(): Bitmap {
        val night = context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        cachedTracker?.let { (cachedNight, bitmap) -> if (cachedNight == night) return bitmap }

        val discColor = if (night) Color.WHITE else Color.rgb(0x1C, 0x1B, 0x1F)
        val glyphColor = if (night) Color.BLACK else Color.WHITE
        // the system draws the tracker 20dp tall: render at that size in pixels so it stays sharp
        val density = context.resources.displayMetrics.density
        val size = (TRACKER_SIZE_DP * density).roundToInt()
        val inset = (TRACKER_GLYPH_INSET_DP * density).roundToInt()
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        canvas.drawCircle(
            size / 2f, size / 2f, size / 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = discColor }
        )
        ContextCompat.getDrawable(context, sharedR.drawable.ic_exercise)?.mutate()?.apply {
            setTint(glyphColor)
            setBounds(inset, inset, size - inset, size - inset)
            draw(canvas)
        }
        cachedTracker = night to bitmap
        return bitmap
    }

    suspend fun preloadExerciseImage(imageRes: Int) = withContext(Dispatchers.IO) {
        getExerciseImage(imageRes)
    }

    @Synchronized
    private fun getExerciseImage(imageRes: Int): Bitmap? {
        if (imageRes == cachedImageRes)
            return cachedImage

        // exercise images are large, downsample them to roughly the large icon size
        val targetSize = context.resources.getDimensionPixelSize(
            android.R.dimen.notification_large_icon_height
        ) * 2
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, imageRes, bounds)
        var sampleSize = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= targetSize)
            sampleSize *= 2
        val bitmap = BitmapFactory.decodeResource(
            context.resources,
            imageRes,
            BitmapFactory.Options().apply { inSampleSize = sampleSize }
        )

        cachedImageRes = imageRes
        cachedImage = bitmap
        return bitmap
    }

    fun buildBaseNotification(): NotificationCompat.Builder {
        val intent = Intent(context, MainActivity::class.java).apply {
            // No NEW_TASK / CLEAR_TASK flags — we want to resume!
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notificationBuilder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_foreground)
            .setOngoing(true)
            .setRequestPromotedOngoing(true)
            .setSilent(true)  // TODO: maybe no silent when rest == 3,2,1
            .setContentIntent(pendingIntent)
            .setContentTitle(context.getString(R.string.ongoing_workout_notification_title))
            // Live Updates get bridged to Wear OS 7+ watches: the tag lets the watch app stop
            // bridging this one while it shows its own workout Live Update
            .extend(
                NotificationCompat.WearableExtender()
                    .setBridgeTag(WORKOUT_NOTIFICATION_BRIDGE_TAG)
            )

        return notificationBuilder
    }



    fun updateNotification(state: WorkoutNotificationState) {
        if (!foregroundStarted)
            startForegroundService()

        val progressStyle = buildBaseProgressStyle(state)

        val notification = if (state.restTimeSecs != null && state.totalRest != null && state.restTimeSecs != 0L) {
            buildBaseNotification()
                .setSmallIcon(R.mipmap.ic_launcher_foreground)
                .setContentText(
                    context.getString(
                        R.string.remaining_rest_notification_content,
                        state.restTimeSecs
                    ))
                .setChronometerCountDown(true)
                .setUsesChronometer(true)
                .setShowWhen(true)
                .setWhen(state.restTimestamp)
                .setStyle(progressStyle)
                .setLargeIcon(
                    getTintedIcon(context, sharedR.drawable.ic_timer)
                )
                .build()
        } else {
            var contentText = context.resources.getQuantityString(
                R.plurals.ongoing_workout_notification_content,
                state.setsPerExercise.sum(),
                state.setsDonePerExercise.sum(),
                state.setsPerExercise.sum()
            )
            if (state.restTimeSecs == 0L) {
                contentText = context.getString(
                    R.string.ongoing_workout_rest_finished_notification,
                    contentText
                )
            }
            // status chip text: only shown in full if under ~7 characters, so show the workout
            // completion percentage (matches the progress bar). Not set while resting so the chip
            // shows the rest countdown instead
            val totalSets = state.setsPerExercise.sum()
            val shortCriticalText = if (totalSets == 0) null else {
                val percent = (state.setsDonePerExercise.sum() * 100 / totalSets).coerceIn(0, 100)
                NumberFormat.getPercentInstance().format(percent / 100.0)
            }
            buildBaseNotification()
                .setSmallIcon(R.mipmap.ic_launcher_foreground)
                .setContentText(contentText)
                .setShortCriticalText(shortCriticalText)
                .setStyle(progressStyle)
                .setLargeIcon(state.currentExerciseImage?.let { getExerciseImage(it) })
                .build()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            Logger.getLogger("canPostPromotedNotifications")
                .log(
                    Level.INFO,
                    notificationManager.canPostPromotedNotifications().toString())
            Logger.getLogger("hasPromotableCharacteristics")
                .log(
                    Level.INFO,
                    notification.hasPromotableCharacteristics().toString())
        }

        latestNotification = notification
        mainHandler.post {
            // the workout may have ended after this was posted
            if (foregroundStarted)
                notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    fun stop() {
        stopForegroundService()
        // this is a singleton, the next workout must start the foreground service again
        foregroundStarted = false
        latestNotification = null
        // drop pending updates, and cancel after one that may be running right now
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post { notificationManager.cancel(NOTIFICATION_ID) }
    }

    companion object {
        const val CHANNEL_ID = "live_updates_channel_id"
        const val NOTIFICATION_ID = 1234
    }
}
