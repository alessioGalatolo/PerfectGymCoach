package agdesigns.elevatefitness.service

import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.presentation.WearActivity
import agdesigns.elevatefitness.data.WearRepository
import agdesigns.elevatefitness.data.datastore.CalibrationDataStore
import agdesigns.elevatefitness.data.db.dao.ExerciseParamsDao
import agdesigns.elevatefitness.data.db.entity.toEntity
import agdesigns.elevatefitness.data.db.entity.toExerciseParams
import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.utils.RepAndTempoCounter
import agdesigns.elevatefitness.utils.SensorRecorder
import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Binder
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.core.app.NotificationCompat
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.graphics.Color
import java.text.NumberFormat
import androidx.wear.ongoing.Status
import androidx.wear.ongoing.OngoingActivity
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
import android.health.connect.HealthPermissions
import android.os.IBinder
import android.util.Log
import androidx.concurrent.futures.await
import androidx.health.services.client.ExerciseClient
import androidx.health.services.client.ExerciseUpdateCallback
import androidx.health.services.client.HealthServices
import androidx.health.services.client.HealthServicesClient
import androidx.health.services.client.HealthServicesException
import androidx.health.services.client.clearUpdateCallback
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.DeltaDataType
import androidx.health.services.client.data.ExerciseConfig
import androidx.health.services.client.data.ExerciseLapSummary
import androidx.health.services.client.data.ExerciseTrackedStatus.Companion.NO_EXERCISE_IN_PROGRESS
import androidx.health.services.client.data.ExerciseTrackedStatus.Companion.OTHER_APP_IN_PROGRESS
import androidx.health.services.client.data.ExerciseTrackedStatus.Companion.OWNED_EXERCISE_IN_PROGRESS
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.ExerciseUpdate
import androidx.health.services.client.data.WarmUpConfig
import androidx.health.services.client.endExercise
import androidx.health.services.client.getCapabilities
import androidx.health.services.client.prepareExercise
import androidx.health.services.client.startExercise
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.seconds

@AndroidEntryPoint
class WorkoutService: LifecycleService() {
    @Inject
    lateinit var repository: WearRepository
    @Inject
    lateinit var exerciseParamsDao: ExerciseParamsDao
    @Inject
    lateinit var calibrationDataStore: CalibrationDataStore
    private lateinit var notificationManager: NotificationManager

    private lateinit var healthClient: HealthServicesClient
    private lateinit var exerciseClient: ExerciseClient

    private lateinit var sensorManager: SensorManager
    private var gyroSensor: Sensor? = null
    private var accelSensor: Sensor? = null
    private var gravitySensor: Sensor? = null

    // accessed from the sensor thread, Dispatchers.IO and the main thread
    private val repAndTempoCounters = ConcurrentHashMap<Long, RepAndTempoCounter>()
    private lateinit var sensorRecorder: SensorRecorder
    private val _activeExerciseId = MutableStateFlow<Long?>(null)

