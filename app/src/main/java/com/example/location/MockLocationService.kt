package com.example.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AegisApplication
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.AppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class MockMovementMode(val baseSpeedMps: Float) {
    STATIONARY(0f),
    WALK(1.4f),
    DRIVE(8.5f);

    companion object {
        fun fromName(raw: String?): MockMovementMode =
            entries.firstOrNull { it.name == raw } ?: STATIONARY
    }
}

data class MockLocationPreset(
    val id: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val isBuiltIn: Boolean = false
)

object MockLocationPresets {
    val builtIn: List<MockLocationPreset> = listOf(
        MockLocationPreset("hanoi", "Hà Nội", 21.028511, 105.854444, isBuiltIn = true),
        MockLocationPreset("hcm", "TP.HCM", 10.776889, 106.700806, isBuiltIn = true),
        MockLocationPreset("danang", "Đà Nẵng", 16.054407, 108.202167, isBuiltIn = true),
        MockLocationPreset("singapore", "Singapore", 1.352083, 103.819836, isBuiltIn = true),
        MockLocationPreset("tokyo", "Tokyo", 35.676192, 139.650311, isBuiltIn = true),
        MockLocationPreset("seoul", "Seoul", 37.566535, 126.977969, isBuiltIn = true),
        MockLocationPreset("bangkok", "Bangkok", 13.756331, 100.501765, isBuiltIn = true),
        MockLocationPreset("london", "London", 51.507351, -0.127758, isBuiltIn = true)
    )
}

