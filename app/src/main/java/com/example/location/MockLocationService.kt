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
import com.example.data.preferences.MockLocationMode
import com.example.data.preferences.UserPreferencesRepository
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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class MockLocationPreset(
    val id: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val isBuiltIn: Boolean = false,
    val note: String = "",
    val isDefault: Boolean = false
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

    fun setDefaultPreset(
        existing: List<MockLocationPreset>,
        targetId: String?
    ): List<MockLocationPreset> {
        if (targetId.isNullOrBlank()) {
            return existing.map { it.copy(isDefault = false) }
        }
        return existing.map { it.copy(isDefault = it.id == targetId) }
    }

    fun findDefault(existing: List<MockLocationPreset>): MockLocationPreset? =
        existing.firstOrNull { it.isDefault }
}

/**
 * Pure offline math helpers for AUTO_RANDOM and AUTO_SAVED_LIST jumping.
 */
object MockLocationJumpPlanner {
    private const val METERS_PER_DEGREE_LAT = 111_320.0

    fun computeRandomPoint(
        baseLat: Double,
        baseLng: Double,
        radiusMeters: Int,
        random: Random = Random.Default
    ): Pair<Double, Double> {
        val safeRadius = radiusMeters.coerceAtLeast(10).toDouble()
        val distanceMeters = safeRadius * sqrt(random.nextDouble())
        val angleRad = random.nextDouble() * 2.0 * PI

        val deltaLat = (distanceMeters * cos(angleRad)) / METERS_PER_DEGREE_LAT
        val cosLat = cos(Math.toRadians(baseLat)).let { if (abs(it) < 0.01) 0.01 else it }
        val deltaLng = (distanceMeters * sin(angleRad)) / (METERS_PER_DEGREE_LAT * cosLat)

        val nextLat = (baseLat + deltaLat).coerceIn(-89.9, 89.9)
        var nextLng = baseLng + deltaLng
        while (nextLng > 180.0) nextLng -= 360.0
        while (nextLng < -180.0) nextLng += 360.0
        return nextLat to nextLng
    }

    fun pickNextSavedIndex(
        currentIndex: Int,
        listSize: Int,
        shuffle: Boolean,
        random: Random = Random.Default
    ): Int {
        if (listSize <= 1) return 0
        if (!shuffle) {
            return (currentIndex + 1).mod(listSize)
        }
        var next = random.nextInt(listSize)
        if (next == currentIndex) {
            next = (next + 1).mod(listSize)
        }
        return next
    }
}

object MockLocationCoordinateParser {
    private val PAIR_REGEX = Regex("""^\s*([+-]?\d+(?:\.\d+)?)\s*[,;\s]+\s*([+-]?\d+(?:\.\d+)?)\s*$""")
    private val AT_COORDS_REGEX = Regex("""@\s*([+-]?\d+(?:\.\d+)?)\s*,\s*([+-]?\d+(?:\.\d+)?)""")
    private val QUERY_COORDS_REGEX = Regex("""[?&](?:q|query|ll|center)=\s*([+-]?\d+(?:\.\d+)?)(?:,|%2[cC]|\s|\+)+([+-]?\d+(?:\.\d+)?)""")
    private val PROTO_COORDS_REGEX = Regex("""(?:!|%21)3d\s*([+-]?\d+(?:\.\d+)?)\s*(?:!|%21)4d\s*([+-]?\d+(?:\.\d+)?)""")

    fun parsePair(raw: String): Pair<Double, Double>? {
        val trimmed = raw
            .replace('\u2212', '-')
            .replace('\u2013', '-')
            .replace('\u00A0', ' ')
            .trim()
        if (trimmed.isEmpty()) return null

        PAIR_REGEX.matchEntire(trimmed)?.let { m ->
            return validate(m.groupValues[1], m.groupValues[2])
        }
        QUERY_COORDS_REGEX.find(trimmed)?.let { m ->
            validate(m.groupValues[1], m.groupValues[2])?.let { return it }
        }
        PROTO_COORDS_REGEX.find(trimmed)?.let { m ->
            validate(m.groupValues[1], m.groupValues[2])?.let { return it }
        }
        AT_COORDS_REGEX.find(trimmed)?.let { m ->
            validate(m.groupValues[1], m.groupValues[2])?.let { return it }
        }
        return null
    }

