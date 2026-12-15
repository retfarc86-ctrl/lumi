package com.example.sensory

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.data.TimeOfDayPhase
import com.example.data.WeatherAmbience
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.round
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

enum class LiveWeatherCondition {
    CLEAR,
    CLOUDY,
    RAIN,
    SNOW,
    STORM;

    fun toWeatherAmbience(): WeatherAmbience = when (this) {
        CLEAR, CLOUDY -> WeatherAmbience.CLEAR
        RAIN, STORM -> WeatherAmbience.GENTLE_RAIN
        SNOW -> WeatherAmbience.WINTER_SNOW
    }

    companion object {
        fun fromRaw(raw: String): LiveWeatherCondition =
            entries.firstOrNull { it.name == raw.uppercase(Locale.US) } ?: CLEAR

        /**
         * Maps WMO weather interpretation codes returned by Open-Meteo into Lumi's poetic sky states.
         */
        fun fromWmoCode(code: Int): LiveWeatherCondition = when (code) {
            0, 1 -> CLEAR
            2, 3, 45, 48 -> CLOUDY
            51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> RAIN
            71, 73, 75, 77, 85, 86 -> SNOW
            95, 96, 99 -> STORM
            else -> CLOUDY
        }
    }
}

data class LiveWeatherSnapshot(
    val condition: LiveWeatherCondition,
    val temperatureC: Float,
    val humidityPercent: Int,
    val isDay: Boolean,
    val fetchedAtMillis: Long
) {
    /**
     * Hard freshness cap (3.5 hours) so neither the main app nor the live wallpaper
     * ever lingers on yesterday's rain or storm.
     */
    fun isFresh(nowMs: Long = System.currentTimeMillis(), maxAgeMs: Long = HARD_TTL_MS): Boolean {
        if (fetchedAtMillis <= 0L) return false
        val age = (nowMs - fetchedAtMillis).coerceAtLeast(0L)
        return age <= maxAgeMs
    }

    /**
     * Foreground refresh threshold (50 minutes).
     */
    fun needsRefresh(nowMs: Long = System.currentTimeMillis(), intervalMs: Long = REFRESH_INTERVAL_MS): Boolean {
        if (fetchedAtMillis <= 0L) return true
        val age = (nowMs - fetchedAtMillis).coerceAtLeast(0L)
        return age >= intervalMs
    }

    /**
     * Weather conditions that naturally bring gentle partial condensation to the glass terrarium.
     */
    fun supportsCondensation(timePhase: TimeOfDayPhase): Boolean = when {
        condition == LiveWeatherCondition.RAIN || condition == LiveWeatherCondition.STORM -> true
        condition == LiveWeatherCondition.SNOW -> true
        humidityPercent >= 76 -> true
        timePhase == TimeOfDayPhase.MORNING && temperatureC <= 13f -> true
        else -> false
    }

    companion object {
        const val REFRESH_INTERVAL_MS: Long = 50L * 60_000L
        const val HARD_TTL_MS: Long = 3L * 3_600_000L + 30L * 60_000L // 3.5 hours
    }
}

/**
 * Pure astronomical synodic lunar phase model (requires zero permissions and zero network).
 * phaseFraction: 0.0 = New Moon, 0.25 = First Quarter, 0.5 = Full Moon, 0.75 = Last Quarter.
 */
data class LunarPhaseInfo(
    val phaseFraction: Float,
    val illumination: Float,
    val isWaxing: Boolean
)

fun computeLunarPhase(epochMillis: Long = System.currentTimeMillis()): LunarPhaseInfo {
    // Reference astronomical new moon: 2000-01-06 18:14:00 UTC
    val knownNewMoonMillis = 947_182_440_000.0
    val synodicMonthMillis = 29.53058867 * 86_400_000.0
    val rawCycles = (epochMillis.toDouble() - knownNewMoonMillis) / synodicMonthMillis
    val wrapped = rawCycles - kotlin.math.floor(rawCycles)
    val fraction = wrapped.toFloat().coerceIn(0f, 1f)
    val illumination = ((1.0 - cos(2.0 * PI * fraction)) * 0.5).toFloat().coerceIn(0f, 1f)
    return LunarPhaseInfo(
        phaseFraction = fraction,
        illumination = illumination,
        isWaxing = fraction < 0.5f
    )
}

