package su.lpkm.signalb

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat

class GpsTracker(private val context: Context) : LocationListener {
    @Volatile var latitude: Double? = null
        private set
    @Volatile var longitude: Double? = null
        private set

    private val manager by lazy { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }

    @SuppressLint("MissingPermission")
    fun start() {
        if (!hasPermission()) return
        apply(lastKnown())
        try {
            if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2_000L, 0f, this, Looper.getMainLooper())
            }
        } catch (_: Exception) {
        }
        try {
            if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5_000L, 0f, this, Looper.getMainLooper())
            }
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            manager.removeUpdates(this)
        } catch (_: Exception) {
        }
    }

    fun hasPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    override fun onLocationChanged(location: Location) {
        apply(location)
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    override fun onProviderEnabled(provider: String) = Unit

    override fun onProviderDisabled(provider: String) = Unit

    @SuppressLint("MissingPermission")
    private fun lastKnown(): Location? {
        if (!hasPermission()) return null
        return try {
            manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) {
            null
        }
    }

    private fun apply(location: Location?) {
        if (location == null) return
        latitude = location.latitude
        longitude = location.longitude
    }
}