    private fun validate(latRaw: String, lngRaw: String): Pair<Double, Double>? {
        val lat = latRaw.toDoubleOrNull() ?: return null
        val lng = lngRaw.toDoubleOrNull() ?: return null
        if (!lat.isFinite() || !lng.isFinite()) return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return lat to lng
    }
}

data class MockLocationState(
    val isRunning: Boolean = false,
    val latitude: Double = 21.028511,
    val longitude: Double = 105.854444,
    val accuracyMeters: Float = MockLocationService.FIXED_ACCURACY_METERS,
    val lastUpdateMillis: Long = 0L,
    val tickCount: Long = 0L,
    val activeProvidersLabel: String = "",
    val gpsInjected: Boolean = false,
    val networkInjected: Boolean = false,
    val fusedInjected: Boolean = false,
    val allProvidersInjected: Boolean = false,
    val needsDeveloperOption: Boolean = false,
    val mode: MockLocationMode = MockLocationMode.STATIC,
    val isPaused: Boolean = false,
    val nextJumpCountdownSeconds: Int = 0,
    val jumpIntervalSeconds: Int = 30,
    val jumpRadiusMeters: Int = 2000,
    val savedListTooShort: Boolean = false,
    val autoOffRemainingSeconds: Int = 0,
    val errorMessage: String? = null
)

/**
 * Lightweight, 3-mode offline foreground mock location service using Android's
 * standard non-root TestProvider API (requires user selection in Developer Options).
 *
 * Modes:
 * - [MockLocationMode.STATIC]: Holds exact coordinates with zero drift/jitter.
 * - [MockLocationMode.AUTO_RANDOM]: Stays still between jumps, picks a random point within
 *   [jumpRadiusMeters] every [jumpIntervalSeconds].
 * - [MockLocationMode.AUTO_SAVED_LIST]: Cycles through saved favorite coordinates sequentially
 *   or shuffled (falls back cleanly to STATIC when < 2 favorites exist).
 *
 * Injects every 300ms into GPS_PROVIDER, NETWORK_PROVIDER, and FUSED_PROVIDER (API 31+)
 * reusing a single [Location] instance per provider to save RAM on 3-4GB devices.
 */
