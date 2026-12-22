package su.lpkm.signalb

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("signalb", Context.MODE_PRIVATE)

    var server: String
        get() = prefs.getString("server", BuildConfig.DEFAULT_SERVER).orEmpty()
        set(value) { prefs.edit().putString("server", value.trim().trimEnd('/')).apply() }

    var token: String
        get() = prefs.getString("token", "").orEmpty()
        set(value) { prefs.edit().putString("token", value).apply() }

    var settingsSession: Boolean
        get() = prefs.getBoolean("settingsSession", false)
        set(value) { prefs.edit().putBoolean("settingsSession", value).apply() }

    var loginName: String
        get() = prefs.getString("login", "").orEmpty()
        set(value) { prefs.edit().putString("login", value).apply() }

    var password: String
        get() = prefs.getString("password", "").orEmpty()
        set(value) { prefs.edit().putString("password", value).apply() }

    var vehicleId: Long
        get() = prefs.getLong("vehicleId", 0L)
        set(value) { prefs.edit().putLong("vehicleId", value).apply() }

    var autoLogin: String
        get() = prefs.getString("autoLogin", "").orEmpty()
        set(value) { prefs.edit().putString("autoLogin", value).apply() }

    var brand: String
        get() = prefs.getString("brand", "").orEmpty()
        set(value) { prefs.edit().putString("brand", value).apply() }

    var model: String
        get() = prefs.getString("model", "").orEmpty()
        set(value) { prefs.edit().putString("model", value).apply() }

    var parametersJson: String
        get() = prefs.getString("parametersJson", "").orEmpty()
        set(value) { prefs.edit().putString("parametersJson", value).apply() }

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

    var serviceMode: Boolean
        get() = prefs.getBoolean("serviceMode", false)
        set(value) {
            prefs.edit().putBoolean("serviceMode", value).apply()
            if (!value) password = ""
        }

    var collectionEnabled: Boolean
        get() = prefs.getBoolean("collectionEnabled", true)
        set(value) { prefs.edit().putBoolean("collectionEnabled", value).apply() }

    var serverAvailable: Boolean
        get() = prefs.getBoolean("serverAvailable", false)
        set(value) { prefs.edit().putBoolean("serverAvailable", value).apply() }

    var lastServerAt: Long
        get() = prefs.getLong("lastServerAt", 0L)
        set(value) { prefs.edit().putLong("lastServerAt", value).apply() }

    var uploadBatchSize: Int
        get() = prefs.getInt("uploadBatchSize", DEFAULT_BATCH).coerceIn(1, 200)
        set(value) { prefs.edit().putInt("uploadBatchSize", value.coerceIn(1, 200)).apply() }

    var uploadIntervalSeconds: Int
        get() = prefs.getInt("uploadIntervalSeconds", DEFAULT_INTERVAL).coerceIn(30, 86_400)
        set(value) { prefs.edit().putInt("uploadIntervalSeconds", value.coerceIn(30, 86_400)).apply() }

    var lastUploadAttemptAt: Long
        get() = prefs.getLong("lastUploadAttemptAt", 0L)
        set(value) { prefs.edit().putLong("lastUploadAttemptAt", value).apply() }

    fun ready(): Boolean = configured && token.isNotBlank() && server.isNotBlank() && vehicleId > 0

    fun collecting(): Boolean = ready() && (!serviceMode || collectionEnabled)

    fun applyVehicle(body: org.json.JSONObject) {
        vehicleId = body.getLong("id")
        autoLogin = body.optString("autoLogin")
        brand = body.optString("brand")
        model = body.optString("model")
        plate = body.optString("plate")
        parametersJson = body.optJSONArray("parameters")?.toString().orEmpty()
        if (body.has("uploadBatchSize") && !body.isNull("uploadBatchSize")) {
            uploadBatchSize = body.optInt("uploadBatchSize", DEFAULT_BATCH)
        }
        if (body.has("uploadIntervalSeconds") && !body.isNull("uploadIntervalSeconds")) {
            uploadIntervalSeconds = body.optInt("uploadIntervalSeconds", DEFAULT_INTERVAL)
        }
    }

    fun parameters(): List<ObdParam> {
        val raw = parametersJson
        if (raw.isBlank()) return emptyList()
        val array = org.json.JSONArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val command = item.optString("command")
            if (command.isBlank()) return@mapNotNull null
            ObdParam(
                key = item.optString("key"),
                command = command,
                header = item.optString("header"),
                formula = item.optString("formula").ifBlank { "A" },
                minBytes = item.optInt("minBytes", 1),
            )
        }
    }

    fun metrics(): List<MetricInfo> {
        val raw = parametersJson
        if (raw.isBlank()) return emptyList()
        val array = org.json.JSONArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val key = item.optString("key")
            if (key.isBlank()) return@mapNotNull null
            MetricInfo(
                key = key,
                title = item.optString("title").ifBlank { key },
                unit = item.optString("unit"),
            )
        }
    }

    fun markServer(ok: Boolean) {
        serverAvailable = ok
        if (ok) lastServerAt = System.currentTimeMillis()
    }

    companion object {
        const val DEFAULT_BATCH = 40
        const val DEFAULT_INTERVAL = 300
    }
}

data class MetricInfo(
    val key: String,
    val title: String,
    val unit: String,
)
