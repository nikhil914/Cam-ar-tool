package com.realworldmagic.artoolbox.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

fun Context.hasCoarseLocation(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/**
 * Best-effort coarse location without Play Services: freshest last-known fix, else one network/passive fix.
 * City-level accuracy is plenty for the sun path and magnetic declination.
 */
@SuppressLint("MissingPermission")
suspend fun Context.coarseLocation(): Location? {
    if (!hasCoarseLocation()) return null
    val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = lm.getProviders(true)
    val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    if (last != null && System.currentTimeMillis() - last.time < 6 * 3_600_000L) return last
    val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
        .firstOrNull { it in providers } ?: return last
    val fresh = suspendCancellableCoroutine<Location?> { cont ->
        LocationManagerCompat.getCurrentLocation(
            lm, provider, null as android.os.CancellationSignal?, ContextCompat.getMainExecutor(this),
        ) { loc: Location? ->
            if (cont.isActive) cont.resume(loc)
        }
    }
    return fresh ?: last
}
