package su.lpkm.signalb

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("signalb", Context.MODE_PRIVATE)

    var server: String
        get() = prefs.getString("server", "http://10.0.2.2:6070").orEmpty()
        set(value) { prefs.edit().putString("server", value.trim().trimEnd('/')).apply() }

    var token: String
        get() = prefs.getString("token", "").orEmpty()
        set(value) { prefs.edit().putString("token", value).apply() }

    var loginName: String
        get() = prefs.getString("login", "").orEmpty()
        set(value) { prefs.edit().putString("login", value).apply() }

    var vehicleId: Long
        get() = prefs.getLong("vehicleId", 0L)
        set(value) { prefs.edit().putLong("vehicleId", value).apply() }

    var autoLogin: String
        get() = prefs.getString("autoLogin", "").orEmpty()
        set(value) { prefs.edit().putString("autoLogin", value).apply() }

    var brand: String
        get() = prefs.getString("brand", "").orEmpty()
        set(value) { prefs.edit().putString("brand", value).apply() }

    var plate: String
        get() = prefs.getString("plate", "").orEmpty()
        set(value) { prefs.edit().putString("plate", value).apply() }

    var deviceAddress: String
        get() = prefs.getString("deviceAddress", "").orEmpty()
        set(value) { prefs.edit().putString("deviceAddress", value).apply() }

    var deviceName: String
        get() = prefs.getString("deviceName", "").orEmpty()
        set(value) { prefs.edit().putString("deviceName", value).apply() }

    var configured: Boolean
        get() = prefs.getBoolean("configured", false)
        set(value) { prefs.edit().putBoolean("configured", value).apply() }

    var obdAvailable: Boolean
        get() = prefs.getBoolean("obdAvailable", true)
        set(value) { prefs.edit().putBoolean("obdAvailable", value).apply() }

    fun ready(): Boolean = configured && token.isNotBlank() && server.isNotBlank() && vehicleId > 0
}
