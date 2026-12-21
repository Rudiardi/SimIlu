package br.com.similu.gps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * Measures the walked path between two poles, not the straight-line displacement.
 * Low-accuracy fixes, tiny GPS jitter and implausible jumps are discarded.
 */
class GpsDistanceTracker(
    context: Context,
    private val onDistanceChanged: (Double) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var previous: Location? = null
    private var totalMeters = 0.0
    var isMeasuring: Boolean = false
        private set

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (!isMeasuring) return
            if (location.hasAccuracy() && location.accuracy > 20f) return
            val old = previous
            if (old == null) {
                previous = location
                return
            }
            val segment = old.distanceTo(location).toDouble()
            val elapsed = ((location.time - old.time).coerceAtLeast(1L)) / 1000.0
            // Reject GPS jitter and jumps inconsistent with a person walking.
            if (segment < 1.2) return
            if (segment / elapsed > 3.5 || segment > 25.0) {
                previous = location
                return
            }
            totalMeters += segment
            previous = location
            onDistanceChanged(totalMeters)
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) onError("Ative o GPS para continuar a medição.")
        }
    }

    fun start() {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            onError("Permissão de localização não concedida.")
            return
        }
        stop()
        totalMeters = 0.0
        previous = null
        try {
            if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                onError("Ative a localização/GPS do celular.")
                return
            }
            isMeasuring = true
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, listener, Looper.getMainLooper())
            onDistanceChanged(0.0)
        } catch (e: SecurityException) {
            isMeasuring = false
            onError("Sem permissão para acessar o GPS.")
        } catch (e: Exception) {
            isMeasuring = false
            onError("Não foi possível iniciar o GPS: ${e.message ?: "erro desconhecido"}")
        }
    }

    fun stop(): Double {
        if (isMeasuring) manager.removeUpdates(listener)
        isMeasuring = false
        return totalMeters
    }
}
