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
        val fresh = withTimeoutOrNull(WAIT_MILLIS) { listen(lm) }
        if (fresh != null) {
            return Result.Fresh(fresh.latitude, fresh.longitude, if (fresh.hasAccuracy()) fresh.accuracy else null)
        }
        return known(context, lm)
    }

    @SuppressLint("MissingPermission") // checked in get()
    private suspend fun listen(lm: LocationManager): Location? {
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) return null
        return suspendCancellableCoroutine { cont ->
            var best: Location? = null
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    val b = best
                    if (b == null || acc(location) < acc(b)) best = location
                    // Network answers first and roughly; wait a little for GPS unless it is good.
                    val chosen = best ?: return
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
            cont.invokeOnCancellation {
                lm.removeUpdates(listener)
                // A timeout still hands over the best rough answer, through known() below.
                best?.let { lastRough = it }
            }
        }
    }

    /** The best answer heard before the wait ran out, if any. */
    @Volatile
    private var lastRough: Location? = null

    private fun acc(l: Location): Float = if (l.hasAccuracy()) l.accuracy else Float.MAX_VALUE

    @SuppressLint("MissingPermission")
    private fun known(context: Context, lm: LocationManager): Result {
        val now = System.currentTimeMillis()
        val rough = lastRough?.also { lastRough = null }
        val fromAndroid = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        val candidates = fromAndroid.map { Triple(it.latitude, it.longitude, it.time) } +
            listOfNotNull(rough?.let { Triple(it.latitude, it.longitude, now) }) +
            listOfNotNull(SettingsRepository.getInstance(context).getLastKnownLocation()?.let { Triple(it.lat, it.lon, it.timeMillis) })
        val newest = candidates.filter { now - it.third in 0..RECENT_MILLIS }.maxByOrNull { it.third }
            ?: return Result.Nothing
        return Result.Known(newest.first, newest.second, newest.third)
    }
}
