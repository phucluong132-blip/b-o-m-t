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
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class MockMovementMode(val baseSpeedMps: Float) {
    STATIONARY(0f),
    WALK(1.4f),
    BIKE(10.0f),
    DRIVE(17.0f);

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
    const val MAX_SAVED = 10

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

    /**
     * Merges a recently used coordinate into the saved favorites/recents list (max 10).
     * If a matching spot already exists (within ~11m), it moves to the front while preserving custom labels.
     */
    fun mergeRecent(
        existing: List<MockLocationPreset>,
        latitude: Double,
        longitude: Double,
        nowMillis: Long = System.currentTimeMillis(),
        maxItems: Int = MAX_SAVED
    ): List<MockLocationPreset> {
        val matchIdx = existing.indexOfFirst {
            abs(it.latitude - latitude) < 0.0001 && abs(it.longitude - longitude) < 0.0001
        }
        val head = if (matchIdx >= 0) {
            existing[matchIdx]
        } else {
            val shortLabel = String.format(Locale.US, "%.4f, %.4f", latitude, longitude)
            MockLocationPreset(
                id = "rec_$nowMillis",
                label = shortLabel,
                latitude = latitude,
                longitude = longitude,
                isBuiltIn = false
            )
        }
        val rest = existing.filterIndexed { index, _ -> index != matchIdx }
        return (listOf(head) + rest).take(maxItems.coerceAtLeast(1))
    }
}

object MockLocationCoordinateParser {
    private val PAIR_REGEX = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*[,;\s]\s*(-?\d+(?:\.\d+)?)\s*$""")
    private val AT_COORDS_REGEX = Regex("""@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
    private val QUERY_COORDS_REGEX = Regex("""[?&](?:q|query|ll|center)=(-?\d+(?:\.\d+)?)(?:,|%2[cC]|\s|\+)+(-?\d+(?:\.\d+)?)""")
    private val PROTO_COORDS_REGEX = Regex("""!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)""")

    fun parsePair(raw: String): Pair<Double, Double>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // 1. Plain "lat, lng" / "lat; lng" / "lat lng"
        PAIR_REGEX.matchEntire(trimmed)?.let { m ->
            return validate(m.groupValues[1], m.groupValues[2])
        }
        // 2. Google Maps query params (?q=lat,lng, ?query=lat,lng, ?ll=lat,lng, ?center=lat,lng)
        QUERY_COORDS_REGEX.find(trimmed)?.let { m ->
            validate(m.groupValues[1], m.groupValues[2])?.let { return it }
        }
        // 3. Google Maps place protobuf coords (!3dlat!4dlng)
        PROTO_COORDS_REGEX.find(trimmed)?.let { m ->
            validate(m.groupValues[1], m.groupValues[2])?.let { return it }
        }
        // 4. Google Maps viewport coords (@lat,lng)
        AT_COORDS_REGEX.find(trimmed)?.let { m ->
            validate(m.groupValues[1], m.groupValues[2])?.let { return it }
        }
        return null
    }

    private fun validate(latRaw: String, lngRaw: String): Pair<Double, Double>? {
        val lat = latRaw.toDoubleOrNull() ?: return null
        val lng = lngRaw.toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return lat to lng
    }
}

data class MockRoutePlan(
    val startLat: Double,
    val startLng: Double,
    val endLat: Double,
    val endLng: Double,
    val loop: Boolean = true
)

data class RouteAdvanceResult(
    val latitude: Double,
    val longitude: Double,
    val traveledMeters: Double,
    val totalMeters: Double,
    val bearingDegrees: Float,
    val speedMetersPerSec: Float,
    val reachedEnd: Boolean,
    val directionReversed: Boolean
)

