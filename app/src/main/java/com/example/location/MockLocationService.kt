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
import kotlin.math.abs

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

    /**
     * Marks a single favorite preset as default (clearing isDefault on all others) or clears it.
     */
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

        // 1. Plain "lat, lng" / "lat; lng" / "lat lng"
        PAIR_REGEX.matchEntire(trimmed)?.let { m ->
            return validate(m.groupValues[1], m.groupValues[2])
        }
        // 2. Google Maps query params (?q=lat,lng, ?query=lat,lng, ?ll=lat,lng, ?center=lat,lng)
        QUERY_COORDS_REGEX.find(trimmed)?.let { m ->
            validate(m.groupValues[1], m.groupValues[2])?.let { return it }
        }
        // 3. Google Maps place protobuf coords (!3dlat!4dlng or %213dlat%214dlng)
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
    val errorMessage: String? = null
)

/**
 * Lightweight, stationary-only offline foreground mock location service using Android's
 * standard non-root TestProvider API (requires user selection in Developer Options).
 *
 * Injects fixed coordinates every 300ms into GPS_PROVIDER, NETWORK_PROVIDER, and
 * FUSED_PROVIDER (Android 12+ / API 31+) while reusing a single [Location] instance per
 * provider to minimize memory allocations on 4GB RAM devices and reduce Google Maps
 * rubberbanding.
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
    private var stoppedExplicitly: Boolean = false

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
            ACTION_UPDATE_TARGET -> {
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, targetLatitude)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, targetLongitude)
                if (lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0) {
                    targetLatitude = lat
                    targetLongitude = lng
                    _state.value = _state.value.copy(latitude = lat, longitude = lng)
                    persistDesiredState(active = true)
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
        targetLatitude = lat
        targetLongitude = lng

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

    private fun setupTestProviders(lm: LocationManager): Boolean {
        tearDownTestProviders(lm)
        val targets = targetProviders()
        for (provider in targets) {
            try {
                try {
                    registerSingleTestProvider(lm, provider)
                } catch (iae: IllegalArgumentException) {
                    // Clean any stale leftover provider registration after process kill/recovery and retry once.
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
                        needsDeveloperOption = true,
                        errorMessage = se.message ?: "Select AegisGuard in Developer Options -> Mock location app"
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
                accuracyMeters = FIXED_ACCURACY_METERS,
                lastUpdateMillis = System.currentTimeMillis(),
                tickCount = 0L,
                activeProvidersLabel = formatProvidersLabel(registeredProviders),
                needsDeveloperOption = false,
                errorMessage = null
            )
            while (isActive) {
                val ok = injectAllProviders(lm)
                if (!ok) {
                    stopMockingAndSelf(preserveErrorState = true)
                    break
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
            val title = if (isVi) "Fake GPS đang chạy cố định" else "Mock Location Active"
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
        stoppedExplicitly = true
        updateJob?.cancel()
        updateJob = null
        tearDownTestProviders(locationManager)
        releaseWakeLock()
        _state.value = if (!preserveErrorState) {
            _state.value.copy(
                isRunning = false,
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
        serviceScope.launch(Dispatchers.IO) {
            runCatching {
                app.preferencesRepository.setMockLocationRuntimeDesired(
                    active = active,
                    latitude = lat,
                    longitude = lng
                )
            }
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

        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"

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
            longitude: Double
        ) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, MockLocationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LATITUDE, latitude)
                putExtra(EXTRA_LONGITUDE, longitude)
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
                com.example.system.SecurityLogStore.appendEvent(
                    context = appCtx,
                    type = com.example.system.SecurityLogType.FAKE_GPS_ON,
                    message = "Fake GPS ON (%.4f, %.4f)".format(java.util.Locale.US, latitude, longitude)
                )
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

        fun stop(context: Context) {
            val wasRunning = _state.value.isRunning
            _state.value = _state.value.copy(
                isRunning = false,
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