/**
 * Privacy-preserving coarse weather fetcher using Android's LocationManager (coarse only)
 * and the keyless Open-Meteo HTTPS forecast API.
 */
object RealWorldWeatherFetcher {
    private const val LOCATION_STALE_MS = 2L * 3_600_000L
    private const val ONE_SHOT_TIMEOUT_MS = 4_000L
    private const val NETWORK_TIMEOUT_MS = 6_000

    fun hasCoarseLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    suspend fun fetchCurrentWeather(context: Context): LiveWeatherSnapshot? {
        val appContext = context.applicationContext
        if (!hasCoarseLocationPermission(appContext)) return null

        val location = acquireCoarseLocation(appContext) ?: return null
        // Round to 2 decimal places (~1.1 km) before network query for user privacy
        val roundedLat = round(location.latitude * 100.0) / 100.0
        val roundedLon = round(location.longitude * 100.0) / 100.0

        return withContext(Dispatchers.IO) {
            fetchOpenMeteoSnapshot(roundedLat, roundedLon)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun acquireCoarseLocation(context: Context): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val nowMs = System.currentTimeMillis()

        // 1. Prefer an existing recent coarse location (zero radio wake-up)
        val candidateProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        val bestLastKnown = candidateProviders
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }

        if (bestLastKnown != null && (nowMs - bestLastKnown.time).coerceAtLeast(0L) <= LOCATION_STALE_MS) {
            return bestLastKnown
        }

        // 2. Fallback to a short-timeout single-shot coarse fetch when cached location is null/stale
        val activeProvider = candidateProviders.firstOrNull { provider ->
            provider != LocationManager.PASSIVE_PROVIDER &&
                runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        } ?: LocationManager.NETWORK_PROVIDER

        val fresh = withTimeoutOrNull(ONE_SHOT_TIMEOUT_MS) {
            requestSingleCoarseLocation(context, manager, activeProvider)
        }
        return fresh ?: bestLastKnown
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleCoarseLocation(
        context: Context,
        manager: LocationManager,
        provider: String
    ): Location? = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val signal = CancellationSignal()
            cont.invokeOnCancellation { runCatching { signal.cancel() } }
            val result = runCatching {
                manager.getCurrentLocation(
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(context)
                ) { loc ->
                    if (cont.isActive) cont.resume(loc)
                }
            }
            if (result.isFailure && cont.isActive) {
                cont.resume(null)
            }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    runCatching { manager.removeUpdates(this) }
                    if (cont.isActive) cont.resume(location)
                }

                @Deprecated("Deprecated in API 29")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) {
                    runCatching { manager.removeUpdates(this) }
                    if (cont.isActive) cont.resume(null)
                }
            }
            cont.invokeOnCancellation { runCatching { manager.removeUpdates(listener) } }
            val requested = runCatching {
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
            if (requested.isFailure && cont.isActive) {
                cont.resume(null)
            }
        }
    }

    private fun fetchOpenMeteoSnapshot(lat: Double, lon: Double): LiveWeatherSnapshot? {
        val urlStr = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=weather_code,temperature_2m,relative_humidity_2m,is_day",
            lat,
            lon
        )
        var conn: HttpURLConnection? = null
        return runCatching {
            val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = NETWORK_TIMEOUT_MS
                readTimeout = NETWORK_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            conn = connection
            val code = connection.responseCode
            if (code !in 200..299) return@runCatching null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val current = root.optJSONObject("current") ?: return@runCatching null
            val weatherCode = current.optInt("weather_code", 0)
            val tempC = current.optDouble("temperature_2m", 18.0).toFloat()
            val humidity = current.optInt("relative_humidity_2m", 55).coerceIn(0, 100)
            val isDay = current.optInt("is_day", 1) == 1
            LiveWeatherSnapshot(
                condition = LiveWeatherCondition.fromWmoCode(weatherCode),
                temperatureC = tempC,
                humidityPercent = humidity,
                isDay = isDay,
                fetchedAtMillis = System.currentTimeMillis()
            )
        }.also {
            runCatching { conn?.disconnect() }
        }.getOrNull()
    }
}