object MockLocationRouteMath {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val sinLat = sin(dLat / 2.0)
        val sinLng = sin(dLng / 2.0)
        val a = sinLat * sinLat + cos(rLat1) * cos(rLat2) * sinLng * sinLng
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_METERS * c
    }

    fun bearingDegrees(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLng = Math.toRadians(lng2 - lng1)
        val y = sin(dLng) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLng)
        val deg = Math.toDegrees(atan2(y, x))
        return (((deg % 360.0) + 360.0) % 360.0).toFloat()
    }

    fun interpolate(
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double,
        fraction: Double
    ): Pair<Double, Double> {
        val t = fraction.coerceIn(0.0, 1.0)
        val lat = (startLat + (endLat - startLat) * t).coerceIn(-90.0, 90.0)
        var dLng = endLng - startLng
        if (dLng > 180.0) dLng -= 360.0
        if (dLng < -180.0) dLng += 360.0
        var lng = startLng + dLng * t
        while (lng > 180.0) lng -= 360.0
        while (lng < -180.0) lng += 360.0
        return lat to lng
    }

    fun advanceRoute(
        route: MockRoutePlan,
        currentDistanceMeters: Double,
        speedMps: Float,
        intervalSeconds: Int,
        reverseLeg: Boolean = false,
        random: Random = Random.Default
    ): RouteAdvanceResult {
        val fromLat = if (reverseLeg) route.endLat else route.startLat
        val fromLng = if (reverseLeg) route.endLng else route.startLng
        val toLat = if (reverseLeg) route.startLat else route.endLat
        val toLng = if (reverseLeg) route.startLng else route.endLng

        val total = distanceMeters(fromLat, fromLng, toLat, toLng)
        val baseBearing = bearingDegrees(fromLat, fromLng, toLat, toLng)
        if (total < 1.0) {
            return RouteAdvanceResult(
                latitude = toLat,
                longitude = toLng,
                traveledMeters = 0.0,
                totalMeters = total,
                bearingDegrees = baseBearing,
                speedMetersPerSec = 0f,
                reachedEnd = true,
                directionReversed = reverseLeg
            )
        }

        val effectiveBaseSpeed = speedMps.coerceAtLeast(MockMovementMode.WALK.baseSpeedMps)
        val naturalFactor = 0.92f + random.nextFloat() * 0.16f // ±8% natural speed wobble
        val actualSpeed = (effectiveBaseSpeed * naturalFactor).coerceAtLeast(0.5f)
        val step = actualSpeed * intervalSeconds.coerceIn(1, 5).toDouble()
        var nextDist = currentDistanceMeters + step

        var nextReverse = reverseLeg
        var reachedEnd = false
        if (nextDist >= total) {
            if (route.loop) {
                nextDist = 0.0
                nextReverse = !reverseLeg
            } else {
                nextDist = total
                reachedEnd = true
            }
        }

        val activeFromLat = if (nextReverse) route.endLat else route.startLat
        val activeFromLng = if (nextReverse) route.endLng else route.startLng
        val activeToLat = if (nextReverse) route.startLat else route.endLat
        val activeToLng = if (nextReverse) route.startLng else route.endLng
        val frac = (nextDist / total).coerceIn(0.0, 1.0)
        val (lat, lng) = interpolate(activeFromLat, activeFromLng, activeToLat, activeToLng, frac)
        val bearing = bearingDegrees(activeFromLat, activeFromLng, activeToLat, activeToLng)

        return RouteAdvanceResult(
            latitude = lat,
            longitude = lng,
            traveledMeters = nextDist,
            totalMeters = total,
            bearingDegrees = bearing,
            speedMetersPerSec = if (reachedEnd) 0f else actualSpeed,
            reachedEnd = reachedEnd,
            directionReversed = nextReverse
        )
    }

    fun vectorToBearing(eastFraction: Float, northFraction: Float): Float {
        val rad = atan2(eastFraction.toDouble(), northFraction.toDouble())
        val deg = rad * (180.0 / PI)
        return (((deg % 360.0) + 360.0) % 360.0).toFloat()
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
    val isJoystickVisible: Boolean = false,
    val isRouteActive: Boolean = false,
    val routeTraveledMeters: Double = 0.0,
    val routeTotalMeters: Double = 0.0,
    val routeLoop: Boolean = true,
    val needsDeveloperOption: Boolean = false,
    val needsOverlayPermission: Boolean = false,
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

    @Volatile
    private var joystickEastFraction: Float = 0f

    @Volatile
    private var joystickNorthFraction: Float = 0f

    @Volatile
    private var activeRoute: MockRoutePlan? = null

    @Volatile
    private var routeTraveledMeters: Double = 0.0

    @Volatile
    private var routeTotalMeters: Double = 0.0

    @Volatile
    private var routeReverseLeg: Boolean = false

    private var joystickOverlay: MockJoystickOverlay? = null
    private var joystickSteerJob: Job? = null

    private val registeredProviders = CopyOnWriteArraySet<String>()
    private val injectLock = Any()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                persistDesiredState(active = false)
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
                    persistDesiredState(active = true)
                    pushSingleTickImmediate()
                }
                return START_STICKY
            }
            ACTION_UPDATE_OPTIONS -> {
                val modeRaw = intent.getStringExtra(EXTRA_MOVEMENT_MODE)
                if (modeRaw != null) {
                    movementMode = MockMovementMode.fromName(modeRaw)
                }
                targetAccuracyMeters = intent.getFloatExtra(EXTRA_ACCURACY_METERS, targetAccuracyMeters)
                    .coerceIn(MockLocationSampleGenerator.MIN_ACCURACY_METERS, MockLocationSampleGenerator.MAX_ACCURACY_METERS)
                updateIntervalSeconds = normalizeInterval(intent.getIntExtra(EXTRA_INTERVAL_SECONDS, updateIntervalSeconds))
                serviceScope.launch(Dispatchers.Main.immediate) {
                    joystickOverlay?.updateSpeedSelection(movementMode)
                }
                _state.value = _state.value.copy(
                    movementMode = movementMode,
                    accuracyRadiusMeters = targetAccuracyMeters,
                    intervalSeconds = updateIntervalSeconds
                )
                if (_state.value.isRunning) {
                    persistDesiredState(active = true)
                }
                return START_STICKY
            }
            ACTION_SET_JOYSTICK -> {
                val show = intent.getBooleanExtra(EXTRA_SHOW_JOYSTICK, false)
                applyJoystickVisibility(show)
                return START_STICKY
            }
            ACTION_STOP_ROUTE -> {
                activeRoute = null
                routeTraveledMeters = 0.0
                routeTotalMeters = 0.0
                routeReverseLeg = false
                _state.value = _state.value.copy(
                    isRouteActive = false,
                    routeTraveledMeters = 0.0,
                    routeTotalMeters = 0.0
                )
                return START_STICKY
            }
            ACTION_START_ROUTE -> {
                val sLat = intent.getDoubleExtra(EXTRA_START_LAT, targetLatitude)
                val sLng = intent.getDoubleExtra(EXTRA_START_LNG, targetLongitude)
                val eLat = intent.getDoubleExtra(EXTRA_END_LAT, targetLatitude)
                val eLng = intent.getDoubleExtra(EXTRA_END_LNG, targetLongitude)
                val loop = intent.getBooleanExtra(EXTRA_ROUTE_LOOP, true)
                val modeRaw = intent.getStringExtra(EXTRA_MOVEMENT_MODE)
                if (modeRaw != null) {
                    movementMode = MockMovementMode.fromName(modeRaw)
                }
                if (movementMode == MockMovementMode.STATIONARY) {
                    movementMode = MockMovementMode.WALK
                }
                if (sLat in -90.0..90.0 && sLng in -180.0..180.0 && eLat in -90.0..90.0 && eLng in -180.0..180.0) {
                    val plan = MockRoutePlan(sLat, sLng, eLat, eLng, loop)
                    activeRoute = plan
                    routeTraveledMeters = 0.0
                    routeReverseLeg = false
                    routeTotalMeters = MockLocationRouteMath.distanceMeters(sLat, sLng, eLat, eLng)
                    targetLatitude = sLat
                    targetLongitude = sLng
                    currentBearingDegrees = MockLocationRouteMath.bearingDegrees(sLat, sLng, eLat, eLng)
                    _state.value = _state.value.copy(
                        latitude = sLat,
                        longitude = sLng,
                        movementMode = movementMode,
                        isRouteActive = true,
                        routeTraveledMeters = 0.0,
                        routeTotalMeters = routeTotalMeters,
                        routeLoop = loop
                    )
                    if (registeredProviders.isNotEmpty() && _state.value.isRunning) {
                        pushSingleTickImmediate()
                        return START_STICKY
                    }
                    // Otherwise fall through to start the foreground mock location service at start point
                } else {
                    return START_STICKY
                }
            }
        }

        val lat = if (intent?.action == ACTION_START_ROUTE) targetLatitude else (intent?.getDoubleExtra(EXTRA_LATITUDE, targetLatitude) ?: targetLatitude)
        val lng = if (intent?.action == ACTION_START_ROUTE) targetLongitude else (intent?.getDoubleExtra(EXTRA_LONGITUDE, targetLongitude) ?: targetLongitude)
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
        if (intent?.action != ACTION_START_ROUTE) {
            movementMode = MockMovementMode.fromName(intent?.getStringExtra(EXTRA_MOVEMENT_MODE))
        }
        targetAccuracyMeters = (intent?.getFloatExtra(EXTRA_ACCURACY_METERS, targetAccuracyMeters) ?: targetAccuracyMeters)
            .coerceIn(MockLocationSampleGenerator.MIN_ACCURACY_METERS, MockLocationSampleGenerator.MAX_ACCURACY_METERS)
        updateIntervalSeconds = normalizeInterval(intent?.getIntExtra(EXTRA_INTERVAL_SECONDS, updateIntervalSeconds) ?: updateIntervalSeconds)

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
            persistDesiredState(active = false)
            stopMockingAndSelf(preserveErrorState = true)
            return START_NOT_STICKY
        }

        persistDesiredState(active = true)
        acquireWakeLock()
        startUpdateLoop(lm)
        if (intent?.getBooleanExtra(EXTRA_SHOW_JOYSTICK, false) == true) {
            applyJoystickVisibility(true)
        }
        return START_STICKY
    }

    private fun applyJoystickVisibility(show: Boolean) {
        serviceScope.launch(Dispatchers.Main.immediate) {
            if (!show) {
                detachJoystickOverlay()
                _state.value = _state.value.copy(
                    isJoystickVisible = false,
                    needsOverlayPermission = false
                )
                return@launch
            }
            if (!Settings.canDrawOverlays(this@MockLocationService)) {
                detachJoystickOverlay()
                _state.value = _state.value.copy(
                    isJoystickVisible = false,
                    needsOverlayPermission = true
                )
                return@launch
            }
            if (joystickOverlay == null) {
                joystickOverlay = MockJoystickOverlay(
                    context = applicationContext,
                    initialSpeedMode = movementMode,
                    onVectorChanged = { eastFrac, northFrac ->
                        joystickEastFraction = eastFrac
                        joystickNorthFraction = northFrac
                        val mag = hypot(eastFrac, northFrac)
                        if (mag > 0.05f) {
                            startJoystickSteerLoop()
                        } else {
                            joystickSteerJob?.cancel()
                            joystickSteerJob = null
                        }
                    },
                    onSpeedSelected = { mode ->
                        movementMode = mode
                        _state.value = _state.value.copy(movementMode = mode)
                    },
                    onClosed = {
                        joystickSteerJob?.cancel()
                        joystickSteerJob = null
                        joystickEastFraction = 0f
                        joystickNorthFraction = 0f
                        _state.value = _state.value.copy(isJoystickVisible = false)
                    }
                )
            }
            val attached = joystickOverlay?.show() == true
            _state.value = _state.value.copy(
                isJoystickVisible = attached,
                needsOverlayPermission = !attached
            )
        }
    }

    private fun startJoystickSteerLoop() {
        if (joystickSteerJob?.isActive == true) return
        val lm = locationManager ?: return
        joystickSteerJob = serviceScope.launch {
            var tickCounter = 0
            while (isActive) {
                val e = joystickEastFraction
                val n = joystickNorthFraction
                val mag = hypot(e, n)
                if (mag <= 0.05f) break

                val baseSpeed = if (movementMode == MockMovementMode.STATIONARY) {
                    MockMovementMode.WALK.baseSpeedMps
                } else {
                    movementMode.baseSpeedMps
                }
                val dt = 0.25 // 250ms responsive steering tick
                val actualSpeed = baseSpeed * mag.coerceAtMost(1f)
                val distMeters = actualSpeed * dt
                val bearing = MockLocationRouteMath.vectorToBearing(e, n)
                val rad = Math.toRadians(bearing.toDouble())
                val (nextLat, nextLng) = MockLocationSampleGenerator.nudgeCoordinates(
                    latitude = targetLatitude,
                    longitude = targetLongitude,
                    northMeters = distMeters * cos(rad),
                    eastMeters = distMeters * sin(rad)
                )
                targetLatitude = nextLat
                targetLongitude = nextLng
                currentBearingDegrees = bearing

                // Push to OS providers every 500ms while dragging for smooth real-time maps
                tickCounter++
                if (tickCounter % 2 == 0) {
                    injectAllProviders(lm, applyMovementStep = false, speedOverride = actualSpeed)
                } else {
                    _state.value = _state.value.copy(
                        latitude = targetLatitude,
                        longitude = targetLongitude,
                        lastSpeedMetersPerSec = actualSpeed,
                        lastBearingDegrees = bearing
                    )
                }
                delay(250L)
            }
        }
    }

    private fun detachJoystickOverlay() {
        joystickSteerJob?.cancel()
        joystickSteerJob = null
        joystickEastFraction = 0f
        joystickNorthFraction = 0f
        joystickOverlay?.detach()
        joystickOverlay = null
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

    private fun injectAllProviders(
        lm: LocationManager,
        applyMovementStep: Boolean,
        speedOverride: Float? = null
    ): Boolean = synchronized(injectLock) {
        val joystickHeld = hypot(joystickEastFraction, joystickNorthFraction) > 0.05f
        val route = activeRoute
        val step = when {
            speedOverride != null -> MovementStepResult(
                latitude = targetLatitude,
                longitude = targetLongitude,
                speedMetersPerSec = speedOverride,
                bearingDegrees = currentBearingDegrees
            )
            applyMovementStep && joystickHeld -> MovementStepResult(
                latitude = targetLatitude,
                longitude = targetLongitude,
                speedMetersPerSec = movementMode.baseSpeedMps.coerceAtLeast(MockMovementMode.WALK.baseSpeedMps),
                bearingDegrees = currentBearingDegrees
            )
            applyMovementStep && route != null -> {
                val res = MockLocationRouteMath.advanceRoute(
                    route = route,
                    currentDistanceMeters = routeTraveledMeters,
                    speedMps = movementMode.baseSpeedMps,
                    intervalSeconds = updateIntervalSeconds,
                    reverseLeg = routeReverseLeg
                )
                targetLatitude = res.latitude
                targetLongitude = res.longitude
                routeTraveledMeters = res.traveledMeters
                routeTotalMeters = res.totalMeters
                routeReverseLeg = res.directionReversed
                currentBearingDegrees = res.bearingDegrees
                if (res.reachedEnd) {
                    activeRoute = null
                }
                MovementStepResult(
                    latitude = res.latitude,
                    longitude = res.longitude,
                    speedMetersPerSec = res.speedMetersPerSec,
                    bearingDegrees = res.bearingDegrees
                )
            }
            applyMovementStep -> {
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
            }
            else -> MovementStepResult(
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
                return@synchronized false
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
            isRouteActive = activeRoute != null,
            routeTraveledMeters = routeTraveledMeters,
            routeTotalMeters = routeTotalMeters,
            routeLoop = activeRoute?.loop ?: prev.routeLoop,
            needsDeveloperOption = false,
            errorMessage = null
        )
        return@synchronized true
    }

    private fun startUpdateLoop(lm: LocationManager) {
        updateJob?.cancel()
        updateJob = serviceScope.launch {
            _state.value = _state.value.copy(
                isRunning = true,
                latitude = targetLatitude,
                longitude = targetLongitude,
                movementMode = movementMode,
                accuracyRadiusMeters = targetAccuracyMeters,
                intervalSeconds = updateIntervalSeconds,
                lastUpdateMillis = System.currentTimeMillis(),
                tickCount = 0L,
                isRouteActive = activeRoute != null,
                routeTraveledMeters = routeTraveledMeters,
                routeTotalMeters = routeTotalMeters,
                routeLoop = activeRoute?.loop ?: _state.value.routeLoop,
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
        joystickSteerJob?.cancel()
        joystickSteerJob = null
        joystickEastFraction = 0f
        joystickNorthFraction = 0f
        activeRoute = null
        routeTraveledMeters = 0.0
        routeTotalMeters = 0.0
        routeReverseLeg = false
        serviceScope.launch(Dispatchers.Main.immediate) { detachJoystickOverlay() }
        tearDownTestProviders(locationManager)
        releaseWakeLock()
        _state.value = if (!preserveErrorState) {
            _state.value.copy(
                isRunning = false,
                isJoystickVisible = false,
                isRouteActive = false,
                routeTraveledMeters = 0.0,
                routeTotalMeters = 0.0,
                needsDeveloperOption = false,
                errorMessage = null
            )
        } else {
            _state.value.copy(
                isRunning = false,
                isJoystickVisible = false,
                isRouteActive = false
            )
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun persistDesiredState(active: Boolean) {
        val app = application as? AegisApplication ?: return
        val lat = targetLatitude
        val lng = targetLongitude
        val mode = movementMode.name
        val acc = targetAccuracyMeters
        val interval = updateIntervalSeconds
        serviceScope.launch(Dispatchers.IO) {
            runCatching {
                app.preferencesRepository.setMockLocationRuntimeDesired(
                    active = active,
                    latitude = lat,
                    longitude = lng,
                    movementMode = mode,
                    accuracyMeters = acc,
                    intervalSeconds = interval
                )
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (_state.value.isRunning) {
            com.example.vpn.VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1200L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        val wasRunning = _state.value.isRunning
        updateJob?.cancel()
        updateJob = null
        detachJoystickOverlay()
        tearDownTestProviders(locationManager)
        releaseWakeLock()
        if (_state.value.isRunning || _state.value.isJoystickVisible || _state.value.isRouteActive) {
            _state.value = _state.value.copy(
                isRunning = false,
                isJoystickVisible = false,
                isRouteActive = false
            )
        }
        serviceScope.cancel()
        if (wasRunning) {
            com.example.vpn.VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1500L)
        }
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
        const val ACTION_SET_JOYSTICK = "com.example.location.ACTION_MOCK_SET_JOYSTICK"
        const val ACTION_START_ROUTE = "com.example.location.ACTION_MOCK_START_ROUTE"
        const val ACTION_STOP_ROUTE = "com.example.location.ACTION_MOCK_STOP_ROUTE"

        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        const val EXTRA_MOVEMENT_MODE = "extra_movement_mode"
        const val EXTRA_ACCURACY_METERS = "extra_accuracy_meters"
        const val EXTRA_INTERVAL_SECONDS = "extra_interval_seconds"
        const val EXTRA_SHOW_JOYSTICK = "extra_show_joystick"
        const val EXTRA_START_LAT = "extra_start_lat"
        const val EXTRA_START_LNG = "extra_start_lng"
        const val EXTRA_END_LAT = "extra_end_lat"
        const val EXTRA_END_LNG = "extra_end_lng"
        const val EXTRA_ROUTE_LOOP = "extra_route_loop"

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
            intervalSeconds: Int = 1,
            showJoystick: Boolean = false
        ) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, MockLocationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LATITUDE, latitude)
                putExtra(EXTRA_LONGITUDE, longitude)
                putExtra(EXTRA_MOVEMENT_MODE, movementMode.name)
                putExtra(EXTRA_ACCURACY_METERS, accuracyMeters)
                putExtra(EXTRA_INTERVAL_SECONDS, normalizeInterval(intervalSeconds))
                putExtra(EXTRA_SHOW_JOYSTICK, showJoystick)
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to start MockLocationService", err)
                _state.value = _state.value.copy(isRunning = false, errorMessage = err.message)
            }
        }

        fun setJoystickVisible(context: Context, visible: Boolean) {
            if (visible && !Settings.canDrawOverlays(context)) {
                _state.value = _state.value.copy(
                    isJoystickVisible = false,
                    needsOverlayPermission = true
                )
                return
            }
            if (!_state.value.isRunning) {
                _state.value = _state.value.copy(
                    isJoystickVisible = false,
                    needsOverlayPermission = false
                )
                return
            }
            val appCtx = context.applicationContext
            runCatching {
                appCtx.startService(
                    Intent(appCtx, MockLocationService::class.java).apply {
                        action = ACTION_SET_JOYSTICK
                        putExtra(EXTRA_SHOW_JOYSTICK, visible)
                    }
                )
            }
        }

        fun startRoute(
            context: Context,
            plan: MockRoutePlan,
            movementMode: MockMovementMode,
            accuracyMeters: Float,
            intervalSeconds: Int
        ) {
            val appCtx = context.applicationContext
            val effectiveMode = if (movementMode == MockMovementMode.STATIONARY) {
                MockMovementMode.WALK
            } else {
                movementMode
            }
            val intent = Intent(appCtx, MockLocationService::class.java).apply {
                action = ACTION_START_ROUTE
                putExtra(EXTRA_START_LAT, plan.startLat)
                putExtra(EXTRA_START_LNG, plan.startLng)
                putExtra(EXTRA_END_LAT, plan.endLat)
                putExtra(EXTRA_END_LNG, plan.endLng)
                putExtra(EXTRA_ROUTE_LOOP, plan.loop)
                putExtra(EXTRA_MOVEMENT_MODE, effectiveMode.name)
                putExtra(EXTRA_ACCURACY_METERS, accuracyMeters)
                putExtra(EXTRA_INTERVAL_SECONDS, normalizeInterval(intervalSeconds))
            }
            runCatching {
                if (_state.value.isRunning) {
                    appCtx.startService(intent)
                } else {
                    ContextCompat.startForegroundService(appCtx, intent)
                }
            }.onFailure { err ->
                Log.w(TAG, "Unable to start route simulation", err)
                _state.value = _state.value.copy(errorMessage = err.message)
            }
        }

        fun stopRoute(context: Context) {
            if (!_state.value.isRunning) return
            val appCtx = context.applicationContext
            runCatching {
                appCtx.startService(
                    Intent(appCtx, MockLocationService::class.java).apply {
                        action = ACTION_STOP_ROUTE
                    }
                )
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

        fun buildOverlayPermissionIntent(context: Context): Intent {
            return Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
