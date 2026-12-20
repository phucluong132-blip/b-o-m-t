package com.example.location

import android.util.Log
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

sealed interface OsrmRouteFetchResult {
    data class Success(val points: List<Pair<Double, Double>>) : OsrmRouteFetchResult
    data class Failure(val reason: String) : OsrmRouteFetchResult
}

/**
 * Lightweight, memory-safe client for the public OSRM driving route API.
 * Uses plain [HttpURLConnection] and a streaming coordinate scanner so it runs with
 * minimal RAM overhead on 4GB devices and needs no extra libraries or API keys.
 */
object OsrmRouteFetcher {
    private const val TAG = "OsrmRouteFetcher"
    private const val BASE_URL = "https://router.project-osrm.org/route/v1/driving"
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024 // 2 MB cap
    private const val MAX_POLYLINE_POINTS = 5_000

    private val COORD_PAIR_REGEX = Regex(
        """\[\s*(-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)\s*,\s*(-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)\s*(?:,\s*-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?\s*)?]"""
    )

    fun buildRouteUrl(
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double
    ): String {
        val coords = String.format(
            Locale.US,
            "%.6f,%.6f;%.6f,%.6f",
            startLng,
            startLat,
            endLng,
            endLat
        )
        return "$BASE_URL/$coords?overview=full&geometries=geojson"
    }

    /**
     * Blocking HTTPS call — always invoke from [kotlinx.coroutines.Dispatchers.IO].
     */
    fun fetchDrivingRoute(
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double
    ): OsrmRouteFetchResult {
        if (!isValidCoordinate(startLat, startLng) || !isValidCoordinate(endLat, endLng)) {
            return OsrmRouteFetchResult.Failure("Invalid coordinates")
        }
        val urlString = buildRouteUrl(startLat, startLng, endLat, endLng)
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "AegisGuard-VeloVPN/1.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return OsrmRouteFetchResult.Failure("HTTP $code")
            }
            val body = conn.inputStream.use { input ->
                readUtf8Capped(input, MAX_RESPONSE_BYTES)
            } ?: return OsrmRouteFetchResult.Failure("Response too large")

            val points = parseGeoJsonCoordinates(body)
            if (points.size < 2) {
                OsrmRouteFetchResult.Failure("Empty route geometry")
            } else {
                OsrmRouteFetchResult.Success(downsampleIfNeeded(points, MAX_POLYLINE_POINTS))
            }
        } catch (t: Throwable) {
            Log.w(TAG, "OSRM route fetch failed: ${t.message}")
            OsrmRouteFetchResult.Failure(t.message ?: "Network error")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * Pure-Kotlin parser extracting `[lng, lat]` GeoJSON pairs into `(lat, lng)` points
     * without allocating full JSON object trees (works in plain JVM tests too).
     */
    fun parseGeoJsonCoordinates(json: String): List<Pair<Double, Double>> {
        if (json.isBlank()) return emptyList()
        val codeIdx = json.indexOf("\"code\"")
        if (codeIdx >= 0) {
            val okCheckEnd = (codeIdx + 40).coerceAtMost(json.length)
            val codeSlice = json.substring(codeIdx, okCheckEnd)
            if (!codeSlice.contains("\"Ok\"", ignoreCase = false)) {
                return emptyList()
            }
        }

        val geometryIdx = json.indexOf("\"geometry\"")
        val searchStart = if (geometryIdx >= 0) geometryIdx else 0
        val coordsKeyIdx = json.indexOf("\"coordinates\"", startIndex = searchStart)
        if (coordsKeyIdx < 0) return emptyList()

        val arrayStart = json.indexOf('[', startIndex = coordsKeyIdx)
        if (arrayStart < 0) return emptyList()

        // Find matching closing bracket for the coordinates array so we don't scan later JSON sections.
        var depth = 0
        var arrayEnd = -1
        for (i in arrayStart until json.length) {
            when (json[i]) {
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) {
                        arrayEnd = i
                        break
                    }
                }
            }
        }
        if (arrayEnd <= arrayStart) return emptyList()

        val slice = json.substring(arrayStart, arrayEnd + 1)
        val result = ArrayList<Pair<Double, Double>>(64)
        for (match in COORD_PAIR_REGEX.findAll(slice)) {
            val lng = match.groupValues[1].toDoubleOrNull() ?: continue
            val lat = match.groupValues[2].toDoubleOrNull() ?: continue
            if (!isValidCoordinate(lat, lng)) continue
            result.add(lat to lng)
        }
        return result
    }

    private fun downsampleIfNeeded(
        points: List<Pair<Double, Double>>,
        maxPoints: Int
    ): List<Pair<Double, Double>> {
        if (points.size <= maxPoints || maxPoints < 2) return points
        val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
        val sampled = ArrayList<Pair<Double, Double>>(maxPoints)
        for (i in 0 until maxPoints - 1) {
            val idx = (i * step).toInt().coerceIn(0, points.lastIndex)
            sampled.add(points[idx])
        }
        sampled.add(points.last())
        return sampled
    }

    private fun readUtf8Capped(input: java.io.InputStream, maxBytes: Int): String? {
        val out = ByteArrayOutputStream(8192)
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun isValidCoordinate(lat: Double, lng: Double): Boolean {
        return lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0
    }
}