object MockLocationCoordinateParser {
    private val PAIR_REGEX = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*[,;\s]\s*(-?\d+(?:\.\d+)?)\s*$""")

    fun parsePair(raw: String): Pair<Double, Double>? {
        val match = PAIR_REGEX.matchEntire(raw.trim()) ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lng = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return lat to lng
    }
}

data class MockLocationState(
    val isRunning: Boolean = false,
    val latitude: Double = 21.028511,
    val longitude: Double = 105.854444,
    val movementMode: MockMovementMode = MockMovementMode.STATIONARY,
    val accuracyRadiusMeters: Float = 5.0f,
    val intervalSeconds: Int = 1,
    val lastAccuracyMeters: Float = 0f,
    val lastSpeedMetersPerSec: Float = 0f,
    val lastBearingDegrees: Float = 0f,
    val lastUpdateMillis: Long = 0L,
    val tickCount: Long = 0L,
    val needsDeveloperOption: Boolean = false,
    val errorMessage: String? = null
)

data class MockLocationSample(
    val provider: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val altitudeMeters: Double,
    val speedMetersPerSec: Float,
    val bearingDegrees: Float,
    val timeMillis: Long,
    val elapsedRealtimeNanos: Long
)

data class MovementStepResult(
    val latitude: Double,
    val longitude: Double,
    val speedMetersPerSec: Float,
    val bearingDegrees: Float
)

object MockLocationSampleGenerator {
    private const val METERS_PER_DEG_LAT = 111_320.0
    const val MIN_ACCURACY_METERS = 3.0f
    const val MAX_ACCURACY_METERS = 25.0f

    fun nudgeCoordinates(
        latitude: Double,
        longitude: Double,
        northMeters: Double,
        eastMeters: Double
    ): Pair<Double, Double> {
        val latCos = safeCos(latitude)
        val newLat = (latitude + northMeters / METERS_PER_DEG_LAT).coerceIn(-90.0, 90.0)
        val newLng = wrapLongitude(longitude + eastMeters / (METERS_PER_DEG_LAT * latCos))
        return newLat to newLng
    }

    fun stepMovement(
        latitude: Double,
        longitude: Double,
        mode: MockMovementMode,
        intervalSeconds: Int,
        previousBearingDegrees: Float,
        random: Random = Random.Default
    ): MovementStepResult {
        if (mode == MockMovementMode.STATIONARY) {
            return MovementStepResult(
                latitude = latitude,
                longitude = longitude,
                speedMetersPerSec = random.nextFloat() * 0.25f,
                bearingDegrees = previousBearingDegrees
            )
        }
        val dt = intervalSeconds.coerceIn(1, 5).toDouble()
        val jitterTurn = (random.nextFloat() - 0.5f) * if (mode == MockMovementMode.WALK) 28f else 18f
        val bearing = ((previousBearingDegrees + jitterTurn) % 360f + 360f) % 360f
        val speedFactor = 0.85f + random.nextFloat() * 0.30f
        val speedMps = (mode.baseSpeedMps * speedFactor).coerceAtLeast(0.4f)
        val distanceMeters = speedMps * dt
        val rad = Math.toRadians(bearing.toDouble())
        val northMeters = distanceMeters * cos(rad)
        val eastMeters = distanceMeters * sin(rad)
        val (nextLat, nextLng) = nudgeCoordinates(latitude, longitude, northMeters, eastMeters)
        return MovementStepResult(
            latitude = nextLat,
            longitude = nextLng,
            speedMetersPerSec = speedMps,
            bearingDegrees = bearing
        )
    }

    fun buildSample(
        provider: String,
        baseLatitude: Double,
        baseLongitude: Double,
        timeMillis: Long,
        elapsedRealtimeNanos: Long,
        random: Random = Random.Default,
        baseAltitudeMeters: Double = 12.0,
        targetAccuracyMeters: Float = 5.0f,
        speedOverrideMps: Float? = null,
        bearingOverrideDeg: Float? = null
    ): MockLocationSample {
        // Gentle ±1.0m to ±2.0m natural jitter independent of any network source
        val latOffsetMeters = signedJitterMeters(random)
        val lngOffsetMeters = signedJitterMeters(random)
        val (jitteredLat, jitteredLng) = nudgeCoordinates(
            baseLatitude,
            baseLongitude,
            northMeters = latOffsetMeters,
            eastMeters = lngOffsetMeters
        )
        val clampedTarget = targetAccuracyMeters.coerceIn(MIN_ACCURACY_METERS, MAX_ACCURACY_METERS)
        val accLow = (clampedTarget - 1.5f).coerceAtLeast(MIN_ACCURACY_METERS)
        val accHigh = (clampedTarget + 1.5f).coerceAtMost(MAX_ACCURACY_METERS)
        val accuracy = accLow + random.nextFloat() * (accHigh - accLow).coerceAtLeast(0.1f)
        val altitude = baseAltitudeMeters + (random.nextDouble() - 0.5) * 1.4
        val speed = speedOverrideMps ?: (random.nextFloat() * 0.35f)
        val bearing = bearingOverrideDeg ?: (random.nextFloat() * 360.0f)

        return MockLocationSample(
            provider = provider,
            latitude = jitteredLat,
            longitude = jitteredLng,
            accuracyMeters = accuracy,
            altitudeMeters = altitude,
            speedMetersPerSec = speed,
            bearingDegrees = bearing,
            timeMillis = timeMillis,
            elapsedRealtimeNanos = elapsedRealtimeNanos
        )
    }

    private fun safeCos(latitude: Double): Double {
        val c = cos(Math.toRadians(latitude))
        return if (abs(c) < 0.01) 0.01 else c
    }

    private fun wrapLongitude(lng: Double): Double {
        var x = lng
        while (x > 180.0) x -= 360.0
        while (x < -180.0) x += 360.0
        return x
    }

    private fun signedJitterMeters(random: Random): Double {
        val magnitude = 1.0 + random.nextDouble() // 1.0..2.0m
        return if (random.nextBoolean()) magnitude else -magnitude
    }
}

/**
 * Offline-resilient foreground mock location service using Android's standard
 * non-root TestProvider API (requires user selection in Developer Options).
 *
 * Updates BOTH [LocationManager.GPS_PROVIDER] and [LocationManager.NETWORK_PROVIDER]
 * on a monotonic loop (1s / 2s / 5s) with natural jitter, configurable accuracy,
 * stationary/walk/drive movement modes, and live directional nudging without dropping
 * the mock provider.
 *
 * NOTE: On non-root Android, the OS-level isMock()/isFromMockProvider() flag cannot
 * be hidden from apps performing deep system verification.
 */
class MockLocationService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Recovered MockLocationService error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
    private var locationManager: LocationManager? = null
    private var updateJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var targetLatitude: Double = 21.028511

    @Volatile
    private var targetLongitude: Double = 105.854444

    @Volatile
    private var movementMode: MockMovementMode = MockMovementMode.STATIONARY

    @Volatile
    private var targetAccuracyMeters: Float = 5.0f

    @Volatile
    private var updateIntervalSeconds: Int = 1

    @Volatile
    private var currentBearingDegrees: Float = 45.0f

    private val registeredProviders = linkedSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMockingAndSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_TARGET -> {
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, targetLatitude)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, targetLongitude)
                if (lat in -90.0..90.0 && lng in -180.0..180.0) {
                    targetLatitude = lat
                    targetLongitude = lng
                    _state.value = _state.value.copy(latitude = lat, longitude = lng)
                    pushSingleTickImmediate()
                }
                return START_STICKY
            }
            ACTION_UPDATE_OPTIONS -> {
                val modeRaw = intent.getStringExtra(EXTRA_MOVEMENT_MODE)
                movementMode = MockMovementMode.fromName(modeRaw)
                targetAccuracyMeters = intent.getFloatExtra(EXTRA_ACCURACY_METERS, targetAccuracyMeters)
                    .coerceIn(MockLocationSampleGenerator.MIN_ACCURACY_METERS, MockLocationSampleGenerator.MAX_ACCURACY_METERS)
                updateIntervalSeconds = normalizeInterval(intent.getIntExtra(EXTRA_INTERVAL_SECONDS, updateIntervalSeconds))
                _state.value = _state.value.copy(
                    movementMode = movementMode,
                    accuracyRadiusMeters = targetAccuracyMeters,
                    intervalSeconds = updateIntervalSeconds
                )
                return START_STICKY
            }
        }

        val lat = intent?.getDoubleExtra(EXTRA_LATITUDE, targetLatitude) ?: targetLatitude
        val lng = intent?.getDoubleExtra(EXTRA_LONGITUDE, targetLongitude) ?: targetLongitude
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            _state.value = _state.value.copy(
                isRunning = false,
                errorMessage = "Invalid coordinates"
            )
            stopSelf()
            return START_NOT_STICKY
        }

        targetLatitude = lat
        targetLongitude = lng
        movementMode = MockMovementMode.fromName(intent?.getStringExtra(EXTRA_MOVEMENT_MODE))
        targetAccuracyMeters = (intent?.getFloatExtra(EXTRA_ACCURACY_METERS, 5.0f) ?: 5.0f)
            .coerceIn(MockLocationSampleGenerator.MIN_ACCURACY_METERS, MockLocationSampleGenerator.MAX_ACCURACY_METERS)
        updateIntervalSeconds = normalizeInterval(intent?.getIntExtra(EXTRA_INTERVAL_SECONDS, 1) ?: 1)

        if (!startForegroundSafe()) {
            _state.value = _state.value.copy(
                isRunning = false,
                errorMessage = "Unable to start location foreground service"
            )
            stopSelf()
            return START_NOT_STICKY
        }

        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val lm = locationManager
        if (lm == null) {
            _state.value = _state.value.copy(
                isRunning = false,
                errorMessage = "LocationManager unavailable"
            )
            stopMockingAndSelf()
            return START_NOT_STICKY
        }

        if (!setupTestProviders(lm)) {
            stopMockingAndSelf(preserveErrorState = true)
            return START_NOT_STICKY
        }

        acquireWakeLock()
        startUpdateLoop(lm)
        return START_STICKY
    }

    private fun setupTestProviders(lm: LocationManager): Boolean {
        tearDownTestProviders(lm)
        val targets = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        for (provider in targets) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val props = ProviderProperties.Builder()
                        .setHasAltitudeSupport(true)
                        .setHasSpeedSupport(true)
                        .setHasBearingSupport(true)
                        .setHasNetworkRequirement(false)
                        .setHasSatelliteRequirement(provider == LocationManager.GPS_PROVIDER)
                        .setHasCellRequirement(false)
                        .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                        .setAccuracy(ProviderProperties.ACCURACY_FINE)
                        .build()
                    lm.addTestProvider(provider, props)
                } else {
                    @Suppress("DEPRECATION")
                    lm.addTestProvider(
                        provider,
                        false,
                        provider == LocationManager.GPS_PROVIDER,
                        false,
                        false,
                        true,
                        true,
                        true,
                        Criteria.POWER_LOW,
                        Criteria.ACCURACY_FINE
                    )
                }
                lm.setTestProviderEnabled(provider, true)
                registeredProviders.add(provider)
            } catch (se: SecurityException) {
                Log.w(TAG, "Mock location app not selected in Developer Options", se)
                _state.value = MockLocationState(
                    isRunning = false,
                    latitude = targetLatitude,
                    longitude = targetLongitude,
                    movementMode = movementMode,
                    accuracyRadiusMeters = targetAccuracyMeters,
                    intervalSeconds = updateIntervalSeconds,
                    needsDeveloperOption = true,
                    errorMessage = se.message ?: "Select Velo VPN in Developer Options -> Mock location app"
                )
                return false
            } catch (iae: IllegalArgumentException) {
                Log.w(TAG, "Unable to register test provider $provider: ${iae.message}")
            } catch (t: Throwable) {
                Log.w(TAG, "Unexpected error registering test provider $provider", t)
            }
        }
        return registeredProviders.isNotEmpty()
    }

    private fun pushSingleTickImmediate() {
        val lm = locationManager ?: return
        if (registeredProviders.isEmpty()) return
        serviceScope.launch {
            injectAllProviders(lm, applyMovementStep = false)
        }
    }

    private fun injectAllProviders(lm: LocationManager, applyMovementStep: Boolean): Boolean {
        val step = if (applyMovementStep) {
            MockLocationSampleGenerator.stepMovement(
                latitude = targetLatitude,
                longitude = targetLongitude,
                mode = movementMode,
                intervalSeconds = updateIntervalSeconds,
                previousBearingDegrees = currentBearingDegrees
            ).also {
                targetLatitude = it.latitude
                targetLongitude = it.longitude
                currentBearingDegrees = it.bearingDegrees
            }
        } else {
            MovementStepResult(
                latitude = targetLatitude,
                longitude = targetLongitude,
                speedMetersPerSec = movementMode.baseSpeedMps,
                bearingDegrees = currentBearingDegrees
            )
        }

        val nowMs = System.currentTimeMillis()
        val elapsedNanos = SystemClock.elapsedRealtimeNanos()
        var lastAcc = targetAccuracyMeters
        for (provider in registeredProviders.toList()) {
            val sample = MockLocationSampleGenerator.buildSample(
                provider = provider,
                baseLatitude = step.latitude,
                baseLongitude = step.longitude,
                timeMillis = nowMs,
                elapsedRealtimeNanos = elapsedNanos,
                targetAccuracyMeters = targetAccuracyMeters,
                speedOverrideMps = step.speedMetersPerSec,
                bearingOverrideDeg = step.bearingDegrees
            )
            lastAcc = sample.accuracyMeters
            try {
                lm.setTestProviderLocation(provider, toAndroidLocation(sample))
            } catch (se: SecurityException) {
                _state.value = _state.value.copy(
                    isRunning = false,
                    needsDeveloperOption = true,
                    errorMessage = se.message
                )
                return false
            } catch (t: Throwable) {
                Log.d(TAG, "Skipping tick for $provider: ${t.message}")
            }
        }
        val prev = _state.value
        _state.value = prev.copy(
            isRunning = true,
            latitude = targetLatitude,
            longitude = targetLongitude,
            movementMode = movementMode,
            accuracyRadiusMeters = targetAccuracyMeters,
            intervalSeconds = updateIntervalSeconds,
            lastAccuracyMeters = lastAcc,
            lastSpeedMetersPerSec = step.speedMetersPerSec,
            lastBearingDegrees = step.bearingDegrees,
            lastUpdateMillis = nowMs,
            tickCount = prev.tickCount + 1L,
            needsDeveloperOption = false,
            errorMessage = null
        )
        return true
    }

    private fun startUpdateLoop(lm: LocationManager) {
        updateJob?.cancel()
        updateJob = serviceScope.launch {
            _state.value = MockLocationState(
                isRunning = true,
                latitude = targetLatitude,
                longitude = targetLongitude,
                movementMode = movementMode,
                accuracyRadiusMeters = targetAccuracyMeters,
                intervalSeconds = updateIntervalSeconds,
                lastUpdateMillis = System.currentTimeMillis(),
                tickCount = 0L,
                needsDeveloperOption = false,
                errorMessage = null
            )
            var firstTick = true
            while (isActive) {
                val ok = injectAllProviders(lm, applyMovementStep = !firstTick)
                firstTick = false
                if (!ok) {
                    stopMockingAndSelf(preserveErrorState = true)
                    break
                }
                delay(updateIntervalSeconds * 1000L)
            }
        }
    }

    private fun toAndroidLocation(sample: MockLocationSample): Location {
        return Location(sample.provider).apply {
            latitude = sample.latitude
            longitude = sample.longitude
            accuracy = sample.accuracyMeters
            altitude = sample.altitudeMeters
            speed = sample.speedMetersPerSec
            bearing = sample.bearingDegrees
            time = sample.timeMillis
            elapsedRealtimeNanos = sample.elapsedRealtimeNanos
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                verticalAccuracyMeters = 2.0f
                speedAccuracyMetersPerSecond = 0.2f
                bearingAccuracyDegrees = 5.0f
            }
        }
    }

    private fun tearDownTestProviders(lm: LocationManager?) {
        if (lm == null) {
            registeredProviders.clear()
            return
        }
        for (provider in registeredProviders.toList()) {
            runCatching { lm.setTestProviderEnabled(provider, false) }
            runCatching { lm.removeTestProvider(provider) }
        }
        registeredProviders.clear()
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VeloVPN:OfflineMockLocation").apply {
                setReferenceCounted(false)
                acquire(MAX_WAKELOCK_MS)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    private fun startForegroundSafe(): Boolean {
        return runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            val isVi = (application as? AegisApplication)?.currentLanguageSnapshot() == AppLanguage.VI
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    if (isVi) "Vị trí giả lập ngoại tuyến" else "Offline Mock Location",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { setShowBadge(false) }
                nm.createNotificationChannel(ch)
            }
            val openAppIntent = PendingIntent.getActivity(
                this,
                81,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val stopIntent = PendingIntent.getService(
                this,
                82,
                Intent(this, MockLocationService::class.java).apply { action = ACTION_STOP },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val coordsText = String.format(Locale.US, "%.5f, %.5f", targetLatitude, targetLongitude)
            val title = if (isVi) "Fake GPS ngoại tuyến đang chạy" else "Offline Mock Location Active"
            val stopLabel = if (isVi) "Dừng" else "Stop"

            val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(title)
                .setContentText(coordsText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openAppIntent)
                .addAction(0, stopLabel, stopIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrElse { err ->
            Log.w(TAG, "Unable to start MockLocationService foreground notification", err)
            false
        }
    }

    private fun stopMockingAndSelf(preserveErrorState: Boolean = false) {
        updateJob?.cancel()
        updateJob = null
        tearDownTestProviders(locationManager)
        releaseWakeLock()
        _state.value = if (!preserveErrorState) {
            _state.value.copy(isRunning = false, needsDeveloperOption = false, errorMessage = null)
        } else {
            _state.value.copy(isRunning = false)
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        updateJob?.cancel()
        updateJob = null
        tearDownTestProviders(locationManager)
        releaseWakeLock()
        if (_state.value.isRunning) {
            _state.value = _state.value.copy(isRunning = false)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MockLocationService"
        private const val CHANNEL_ID = "velo_mock_location_channel"
        private const val NOTIFICATION_ID = 1025
        private const val MAX_WAKELOCK_MS = 4 * 60 * 60 * 1000L

        const val ACTION_START = "com.example.location.ACTION_MOCK_START"
        const val ACTION_STOP = "com.example.location.ACTION_MOCK_STOP"
        const val ACTION_UPDATE_TARGET = "com.example.location.ACTION_MOCK_UPDATE_TARGET"
        const val ACTION_UPDATE_OPTIONS = "com.example.location.ACTION_MOCK_UPDATE_OPTIONS"
        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        const val EXTRA_MOVEMENT_MODE = "extra_movement_mode"
        const val EXTRA_ACCURACY_METERS = "extra_accuracy_meters"
        const val EXTRA_INTERVAL_SECONDS = "extra_interval_seconds"

        private val _state = MutableStateFlow(MockLocationState())
        val state: StateFlow<MockLocationState> = _state.asStateFlow()

        private fun normalizeInterval(seconds: Int): Int =
            if (seconds in listOf(1, 2, 5)) seconds else 1

        fun start(
            context: Context,
            latitude: Double,
            longitude: Double,
            movementMode: MockMovementMode = MockMovementMode.STATIONARY,
            accuracyMeters: Float = 5.0f,
            intervalSeconds: Int = 1
        ) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, MockLocationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LATITUDE, latitude)
                putExtra(EXTRA_LONGITUDE, longitude)
                putExtra(EXTRA_MOVEMENT_MODE, movementMode.name)
                putExtra(EXTRA_ACCURACY_METERS, accuracyMeters)
                putExtra(EXTRA_INTERVAL_SECONDS, normalizeInterval(intervalSeconds))
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to start MockLocationService", err)
                _state.value = _state.value.copy(isRunning = false, errorMessage = err.message)
            }
        }

        fun updateTarget(context: Context, latitude: Double, longitude: Double) {
            if (!_state.value.isRunning) return
            val appCtx = context.applicationContext
            runCatching {
                appCtx.startService(
                    Intent(appCtx, MockLocationService::class.java).apply {
                        action = ACTION_UPDATE_TARGET
                        putExtra(EXTRA_LATITUDE, latitude)
                        putExtra(EXTRA_LONGITUDE, longitude)
                    }
                )
            }
        }

        fun updateOptions(
            context: Context,
            movementMode: MockMovementMode,
            accuracyMeters: Float,
            intervalSeconds: Int
        ) {
            if (!_state.value.isRunning) return
            val appCtx = context.applicationContext
            runCatching {
                appCtx.startService(
                    Intent(appCtx, MockLocationService::class.java).apply {
                        action = ACTION_UPDATE_OPTIONS
                        putExtra(EXTRA_MOVEMENT_MODE, movementMode.name)
                        putExtra(EXTRA_ACCURACY_METERS, accuracyMeters)
                        putExtra(EXTRA_INTERVAL_SECONDS, normalizeInterval(intervalSeconds))
                    }
                )
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                appCtx.startService(
                    Intent(appCtx, MockLocationService::class.java).apply {
                        action = ACTION_STOP
                    }
                )
            }
        }

        fun buildDeveloperOptionsIntent(): Intent {
            return Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
