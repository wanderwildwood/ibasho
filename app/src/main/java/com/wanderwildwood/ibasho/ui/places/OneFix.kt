package com.wanderwildwood.ibasho.ui.places

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.permissions.LocationPermission
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * One place for this phone, asked for while someone waits on the place editor: GPS and network
 * listened to together, the first answer good enough taken, and everything stopped straight after.
 * Nothing keeps listening once the editor is left.
 */
internal object OneFix {

    /** A place this good ends the wait at once. */
    private const val GOOD_ENOUGH_M = 50f

    /** How long a fresh place is waited for before the newest known one is used. */
    private const val WAIT_MILLIS = 30_000L

    /** A known place older than this is not offered as "where I am now". */
    private const val RECENT_MILLIS = 30 * 60_000L

    sealed interface Result {
        data class Fresh(val lat: Double, val lon: Double, val accuracy: Float?) : Result
        data class Known(val lat: Double, val lon: Double, val millis: Long) : Result
        data object NoPermission : Result
        data object Nothing : Result
    }

    suspend fun get(context: Context): Result {
        if (!LocationPermission().isForegroundGranted(context)) return Result.NoPermission
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        // This call's own: a rough answer from an earlier wait, cut short when the editor was
        // left, was kept for the next one and shown as "just now" (hunt 7).
        val heard = Heard()
        val fresh = withTimeoutOrNull(WAIT_MILLIS) { listen(lm, heard) }
        if (fresh != null) {
            return Result.Fresh(fresh.latitude, fresh.longitude, if (fresh.hasAccuracy()) fresh.accuracy else null)
        }
        return known(context, lm, heard.best)
    }

    /** The best answer heard during one wait, kept when the wait runs out. */
    private class Heard {
        @Volatile
        var best: Location? = null
    }

    @SuppressLint("MissingPermission") // checked in get()
    private suspend fun listen(lm: LocationManager, heard: Heard): Location? {
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) return null
        return suspendCancellableCoroutine { cont ->
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    val b = heard.best
                    if (b == null || acc(location) < acc(b)) heard.best = location
                    // Network answers first and roughly; wait a little for GPS unless it is good.
                    val chosen = heard.best ?: return
                    if (acc(chosen) <= GOOD_ENOUGH_M && cont.isActive) {
                        lm.removeUpdates(this)
                        cont.resume(chosen)
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }
            for (p in providers) lm.requestLocationUpdates(p, 1_000L, 0f, listener, Looper.getMainLooper())
            // A timeout still hands over the best rough answer: get() reads it from [heard].
            cont.invokeOnCancellation { lm.removeUpdates(listener) }
        }
    }

    private fun acc(l: Location): Float = if (l.hasAccuracy()) l.accuracy else Float.MAX_VALUE

    @SuppressLint("MissingPermission")
    private fun known(context: Context, lm: LocationManager, rough: Location?): Result {
        val now = System.currentTimeMillis()
        val fromAndroid = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        val candidates = fromAndroid.map { Triple(it.latitude, it.longitude, it.time) } +
            listOfNotNull(rough?.let { Triple(it.latitude, it.longitude, heardAt(it.time, now)) }) +
            listOfNotNull(SettingsRepository.getInstance(context).getLastKnownLocation()?.let { Triple(it.lat, it.lon, it.timeMillis) })
        val newest = newest(now, candidates) ?: return Result.Nothing
        return Result.Known(newest.first, newest.second, newest.third)
    }

    /**
     * When a place heard during this wait was taken: its own time, never "now" (hunt 7). It was
     * heard within the last half minute, so a fix time ahead of the phone's clock counts as now.
     */
    internal fun heardAt(fixMillis: Long, nowMillis: Long): Long = minOf(fixMillis, nowMillis)

    /** The newest of [candidates] (lat, lon, millis) taken within the last half hour, if any. */
    internal fun newest(nowMillis: Long, candidates: List<Triple<Double, Double, Long>>): Triple<Double, Double, Long>? =
        candidates.filter { nowMillis - it.third in 0..RECENT_MILLIS }.maxByOrNull { it.third }
}
