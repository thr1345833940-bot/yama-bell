package org.yamabell.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.Log
import androidx.core.location.LocationManagerCompat
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

internal enum class PositionOrigin { CURRENT, SYSTEM_CACHE, LAST_USED }
internal enum class LocationProblem { PERMISSION, DISABLED, NO_PROVIDER, UNAVAILABLE, TIMEOUT }
internal data class NearbyQuery(val position: UserPosition, val origin: PositionOrigin)

internal sealed interface LocationResult {
    data class Found(val query: NearbyQuery) : LocationResult
    data class Failed(val problem: LocationProblem) : LocationResult
}

internal class NearbyLocator(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    fun hasPermission() = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun locate(): LocationResult {
        val started = SystemClock.elapsedRealtimeNanos()
        fun fail(problem: LocationProblem): LocationResult.Failed {
            Log.i(TAG, "result=$problem elapsedMs=${elapsedMillis(started)}")
            return LocationResult.Failed(problem)
        }
        if (!hasPermission()) return fail(LocationProblem.PERMISSION)
        if (!LocationManagerCompat.isLocationEnabled(manager)) return fail(LocationProblem.DISABLED)
        val enabled = manager.getProviders(true).toSet()
        val primary = listOf("fused", LocationManager.NETWORK_PROVIDER).filter(enabled::contains)
        val gps = listOf(LocationManager.GPS_PROVIDER).filter(enabled::contains)
        val providers = primary + gps
        val availableCache = (providers + LocationManager.PASSIVE_PROVIDER).mapNotNull { provider ->
            allowed(provider) { manager.getLastKnownLocation(provider) }?.takeIf {
                it.position() != null && elapsedMillis(it.elapsedRealtimeNanos) in 0..CACHE_LIMIT_MS
            }
        }.maxByOrNull { it.elapsedRealtimeNanos }

        fun found(fix: Location, origin: PositionOrigin): LocationResult.Found {
            val position = requireNotNull(fix.position())
            Log.i(TAG, "result=$origin provider=${fix.provider} elapsedMs=${elapsedMillis(started)} accuracyM=${position.error?.toInt()}")
            return LocationResult.Found(NearbyQuery(position, origin))
        }

        val first = requestGroup(primary, if (gps.isEmpty()) REQUEST_TIMEOUT_MS else PRIMARY_TIMEOUT_MS)
        val fallback = if (first.value == null) requestGroup(gps, REQUEST_TIMEOUT_MS - elapsedMillis(started)) else null
        if (!hasPermission()) return fail(LocationProblem.PERMISSION)
        if (!LocationManagerCompat.isLocationEnabled(manager)) return fail(LocationProblem.DISABLED)
        val fix = first.value ?: fallback?.value
        if (fix != null) return found(fix, if (fix.elapsedRealtimeNanos >= started) PositionOrigin.CURRENT else PositionOrigin.SYSTEM_CACHE)
        if (availableCache != null && elapsedMillis(availableCache.elapsedRealtimeNanos) in 0..CACHE_LIMIT_MS) {
            return found(availableCache, PositionOrigin.SYSTEM_CACHE)
        }
        return fail(when {
            providers.isEmpty() -> LocationProblem.NO_PROVIDER
            first.timedOut || fallback?.timedOut == true -> LocationProblem.TIMEOUT
            else -> LocationProblem.UNAVAILABLE
        })
    }

    private suspend fun requestGroup(providers: List<String>, timeoutMs: Long) = firstFix(providers, timeoutMs) { provider ->
        val start = SystemClock.elapsedRealtimeNanos()
        val fix = request(provider)
        Log.d(TAG, "provider=$provider received=${fix != null} elapsedMs=${elapsedMillis(start)}")
        fix?.takeIf { it.position() != null && elapsedMillis(it.elapsedRealtimeNanos) in 0..CACHE_LIMIT_MS }
    }

    @SuppressLint("MissingPermission")
    private suspend fun request(provider: String): Location? = suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        val requested = allowed(provider) {
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, context.mainExecutor) { fix ->
                if (continuation.isActive) continuation.resume(fix)
            }
            true
        }
        if (requested == null && continuation.isActive) continuation.resume(null)
    }

    private inline fun <T> allowed(provider: String, block: () -> T): T? = try {
        block()
    } catch (_: SecurityException) {
        Log.d(TAG, "provider=$provider permission rejected")
        null
    } catch (_: IllegalArgumentException) {
        Log.d(TAG, "provider=$provider unavailable")
        null
    }

    private fun Location.position() = UserPosition(latitude, longitude, accuracy.takeIf { hasAccuracy() && it > 0f && it.isFinite() }, time)
        .takeIf(UserPosition::isValid)

    private companion object {
        const val TAG = "YamaBellLocation"
        const val CACHE_LIMIT_MS = 120_000L
        const val REQUEST_TIMEOUT_MS = 12_000L
        const val PRIMARY_TIMEOUT_MS = 5_000L
        fun elapsedMillis(start: Long) = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000L
    }
}

internal data class FixAttempt<T>(val value: T?, val timedOut: Boolean = false)

/** A provider's null result does not discard the other pending requests. */
internal suspend fun <T : Any> firstFix(providers: List<String>, timeoutMs: Long, request: suspend (String) -> T?): FixAttempt<T> {
    if (providers.isEmpty()) return FixAttempt(null)
    return withTimeoutOrNull(timeoutMs) {
        coroutineScope {
            val results = Channel<T?>(providers.size)
            val jobs = providers.map { provider -> launch { results.send(request(provider)) } }
            try {
                repeat(providers.size) {
                    results.receive()?.let { return@coroutineScope FixAttempt(it) }
                }
                FixAttempt<T>(null)
            } finally {
                jobs.forEach { it.cancel() }
                results.cancel()
            }
        }
    } ?: FixAttempt(null, timedOut = true)
}

private fun UserPosition.isValid() = latitude in -90.0..90.0 && longitude in -180.0..180.0 && recordedAt > 0L

internal fun keepPosition(context: Context, position: UserPosition) {
    context.getSharedPreferences("last_position", Context.MODE_PRIVATE).edit()
        .putLong("lat", position.latitude.toBits()).putLong("lon", position.longitude.toBits())
        .putFloat("accuracy", position.error ?: -1f).putLong("when", position.recordedAt).apply()
}

internal fun rememberedPosition(context: Context): UserPosition? {
    val prefs = context.getSharedPreferences("last_position", Context.MODE_PRIVATE)
    return UserPosition(
        Double.fromBits(prefs.getLong("lat", Double.NaN.toBits())), Double.fromBits(prefs.getLong("lon", Double.NaN.toBits())),
        prefs.getFloat("accuracy", -1f).takeIf { it > 0f && it.isFinite() }, prefs.getLong("when", 0L),
    ).takeIf(UserPosition::isValid)
}