class MockLocationService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Recovered MockLocationService error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
    private var locationManager: LocationManager? = null
    private var updateJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile private var baseLatitude: Double = 21.028511
    @Volatile private var baseLongitude: Double = 105.854444
    @Volatile private var targetLatitude: Double = 21.028511
    @Volatile private var targetLongitude: Double = 105.854444
    @Volatile private var currentMode: MockLocationMode = MockLocationMode.STATIC
    @Volatile private var effectiveMode: MockLocationMode = MockLocationMode.STATIC
    @Volatile private var jumpIntervalSeconds: Int = 30
    @Volatile private var jumpRadiusMeters: Int = 2000
    @Volatile private var shuffleSavedList: Boolean = false
    @Volatile private var savedFavorites: List<MockLocationPreset> = emptyList()
    @Volatile private var currentFavoriteIndex: Int = 0
    @Volatile private var isPaused: Boolean = false
    @Volatile private var nextJumpAtElapsedMs: Long = 0L
    @Volatile private var autoOffMinutes: Int = 0
    @Volatile private var autoOffAtElapsedMs: Long = 0L
    @Volatile private var savedListTooShort: Boolean = false
    @Volatile private var stoppedExplicitly: Boolean = false

    private val registeredProviders = CopyOnWriteArraySet<String>()
    private val cachedLocations = HashMap<String, Location>(3)
    private val injectLock = Any()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stoppedExplicitly = true
                persistDesiredState(active = false)
                stopMockingAndSelf()
                return START_NOT_STICKY
            }
            ACTION_JUMP_NOW -> {
                if (_state.value.isRunning) {
                    performJumpStep()
                    resetNextJumpSchedule()
                    refreshNotification()
                    pushSingleTickImmediate()
                }
                return START_STICKY
            }
            ACTION_TOGGLE_PAUSE -> {
                if (_state.value.isRunning) {
                    isPaused = !isPaused
                    if (!isPaused) {
                        resetNextJumpSchedule()
                    }
                    _state.value = _state.value.copy(
                        isPaused = isPaused,
                        nextJumpCountdownSeconds = computeCountdownSeconds()
                    )
                    refreshNotification()
                }
                return START_STICKY
            }
            ACTION_UPDATE_CONFIG -> {
                val prevAutoOff = autoOffMinutes
                applyConfigExtras(intent)
                resetNextJumpSchedule()
                if (intent.hasExtra(EXTRA_AUTO_OFF_MINUTES) && prevAutoOff != autoOffMinutes) {
                    resetAutoOffSchedule()
                }
                _state.value = _state.value.copy(
                    mode = effectiveMode,
                    jumpIntervalSeconds = jumpIntervalSeconds,
                    jumpRadiusMeters = jumpRadiusMeters,
                    savedListTooShort = savedListTooShort,
                    nextJumpCountdownSeconds = computeCountdownSeconds(),
                    autoOffRemainingSeconds = computeAutoOffRemainingSeconds()
                )
                refreshNotification()
                return START_STICKY
            }
            ACTION_UPDATE_TARGET -> {
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, targetLatitude)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, targetLongitude)
                if (lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0) {
                    baseLatitude = lat
                    baseLongitude = lng
                    targetLatitude = lat
                    targetLongitude = lng
                    _state.value = _state.value.copy(latitude = lat, longitude = lng)
                    persistDesiredState(active = true)
                    refreshNotification()
                    pushSingleTickImmediate()
                }
                return START_STICKY
            }
        }

        val lat = intent?.getDoubleExtra(EXTRA_LATITUDE, targetLatitude) ?: targetLatitude
        val lng = intent?.getDoubleExtra(EXTRA_LONGITUDE, targetLongitude) ?: targetLongitude
        if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            _state.value = _state.value.copy(
                isRunning = false,
                errorMessage = "Invalid coordinates"
            )
            stopSelf()
            return START_NOT_STICKY
        }

        stoppedExplicitly = false
        isPaused = false
        baseLatitude = lat
        baseLongitude = lng
        targetLatitude = lat
        targetLongitude = lng
        currentFavoriteIndex = 0
        if (intent != null) {
            applyConfigExtras(intent)
        }
        resetNextJumpSchedule()
        resetAutoOffSchedule()

        if (!com.example.system.SystemDiagnosticsHelper.isMockLocationAppSelected(this)) {
            _state.value = _state.value.copy(
                isRunning = false,
                needsDeveloperOption = true,
                autoOffRemainingSeconds = 0,
                errorMessage = "Mock location app not selected in Developer Options"
            )
            persistDesiredState(active = false)
            stopSelf()
            return START_NOT_STICKY
        }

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
        return START_STICKY
    }

    private fun applyConfigExtras(intent: Intent) {
        if (intent.hasExtra(EXTRA_MODE)) {
            currentMode = MockLocationMode.fromName(intent.getStringExtra(EXTRA_MODE))
        }
        if (intent.hasExtra(EXTRA_INTERVAL_SECONDS)) {
            jumpIntervalSeconds = intent.getIntExtra(EXTRA_INTERVAL_SECONDS, 30).coerceIn(5, 3600)
        }
        if (intent.hasExtra(EXTRA_RADIUS_METERS)) {
            jumpRadiusMeters = intent.getIntExtra(EXTRA_RADIUS_METERS, 2000).coerceIn(50, 100_000)
        }
        if (intent.hasExtra(EXTRA_SHUFFLE_LIST)) {
            shuffleSavedList = intent.getBooleanExtra(EXTRA_SHUFFLE_LIST, false)
        }
        if (intent.hasExtra(EXTRA_FAVORITES_JSON)) {
            savedFavorites = UserPreferencesRepository.decodeMockFavorites(
                intent.getStringExtra(EXTRA_FAVORITES_JSON)
            )
        }
        if (intent.hasExtra(EXTRA_AUTO_OFF_MINUTES)) {
            autoOffMinutes = intent.getIntExtra(EXTRA_AUTO_OFF_MINUTES, 0).let {
                if (it in UserPreferencesRepository.VALID_AUTO_OFF_MINUTES) it else 0
            }
        }
        if (currentMode == MockLocationMode.AUTO_SAVED_LIST && savedFavorites.size < 2) {
            effectiveMode = MockLocationMode.STATIC
            savedListTooShort = true
        } else {
            effectiveMode = currentMode
            savedListTooShort = false
        }
    }

    private fun resetAutoOffSchedule() {
        autoOffAtElapsedMs = if (autoOffMinutes > 0) {
            SystemClock.elapsedRealtime() + autoOffMinutes * 60_000L
        } else {
            0L
        }
    }

    private fun computeAutoOffRemainingSeconds(): Int {
        if (autoOffAtElapsedMs <= 0L) return 0
        val remainingMs = autoOffAtElapsedMs - SystemClock.elapsedRealtime()
        return ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(0)
    }

    private fun resetNextJumpSchedule() {
        nextJumpAtElapsedMs = if (effectiveMode == MockLocationMode.STATIC) {
            0L
        } else {
            SystemClock.elapsedRealtime() + jumpIntervalSeconds * 1000L
        }
    }

    private fun computeCountdownSeconds(): Int {
        if (effectiveMode == MockLocationMode.STATIC || isPaused || nextJumpAtElapsedMs <= 0L) return 0
        val remainingMs = nextJumpAtElapsedMs - SystemClock.elapsedRealtime()
        return ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(0)
    }

    private fun performJumpStep() {
        when (effectiveMode) {
            MockLocationMode.AUTO_RANDOM -> {
                val (nextLat, nextLng) = MockLocationJumpPlanner.computeRandomPoint(
                    baseLat = baseLatitude,
                    baseLng = baseLongitude,
                    radiusMeters = jumpRadiusMeters
                )
                targetLatitude = nextLat
                targetLongitude = nextLng
            }
            MockLocationMode.AUTO_SAVED_LIST -> {
                if (savedFavorites.size < 2) {
                    effectiveMode = MockLocationMode.STATIC
                    savedListTooShort = true
                    return
                }
                val nextIdx = MockLocationJumpPlanner.pickNextSavedIndex(
                    currentIndex = currentFavoriteIndex,
                    listSize = savedFavorites.size,
                    shuffle = shuffleSavedList
                )
                currentFavoriteIndex = nextIdx
                val preset = savedFavorites[nextIdx]
                targetLatitude = preset.latitude
                targetLongitude = preset.longitude
            }
            MockLocationMode.STATIC -> {
                // Keep exact coordinates
            }
        }
    }

    private fun setupTestProviders(lm: LocationManager): Boolean {
        tearDownTestProviders(lm)
        val targets = targetProviders()
        for (provider in targets) {
            try {
                try {
                    registerSingleTestProvider(lm, provider)
                } catch (_: IllegalArgumentException) {
                    runCatching { lm.setTestProviderEnabled(provider, false) }
                    runCatching { lm.removeTestProvider(provider) }
                    registerSingleTestProvider(lm, provider)
                }
                lm.setTestProviderEnabled(provider, true)
                registeredProviders.add(provider)
                cachedLocations[provider] = Location(provider)
            } catch (se: SecurityException) {
                Log.w(TAG, "Mock location app not selected in Developer Options ($provider)", se)
                if (registeredProviders.isEmpty()) {
                    _state.value = MockLocationState(
                        isRunning = false,
                        latitude = targetLatitude,
                        longitude = targetLongitude,
                        mode = effectiveMode,
                        jumpIntervalSeconds = jumpIntervalSeconds,
                        jumpRadiusMeters = jumpRadiusMeters,
                        savedListTooShort = savedListTooShort,
                        needsDeveloperOption = true,
                        errorMessage = se.message ?: "Select LDP VPN in Developer Options -> Mock location app"
                    )
                    return false
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Skipping unsupported test provider $provider: ${t.message}")
            }
        }
        return registeredProviders.isNotEmpty()
    }

    private fun registerSingleTestProvider(lm: LocationManager, provider: String) {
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
    }

    private fun pushSingleTickImmediate() {
        val lm = locationManager ?: return
        if (registeredProviders.isEmpty()) return
        serviceScope.launch {
            injectAllProviders(lm)
        }
    }

    private fun injectAllProviders(lm: LocationManager): Boolean = synchronized(injectLock) {
        val lat = targetLatitude
        val lng = targetLongitude
        val nowMs = System.currentTimeMillis()
        val elapsedNanos = SystemClock.elapsedRealtimeNanos()
        var injectedAny = false
        var gpsOk = false
        var netOk = false
        var fusedOk = false

        for (provider in registeredProviders.toList()) {
            val loc = cachedLocations.getOrPut(provider) { Location(provider) }
            populateFixedLocation(
                target = loc,
                latitude = lat,
                longitude = lng,
                timeMillis = nowMs,
                elapsedRealtimeNanos = elapsedNanos
            )
            try {
                lm.setTestProviderLocation(provider, loc)
                when {
                    provider == LocationManager.GPS_PROVIDER -> gpsOk = true
                    provider == LocationManager.NETWORK_PROVIDER -> netOk = true
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        provider == LocationManager.FUSED_PROVIDER -> fusedOk = true
                }
                injectedAny = true
            } catch (se: SecurityException) {
                _state.value = _state.value.copy(
                    isRunning = false,
                    gpsInjected = false,
                    networkInjected = false,
                    fusedInjected = false,
                    allProvidersInjected = false,
                    nextJumpCountdownSeconds = 0,
                    needsDeveloperOption = true,
                    errorMessage = se.message
                )
                return@synchronized false
            } catch (t: Throwable) {
                Log.d(TAG, "Skipping tick for $provider: ${t.message}")
            }
        }

        if (!injectedAny) {
            return@synchronized false
        }

        val allOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            gpsOk && netOk && fusedOk
        } else {
            gpsOk && netOk
        }
        val prev = _state.value
        _state.value = prev.copy(
            isRunning = true,
            latitude = lat,
            longitude = lng,
            accuracyMeters = FIXED_ACCURACY_METERS,
            lastUpdateMillis = nowMs,
            tickCount = prev.tickCount + 1L,
            activeProvidersLabel = formatProvidersLabel(registeredProviders),
            gpsInjected = gpsOk,
            networkInjected = netOk,
            fusedInjected = fusedOk,
            allProvidersInjected = allOk,
            mode = effectiveMode,
            isPaused = isPaused,
            nextJumpCountdownSeconds = computeCountdownSeconds(),
            autoOffRemainingSeconds = computeAutoOffRemainingSeconds(),
            jumpIntervalSeconds = jumpIntervalSeconds,
            jumpRadiusMeters = jumpRadiusMeters,
            savedListTooShort = savedListTooShort,
            needsDeveloperOption = false,
            errorMessage = null
        )
        return@synchronized true
    }

    private fun startUpdateLoop(lm: LocationManager) {
        updateJob?.cancel()
        updateJob = serviceScope.launch {
            var lastNotifSec = -1
            _state.value = _state.value.copy(
                isRunning = true,
                latitude = targetLatitude,
                longitude = targetLongitude,
                accuracyMeters = FIXED_ACCURACY_METERS,
                lastUpdateMillis = System.currentTimeMillis(),
                tickCount = 0L,
                activeProvidersLabel = formatProvidersLabel(registeredProviders),
                mode = effectiveMode,
                isPaused = isPaused,
                nextJumpCountdownSeconds = computeCountdownSeconds(),
                autoOffRemainingSeconds = computeAutoOffRemainingSeconds(),
                jumpIntervalSeconds = jumpIntervalSeconds,
                jumpRadiusMeters = jumpRadiusMeters,
                savedListTooShort = savedListTooShort,
                needsDeveloperOption = false,
                errorMessage = null
            )
            while (isActive) {
                val nowElapsed = SystemClock.elapsedRealtime()
                if (autoOffAtElapsedMs in 1..nowElapsed) {
                    stoppedExplicitly = true
                    persistDesiredState(active = false)
                    stopMockingAndSelf(preserveErrorState = false)
                    break
                }
                if (!isPaused && effectiveMode != MockLocationMode.STATIC) {
                    if (nextJumpAtElapsedMs in 1..nowElapsed) {
                        performJumpStep()
                        resetNextJumpSchedule()
                        refreshNotification()
                    }
                }
                val ok = injectAllProviders(lm)
                if (!ok) {
                    persistDesiredState(active = false)
                    stopMockingAndSelf(preserveErrorState = true)
                    break
                }
                val currentCountdown = computeCountdownSeconds()
                if (effectiveMode != MockLocationMode.STATIC && currentCountdown != lastNotifSec && currentCountdown % 5 == 0) {
                    lastNotifSec = currentCountdown
                    refreshNotification()
                }
                delay(INJECT_INTERVAL_MS)
            }
        }
    }

    private fun tearDownTestProviders(lm: LocationManager?) {
        synchronized(injectLock) {
            cachedLocations.clear()
        }
        if (lm == null) {
            registeredProviders.clear()
            return
        }
        val allProviders = (registeredProviders + targetProviders()).toSet()
        for (provider in allProviders) {
            try {
                lm.setTestProviderEnabled(provider, false)
            } catch (_: Throwable) {
            }
            try {
                lm.removeTestProvider(provider)
            } catch (_: Throwable) {
            }
        }
        registeredProviders.clear()
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LDPVPN:OfflineMockLocation").apply {
                setReferenceCounted(false)
                acquire(MAX_WAKELOCK_MS)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    private fun buildNotification(): Notification {
        val isVi = (application as? AegisApplication)?.currentLanguageSnapshot() == AppLanguage.VI
        val openAppIntent = PendingIntent.getActivity(
            this,
            81,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val jumpIntent = PendingIntent.getService(
            this,
            83,
            Intent(this, MockLocationService::class.java).apply { action = ACTION_JUMP_NOW },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this,
            84,
            Intent(this, MockLocationService::class.java).apply { action = ACTION_TOGGLE_PAUSE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            82,
            Intent(this, MockLocationService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val coordsText = String.format(Locale.US, "%.5f, %.5f", targetLatitude, targetLongitude)
        val modeSuffix = when (effectiveMode) {
            MockLocationMode.STATIC -> if (isVi) "Đứng yên" else "Static"
            MockLocationMode.AUTO_RANDOM -> if (isVi) "Ngẫu nhiên" else "Random"
            MockLocationMode.AUTO_SAVED_LIST -> if (isVi) "Danh sách" else "Saved List"
        }
        val title = if (isVi) "LDP VPN Fake GPS ($modeSuffix)" else "LDP VPN Mock GPS ($modeSuffix)"
        val countdown = computeCountdownSeconds()
        val contentText = when {
            isPaused -> if (isVi) "$coordsText • Đang tạm dừng" else "$coordsText • Paused"
            effectiveMode != MockLocationMode.STATIC && countdown > 0 ->
                if (isVi) "$coordsText • Nhảy sau ${countdown}s" else "$coordsText • Next jump ${countdown}s"
            else -> coordsText
        }

        val jumpLabel = if (isVi) "Nhảy ngay" else "Jump Now"
        val pauseLabel = if (isPaused) {
            if (isVi) "Tiếp tục" else "Resume"
        } else {
            if (isVi) "Tạm dừng" else "Pause"
        }
        val stopLabel = if (isVi) "Dừng" else "Stop"

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (effectiveMode != MockLocationMode.STATIC) {
            builder.addAction(0, jumpLabel, jumpIntent)
        }
        builder.addAction(0, pauseLabel, pauseIntent)
        builder.addAction(0, stopLabel, stopIntent)
        return builder.build()
    }

    private fun refreshNotification() {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(NOTIFICATION_ID, buildNotification())
        }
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
            val notification = buildNotification()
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
        stoppedExplicitly = true
        updateJob?.cancel()
        updateJob = null
        tearDownTestProviders(locationManager)
        releaseWakeLock()
        _state.value = if (!preserveErrorState) {
            _state.value.copy(
                isRunning = false,
                isPaused = false,
                nextJumpCountdownSeconds = 0,
                autoOffRemainingSeconds = 0,
                activeProvidersLabel = "",
                gpsInjected = false,
                networkInjected = false,
                fusedInjected = false,
                allProvidersInjected = false,
                needsDeveloperOption = false,
                errorMessage = null
            )
        } else {
            _state.value.copy(
                isRunning = false,
                isPaused = false,
                nextJumpCountdownSeconds = 0,
                autoOffRemainingSeconds = 0,
                activeProvidersLabel = "",
                gpsInjected = false,
                networkInjected = false,
                fusedInjected = false,
                allProvidersInjected = false
            )
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun persistDesiredState(active: Boolean) {
        val app = application as? AegisApplication ?: return
        val lat = targetLatitude
        val lng = targetLongitude
        app.launchPersist {
            app.preferencesRepository.setMockLocationRuntimeDesired(
                active = active,
                latitude = lat,
                longitude = lng
            )
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (_state.value.isRunning && !stoppedExplicitly) {
            com.example.vpn.VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1200L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        val wasRunning = _state.value.isRunning && !stoppedExplicitly
        updateJob?.cancel()
        updateJob = null
        tearDownTestProviders(locationManager)
        releaseWakeLock()
        if (_state.value.isRunning) {
            _state.value = _state.value.copy(
                isRunning = false,
                isPaused = false,
                nextJumpCountdownSeconds = 0,
                activeProvidersLabel = "",
                gpsInjected = false,
                networkInjected = false,
                fusedInjected = false,
                allProvidersInjected = false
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

        const val INJECT_INTERVAL_MS = 300L
        const val FIXED_ACCURACY_METERS = 3.0f
        const val FIXED_ALTITUDE_METERS = 10.0
        const val FIXED_SPEED_MPS = 0f

        const val ACTION_START = "com.example.location.ACTION_MOCK_START"
        const val ACTION_STOP = "com.example.location.ACTION_MOCK_STOP"
        const val ACTION_UPDATE_TARGET = "com.example.location.ACTION_MOCK_UPDATE_TARGET"
        const val ACTION_UPDATE_CONFIG = "com.example.location.ACTION_MOCK_UPDATE_CONFIG"
        const val ACTION_JUMP_NOW = "com.example.location.ACTION_MOCK_JUMP_NOW"
        const val ACTION_TOGGLE_PAUSE = "com.example.location.ACTION_MOCK_TOGGLE_PAUSE"

        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_INTERVAL_SECONDS = "extra_interval_seconds"
        const val EXTRA_RADIUS_METERS = "extra_radius_meters"
        const val EXTRA_SHUFFLE_LIST = "extra_shuffle_list"
        const val EXTRA_FAVORITES_JSON = "extra_favorites_json"
        const val EXTRA_AUTO_OFF_MINUTES = "extra_auto_off_minutes"

        private val _state = MutableStateFlow(MockLocationState())
        val state: StateFlow<MockLocationState> = _state.asStateFlow()

        internal fun targetProviders(sdkInt: Int = Build.VERSION.SDK_INT): List<String> {
            return if (sdkInt >= Build.VERSION_CODES.S) {
                listOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.FUSED_PROVIDER
                )
            } else {
                listOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER
                )
            }
        }

        internal fun populateFixedLocation(
            target: Location,
            latitude: Double,
            longitude: Double,
            timeMillis: Long,
            elapsedRealtimeNanos: Long
        ): Location {
            target.latitude = latitude
            target.longitude = longitude
            target.accuracy = FIXED_ACCURACY_METERS
            target.altitude = FIXED_ALTITUDE_METERS
            target.speed = FIXED_SPEED_MPS
            target.bearing = 0f
            target.time = timeMillis
            target.elapsedRealtimeNanos = elapsedRealtimeNanos
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                target.verticalAccuracyMeters = 1.0f
                target.speedAccuracyMetersPerSecond = 0.0f
                target.bearingAccuracyDegrees = 1.0f
            }
            return target
        }

        private fun formatProvidersLabel(providers: Set<String>): String {
            val labels = ArrayList<String>(3)
            if (providers.contains(LocationManager.GPS_PROVIDER)) labels.add("GPS")
            if (providers.contains(LocationManager.NETWORK_PROVIDER)) labels.add("Network")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                providers.contains(LocationManager.FUSED_PROVIDER)
            ) {
                labels.add("Fused")
            }
            return labels.joinToString(" + ")
        }

        fun start(
            context: Context,
            latitude: Double,
            longitude: Double,
            mode: MockLocationMode = MockLocationMode.STATIC,
            intervalSeconds: Int = 30,
            radiusMeters: Int = 2000,
            shuffleSavedList: Boolean = false,
            favorites: List<MockLocationPreset> = emptyList(),
            autoOffMinutes: Int = 0
        ): Boolean {
            val appCtx = context.applicationContext
            if (!com.example.system.SystemDiagnosticsHelper.isMockLocationAppSelected(appCtx)) {
                _state.value = _state.value.copy(
                    isRunning = false,
                    needsDeveloperOption = true,
                    autoOffRemainingSeconds = 0,
                    errorMessage = "Mock location app not selected in Developer Options"
                )
                return false
            }
            val intent = Intent(appCtx, MockLocationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LATITUDE, latitude)
                putExtra(EXTRA_LONGITUDE, longitude)
                putExtra(EXTRA_MODE, mode.name)
                putExtra(EXTRA_INTERVAL_SECONDS, intervalSeconds)
                putExtra(EXTRA_RADIUS_METERS, radiusMeters)
                putExtra(EXTRA_SHUFFLE_LIST, shuffleSavedList)
                putExtra(EXTRA_FAVORITES_JSON, UserPreferencesRepository.encodeMockFavorites(favorites))
                putExtra(EXTRA_AUTO_OFF_MINUTES, autoOffMinutes)
            }
            return runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
                com.example.system.SecurityLogStore.appendEvent(
                    context = appCtx,
                    type = com.example.system.SecurityLogType.FAKE_GPS_ON,
                    message = "Fake GPS ON (${mode.name} • %.4f, %.4f)".format(Locale.US, latitude, longitude)
                )
                true
            }.getOrElse { err ->
                Log.w(TAG, "Unable to start MockLocationService", err)
                _state.value = _state.value.copy(isRunning = false, errorMessage = err.message)
                false
            }
        }

        fun updateConfig(
            context: Context,
            mode: MockLocationMode,
            intervalSeconds: Int,
            radiusMeters: Int,
            shuffleSavedList: Boolean,
            favorites: List<MockLocationPreset>,
            autoOffMinutes: Int = 0
        ) {
            if (!_state.value.isRunning) return
            val appCtx = context.applicationContext
            runCatching {
                appCtx.startService(
                    Intent(appCtx, MockLocationService::class.java).apply {
                        action = ACTION_UPDATE_CONFIG
                        putExtra(EXTRA_MODE, mode.name)
                        putExtra(EXTRA_INTERVAL_SECONDS, intervalSeconds)
                        putExtra(EXTRA_RADIUS_METERS, radiusMeters)
                        putExtra(EXTRA_SHUFFLE_LIST, shuffleSavedList)
                        putExtra(EXTRA_FAVORITES_JSON, UserPreferencesRepository.encodeMockFavorites(favorites))
                        putExtra(EXTRA_AUTO_OFF_MINUTES, autoOffMinutes)
                    }
                )
            }
        }

        fun jumpNow(context: Context) {
            if (!_state.value.isRunning) return
            val appCtx = context.applicationContext
            runCatching {
                appCtx.startService(
                    Intent(appCtx, MockLocationService::class.java).apply { action = ACTION_JUMP_NOW }
                )
            }
        }

        fun togglePause(context: Context) {
            if (!_state.value.isRunning) return
            val appCtx = context.applicationContext
            runCatching {
                appCtx.startService(
                    Intent(appCtx, MockLocationService::class.java).apply { action = ACTION_TOGGLE_PAUSE }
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

        fun stop(context: Context) {
            val wasRunning = _state.value.isRunning
            _state.value = _state.value.copy(
                isRunning = false,
                isPaused = false,
                nextJumpCountdownSeconds = 0,
                activeProvidersLabel = "",
                gpsInjected = false,
                networkInjected = false,
                fusedInjected = false,
                allProvidersInjected = false,
                needsDeveloperOption = false,
                errorMessage = null
            )
            val appCtx = context.applicationContext
            if (wasRunning) {
                com.example.system.SecurityLogStore.appendEvent(
                    context = appCtx,
                    type = com.example.system.SecurityLogType.FAKE_GPS_OFF,
                    message = "Fake GPS OFF"
                )
            }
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