    private val accelerationListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val name = _activeExerciseId.value ?: return
            repAndTempoCounters[name]?.onLinearAcceleration(
                event.values,
                event.timestamp
            )
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
    }

    private val gravityListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val name = _activeExerciseId.value ?: return
            repAndTempoCounters[name]?.onGravity(
                event.values,
                event.timestamp
            )
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
    }

    private val gyroscopeListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val name = _activeExerciseId.value ?: return
            repAndTempoCounters[name]?.onGyroscope(
                event.values,
                event.timestamp
            )
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
    }


    /*
     * Checks whether the bound activity has really gone away (in which case a foreground service
     * with notification is created) or simply orientation change (no-op).
     */
    private var configurationChange = false

    private val serviceRunningInForeground: Boolean
        get() = this.foregroundServiceType != 0

    private var isStarted = false
    private var isBound = false

    private val localBinder = LocalBinder()

    private var workoutActive: Boolean = false

    private val _otherAppInProgress = MutableStateFlow(false)
    val otherAppInProgress: StateFlow<Boolean> = _otherAppInProgress.asStateFlow()

    private val _exerciseMetrics = MutableSharedFlow<ExerciseMetrics>(
        replay = 1,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private val exerciseUpdateCallback = object : ExerciseUpdateCallback {
        override fun onRegistered() { }

        override fun onRegistrationFailed(throwable: Throwable) {
            Log.e(TAG, "Exercise registration failed", throwable)
        }

        override fun onExerciseUpdateReceived(update: ExerciseUpdate) {
            val latestMetrics = update.latestMetrics
            val heartRate = latestMetrics.getData(DataType.HEART_RATE_BPM).map {
                it.timeDurationFromBoot to it.value
            }
            val caloriesTotal = latestMetrics.getData(DataType.CALORIES_TOTAL)?.total
            val heartBeatStats = latestMetrics.getData(DataType.HEART_RATE_BPM_STATS)
            _exerciseMetrics.tryEmit(
                ExerciseMetrics(
                    totalCalories = caloriesTotal,
                    heartRates = heartRate,
                    maxHeartRate = heartBeatStats?.max,
                    averageHeartRate = heartBeatStats?.average,
                    minHeartRate = heartBeatStats?.min
                )
            )
        }

        override fun onLapSummaryReceived(lapSummary: ExerciseLapSummary) {}

        override fun onAvailabilityChanged(dataType: DataType<*, *>, availability: Availability) { }
    }

    // Saved for use when user confirms overriding another app's exercise
    private var pendingExerciseType: ExerciseType? = null
    private var pendingCanCollectCalories: Boolean = false
    private var pendingCanCollectHeartBeat: Boolean = false

    private fun canCollectHeartBeat(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            HealthPermissions.READ_HEART_RATE
        } else {
            Manifest.permission.BODY_SENSORS
        }
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun canCollectCalories(): Boolean {
        return checkSelfPermission(
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED
    }

    data class ExerciseMetrics(
        val totalCalories: Double? = null,
        val heartRates: List<Pair<Duration, Double>> = emptyList(),
        val maxHeartRate: Double? = null,
        val averageHeartRate: Double? = null,
        val minHeartRate: Double? = null
    )

    fun exerciseMetricsFlow(): SharedFlow<ExerciseMetrics> = _exerciseMetrics.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun repCountFlow(): Flow<Int?> = _activeExerciseId.flatMapLatest { id ->
        id?.let { repAndTempoCounters[it] }?.repCountFlow?.map { it as Int? } ?: flowOf(null)
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate()")
        healthClient = HealthServices.getClient(applicationContext)
        exerciseClient = healthClient.exerciseClient

        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        sensorRecorder = SensorRecorder(sensorManager, SensorRecorder.recordingsDir(this))

        lifecycleScope.launch {
            repository.workoutNotificationState.collect { state ->
                // before startForeground there is nothing to update, it posts the latest state
                if (workoutActive && serviceRunningInForeground)
                    notificationManager.notify(NOTIFICATION_ID, generateNotification(state))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        Log.d(TAG, "onStartCommand()")

        if (intent?.getBooleanExtra(EXTRA_CANCEL_WORKOUT_FROM_NOTIFICATION, false) == true) {
            // "stop workout" action of the ongoing notification
            stopWorkout()
            return START_NOT_STICKY
        }

        if (!isStarted) {
            isStarted = true

            if (!isBound) {
                // We may have been restarted by the system. Manage our lifetime accordingly.
                stopSelfIfNotRunning()
            }
        }
        return START_STICKY
    }

    private fun stopSelfIfNotRunning() {
        lifecycleScope.launch {
            // We may have been restarted by the system. Check for an ongoing exercise.
            if (!workoutActive) {
                try {
                    exerciseClient.endExercise()
                } catch (exception: HealthServicesException) {
                    Log.e(TAG, "Error ending exercise", exception)
                }
                sensorManager.unregisterListener(accelerationListener)
                sensorManager.unregisterListener(gravityListener)
                sensorManager.unregisterListener(gyroscopeListener)
                sensorRecorder.stop()
                // We have nothing to do, so we can stop.
                stopSelf()
            }
        }
    }


    override fun onBind(intent: Intent): IBinder {
        super.onBind(intent)
        handleBind()

        return localBinder
    }

    override fun onRebind(intent: Intent?) {
        super.onRebind(intent)

        handleBind()
    }

    private fun handleBind() {
        if (!isBound) {
            isBound = true
            // Start ourself. This will begin collecting exercise state if we aren't already.
            startService(Intent(this, this::class.java))
        }
    }

    override fun onUnbind(intent: Intent): Boolean {
        Log.d(TAG, "onUnbind()")
        isBound = false
        lifecycleScope.launch {
            // Client can unbind because it went through a configuration change, in which case it
            // will be recreated and bind again shortly. Wait a few seconds, and if still not bound,
            // manage our lifetime accordingly.
            delay(UNBIND_DELAY)
            if (!isBound) {
                stopSelfIfNotRunning()
            }
        }
        // Allow clients to re-bind. We will be informed of this in onRebind().
        return true
    }

    fun startWorkout() {
        Log.d(TAG, "startWorkout()")
        workoutActive = true
        // a previous stopWorkout() may have stopped the service while still bound
        startService(Intent(this, this::class.java))

        accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        if (!serviceRunningInForeground) {
            Log.d(TAG, "Posting ongoing activity notification")

            val notification = generateNotification(repository.workoutNotificationState.value)
            // the phone's workout Live Update would be bridged here on Wear OS 7+, a duplicate
            setPhoneWorkoutNotificationBridging(this, bridged = false)
            val canCollectCalories = canCollectCalories()
            val canCollectHeartBeat = canCollectHeartBeat()
            lifecycleScope.launch {
                // let's check the best supported exercise
                var bestSupportedExercise: ExerciseType? = null
                val supportedExercises = exerciseClient.getCapabilities().supportedExerciseTypes
                val types2try = listOf(
                    ExerciseType.WORKOUT,
                    ExerciseType.STRENGTH_TRAINING,
                    ExerciseType.WEIGHTLIFTING
                )
                for (type in types2try) {
                    if (type in supportedExercises) {
                        bestSupportedExercise = type
                    }
                }
                if (bestSupportedExercise == null) {
                    Log.e(TAG, "No supported exercise type")
                    return@launch
                }
                if (!canCollectCalories && !canCollectHeartBeat) {
                    Log.d(TAG, "No supported data types were granted permission")
                    return@launch
                }
                val exerciseInfo = exerciseClient.getCurrentExerciseInfoAsync().await()
                when (exerciseInfo.exerciseTrackedStatus) {
                    OTHER_APP_IN_PROGRESS -> {
                        Log.d(TAG, "OTHER_APP_IN_PROGRESS — prompting user")
                        pendingExerciseType = bestSupportedExercise
                        pendingCanCollectCalories = canCollectCalories
                        pendingCanCollectHeartBeat = canCollectHeartBeat
                        _otherAppInProgress.value = true
                        return@launch
                    }

                    OWNED_EXERCISE_IN_PROGRESS -> {
                        Log.d(TAG, "OWNED_EXERCISE_IN_PROGRESS: will try to end previous and retry")
                        try {
                            exerciseClient.endExercise()
                        } catch (exception: HealthServicesException) {
                            Log.e(TAG, "Error ending exercise", exception)
                        }
                        delay(1.seconds)
                    }

                    NO_EXERCISE_IN_PROGRESS -> Log.d(TAG, "NO_EXERCISE_IN_PROGRESS")
                }
                prepareAndStartExercise(
                    bestSupportedExercise,
                    canCollectCalories,
                    canCollectHeartBeat
                )
            }

            startForeground(
                NOTIFICATION_ID,
                notification,
                if (
                    (canCollectHeartBeat || canCollectCalories) &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                )
                    FOREGROUND_SERVICE_TYPE_HEALTH
                else
                    FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        }
    }

    private suspend fun prepareAndStartExercise(
        exerciseType: ExerciseType,
        canCollectCalories: Boolean,
        canCollectHeartBeat: Boolean
    ) {
        var deltaDataTypes: Set<DataType<*, *>> = buildSet {
            if (canCollectCalories) add(DataType.CALORIES)
            if (canCollectHeartBeat) add(DataType.HEART_RATE_BPM)
        }
        val capabilities = exerciseClient
            .getCapabilities()
            .getExerciseTypeCapabilities(exerciseType)
        deltaDataTypes = deltaDataTypes.intersect(capabilities.supportedDataTypes)
        val warmupConfig = WarmUpConfig(
            exerciseType,
            // this is unchecked but both CALORIES and HEART_RATE_BPM are DeltaDataType
            deltaDataTypes as Set<DeltaDataType<*, *>>
        )
        exerciseClient.prepareExercise(warmupConfig)

        // Now, we can add non-DeltaDataTypes
        val allDataTypes = buildSet {
            if (canCollectCalories) {
                add(DataType.CALORIES)
                add(DataType.CALORIES_TOTAL)
            }
            if (canCollectHeartBeat) {
                add(DataType.HEART_RATE_BPM)
                add(DataType.HEART_RATE_BPM_STATS)
            }
        }.intersect(capabilities.supportedDataTypes)
        val exerciseConfig = ExerciseConfig(
            exerciseType = exerciseType,
            dataTypes = allDataTypes,
            isAutoPauseAndResumeEnabled = false,
            isGpsEnabled = false,
        )
        exerciseClient.startExercise(exerciseConfig)
        exerciseClient.setUpdateCallback(exerciseUpdateCallback)
    }

    fun confirmKillOtherApp() {
        val exerciseType = pendingExerciseType ?: return
        _otherAppInProgress.value = false
        lifecycleScope.launch {
            prepareAndStartExercise(
                exerciseType,
                pendingCanCollectCalories,
                pendingCanCollectHeartBeat
            )
            pendingExerciseType = null
        }
    }

    suspend fun initSetTracking(
        exerciseId: Long,
        wearRepTrackable: Workout.WearRepTrackable,
        firstPhase: Workout.FirstPhase
    ) {
        _activeExerciseId.value?.let { prev ->
            if (prev != exerciseId) {
                Log.d(TAG, "Stopping rep tracking for exerciseId $prev")
                repAndTempoCounters[prev]?.let { counter ->
                    exerciseParamsDao.upsert(counter.getTunedParameters().toEntity())
                }
            }
        }
        if (wearRepTrackable == Workout.WearRepTrackable.NOT_TRACKABLE) {
            _activeExerciseId.value = exerciseId
            Log.d(TAG, "Exercise is not trackable, won't start rep tracking")
            return
        }
        if (!repAndTempoCounters.containsKey(exerciseId)) {
            val rotationMovement = wearRepTrackable == Workout.WearRepTrackable.ROTATION_MOVEMENT
            val savedParams = exerciseParamsDao.getById(exerciseId)
            val initialParams = savedParams?.toExerciseParams(firstPhase, rotationMovement)
                ?: RepAndTempoCounter.ExerciseParams(
                        exerciseId = exerciseId,
                        firstPhase = firstPhase,
                        rotationMovement = rotationMovement,
                )
            repAndTempoCounters[exerciseId] = RepAndTempoCounter(
                // only necessary due to a bug in the last db migration, can remove the copy later
                initialParams.copy(
                    firstPhase = firstPhase,
                    rotationMovement = rotationMovement
                ),
                accelOffset = calibrationDataStore.accelNoiseFloor.first()
            )
        }
        _activeExerciseId.value = exerciseId
        Log.d(TAG, "Started rep tracking for: $exerciseId")
    }

    fun startSetTracking() {
        if (accelSensor == null || gravitySensor == null || gyroSensor == null) {
            Log.d(TAG, "Sensors not available")
            return
        }
        sensorManager.registerListener(accelerationListener, accelSensor, SensorManager.SENSOR_DELAY_GAME)
        sensorManager.registerListener(gravityListener, gravitySensor, SensorManager.SENSOR_DELAY_GAME)
        sensorManager.registerListener(gyroscopeListener, gyroSensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stopSetTracking() {
        sensorManager.unregisterListener(accelerationListener)
        sensorManager.unregisterListener(gravityListener)
        sensorManager.unregisterListener(gyroscopeListener)
    }

    fun setTrackingTruthAndGetResults(exerciseId: Long, groundTruthReps: Int): RepAndTempoCounter.SetResult? {
        val counter = repAndTempoCounters[exerciseId] ?: return null
        Log.d(TAG, "Results pre: ${counter.getResults()}")
        counter.reportActualReps(groundTruthReps)
        Log.d(TAG, "Results post: ${counter.getResults()}")
        val results = counter.getResults()
        _activeExerciseId.value?.let { repAndTempoCounters[it] }?.reset()
        return results
    }

    /* Raw sensor recording (developer option), see SensorRecorder */
    fun startSensorRecording() = sensorRecorder.start()

    fun stopSensorRecording() = sensorRecorder.stop()

    fun markSensorRecording(name: String, extra: JSONObject? = null) =
        sensorRecorder.mark(name, extra)

    /** Returns the id of the completed recording, null if not recording. */
    fun cutSensorRecording(setInfo: JSONObject): String? = sensorRecorder.cut(setInfo)

    /**
     * Collect linear acceleration samples while the user is still, then return the
     * standard deviation as the sensor noise floor. Called once per device lifetime
     * when tempo/ROM tracking is first enabled.
     */
    suspend fun runCalibration(
        durationMs: Long = 5000L,
    ): List<Float> {
        val samplesX = mutableListOf<Float>()
        val samplesY = mutableListOf<Float>()
        val samplesZ = mutableListOf<Float>()

        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            ?: return emptyList()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                samplesX.add(event.values[0])
                samplesY.add(event.values[1])
                samplesZ.add(event.values[2])
            }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
        }
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        delay(durationMs)
        sensorManager.unregisterListener(listener)
        if (samplesX.size < 2)
            return emptyList()
        val meanX = samplesX.average().toFloat()
        val meanY = samplesY.average().toFloat()
        val meanZ = samplesZ.average().toFloat()

        Log.d(TAG, "Calibration mean: x = $meanX, y = $meanY, z = $meanZ")
        return listOf(meanX, meanY, meanZ)
    }

    fun stopWorkout() {
        Log.d(TAG, "stopWorkout()")
        // lets stopSelfIfNotRunning() end the Health Services exercise
        workoutActive = false
        stopSetTracking()
        sensorRecorder.stop()
        val counters = repAndTempoCounters.values.map { it.getTunedParameters().toEntity() }
        repAndTempoCounters.clear()
        lifecycleScope.launch {
            counters.forEach { exerciseParamsDao.upsert(it) }
            try {
                exerciseClient.clearUpdateCallback(exerciseUpdateCallback)
            } catch (e: Exception) {
                Log.e(TAG, "Error clearing exercise callback", e)
            }
        }

        if (serviceRunningInForeground) {
            Log.d(TAG, "Removing ongoing activity notification")
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        setPhoneWorkoutNotificationBridging(this, bridged = true)
        stopSelfIfNotRunning()
    }


    /*
     * Generates the ongoing workout notification. It is both an Ongoing Activity (shown on the
     * watch face of older Wear OS versions) and a Live Update (Wear OS 7+), the latter mirroring
     * the phone's one: progress through the workout's sets and the rest countdown.
     */
    private fun generateNotification(state: WorkoutNotificationState): Notification {
        Log.d(TAG, "generateNotification()")

        val titleText = getString(R.string.active_workout)

        // Attempting to create an existing notification channel with its original values performs
        // no operation, so it's safe to do it every time.
        val notificationChannel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            titleText,
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        notificationManager.createNotificationChannel(notificationChannel)

        val launchActivityIntent = Intent(this, WearActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val cancelIntent = Intent(this, WorkoutService::class.java)
        cancelIntent.putExtra(EXTRA_CANCEL_WORKOUT_FROM_NOTIFICATION, true)

        val servicePendingIntent = PendingIntent.getService(
            this,
            0,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val activityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchActivityIntent,
            PendingIntent.FLAG_IMMUTABLE,
        )

        val totalSets = state.setsPerExercise.sum()
        val setsDone = state.setsPerExercise.indices.sumOf { i ->
            (state.setsDonePerExercise.getOrNull(i) ?: 0).coerceIn(0, state.setsPerExercise[i])
        }
        // a rest that is already over is shown as not resting, without waiting for an update
        val restEndMillis = state.restEndMillis?.takeIf { it > System.currentTimeMillis() }
        val contentText = when {
            restEndMillis != null -> getString(R.string.workout_notification_resting)
            totalSets > 0 -> resources.getQuantityString(
                R.plurals.workout_notification_sets_done, totalSets, setsDone, totalSets
            )
            else -> getString(R.string.workout_notification_started_text)
        }

        val notificationBuilder = NotificationCompat.Builder(applicationContext, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(state.exerciseName ?: titleText)
            .setContentText(contentText)
            .setSmallIcon(R.mipmap.ic_launcher_foreground)
            .setStyle(buildProgressStyle(state, setsDone, totalSets))
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            // the notification is updated on every set and rest: only alert when first posted
            .setOnlyAlertOnce(true)
            // Makes Notification an Ongoing Notification (a Notification with a background task).
            .setOngoing(true)
            // Live Update on Wear OS 7+ (needs POST_PROMOTED_NOTIFICATIONS)
            .setRequestPromotedOngoing(true)
            // For an Ongoing Activity, used to decide priority on the watch face.
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(activityPendingIntent)
            .addAction(
                sharedR.drawable.ic_open_in_new,
                getString(R.string.launch_activity),
                activityPendingIntent,
            )
            .addAction(
                sharedR.drawable.ic_stop_filled,
                getString(R.string.stop_workout_notification_text),
                servicePendingIntent,
            )

        if (restEndMillis != null) {
            // the system counts the rest down by itself, no need to update every second
            notificationBuilder
                .setWhen(restEndMillis)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else if (totalSets > 0) {
            // status chip: completion percentage, matching the progress bar
            notificationBuilder.setShortCriticalText(
                NumberFormat.getPercentInstance().format(setsDone.toDouble() / totalSets)
            )
        }

        val ongoingActivityStatus = if (restEndMillis != null) {
            val restEndElapsed = SystemClock.elapsedRealtime() +
                (restEndMillis - System.currentTimeMillis())
            Status.Builder()
                .addTemplate("$contentText #rest#")
                .addPart("rest", Status.TimerPart(restEndElapsed))
                .build()
        } else {
            Status.Builder()
                // Sets the text used across various surfaces.
                .addTemplate(contentText)
                .build()
        }

        val ongoingActivity =
            OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, notificationBuilder)
                // Sets the icon that will appear on the watch face in ambient mode.
                // Falls back to Notification's smallIcon if not set. If neither is set,
                // an Exception is thrown.
                .setStaticIcon(R.mipmap.ic_launcher_foreground)
                // Sets the tap/touch event, so users can re-enter your app from the
                // other surfaces.
                .setTouchIntent(activityPendingIntent)
                .setStatus(ongoingActivityStatus)
                .build()

        // Applies any Ongoing Activity updates to the notification builder.
        // This method should always be called right before you build your notification,
        // since an Ongoing Activity doesn't hold references to the context.
        ongoingActivity.apply(applicationContext)

        return notificationBuilder.build()
    }

    // one segment per exercise, completed exercises in green, progress = sets done
    private fun buildProgressStyle(
        state: WorkoutNotificationState,
        setsDone: Int,
        totalSets: Int
    ): NotificationCompat.ProgressStyle {
        if (totalSets == 0)
            return NotificationCompat.ProgressStyle().setProgressIndeterminate(true)
        return NotificationCompat.ProgressStyle()
            .setProgressSegments(
                state.setsPerExercise.mapIndexedNotNull { index, sets ->
                    if (sets <= 0) return@mapIndexedNotNull null
                    val segment = NotificationCompat.ProgressStyle.Segment(sets)
                    if ((state.setsDonePerExercise.getOrNull(index) ?: 0) >= sets)
                        segment.setColor(Color.GREEN)
                    segment
                }
            )
            .setProgress(setsDone)
    }


    /**
     * Class used for the client Binder.  Since this service runs in the same process as its
     * clients, we don't need to deal with IPC.
     */
    inner class LocalBinder : Binder() {
        internal val workoutService: WorkoutService
            get() = this@WorkoutService
    }

    companion object {
        private const val TAG = "WorkoutService"

        private const val PACKAGE_NAME = "agdesigns.elevatefitness"

        private const val EXTRA_CANCEL_WORKOUT_FROM_NOTIFICATION =
            "$PACKAGE_NAME.extra.CANCEL_SUBSCRIPTION_FROM_NOTIFICATION"

        private const val NOTIFICATION_ID = 12345678

        private val UNBIND_DELAY = 3.seconds

        private const val NOTIFICATION_CHANNEL_ID = "workout_channel_01"

        /** Expected linear-accel noise floor (m/s²) on a well-calibrated device. */
        private const val REFERENCE_NOISE_FLOOR = 0.05f
    }
}