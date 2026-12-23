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

    var appMode: AppMode
        get() {
            val raw = prefs.getString("appMode", null)
            if (!raw.isNullOrBlank()) {
                return AppMode.entries.find { it.name == raw } ?: AppMode.LIMITED
            }
            return if (prefs.getBoolean("serviceMode", false)) AppMode.SERVICE else AppMode.LIMITED
        }
        set(value) {
            prefs.edit()
                .putString("appMode", value.name)
                .putBoolean("serviceMode", value == AppMode.SERVICE)
                .apply()
            if (value != AppMode.SERVICE) password = ""
        }

    var serviceMode: Boolean
        get() = appMode == AppMode.SERVICE
        set(value) {
            appMode = if (value) AppMode.SERVICE else AppMode.LIMITED
        }

    var panelMode: Boolean
        get() = appMode == AppMode.PANEL
        set(value) {
            appMode = if (value) AppMode.PANEL else AppMode.LIMITED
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

    fun collectionSwitchAvailable(): Boolean = appMode != AppMode.LIMITED

    fun collecting(): Boolean = ready() && (!collectionSwitchAvailable() || collectionEnabled)

    var dashParams: List<String>
        get() {
            val raw = prefs.getString("dash_params", null)
            if (raw.isNullOrBlank()) return DEFAULT_DASH_PARAMS
            return raw.split(',').map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { DEFAULT_DASH_PARAMS }
        }
        set(value) {
            val keys = value.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            prefs.edit().putString("dash_params", keys.joinToString(",")).apply()
        }

    var dashIntervalSec: Int
        get() = prefs.getInt("dash_interval_sec", DEFAULT_DASH_INTERVAL).let { value ->
            if (value in DASH_INTERVALS) value else DEFAULT_DASH_INTERVAL
        }
        set(value) {
            prefs.edit().putInt("dash_interval_sec", if (value in DASH_INTERVALS) value else DEFAULT_DASH_INTERVAL).apply()
        }

    var dashTheme: String
        get() = prefs.getString("dash_theme", DEFAULT_DASH_THEME).orEmpty().ifBlank { DEFAULT_DASH_THEME }
        set(value) { prefs.edit().putString("dash_theme", value.ifBlank { DEFAULT_DASH_THEME }).apply() }

    var dashOrientation: String
        get() = prefs.getString("dash_orientation", DEFAULT_DASH_ORIENTATION).orEmpty().ifBlank { DEFAULT_DASH_ORIENTATION }
        set(value) {
            prefs.edit().putString("dash_orientation", value.ifBlank { DEFAULT_DASH_ORIENTATION }).apply()
        }

    fun dashMetrics(): List<MetricInfo> {
        val available = metrics().ifEmpty { BUILTIN_DASH_METRICS }
        val selected = dashParams
        val byKey = available.associateBy { it.key }
        val ordered = selected.mapNotNull { byKey[it] }
        return ordered.ifEmpty { available.take(1) }
    }

    fun dashChoices(): List<MetricInfo> {
        val fromVehicle = metrics()
        if (fromVehicle.isNotEmpty()) return fromVehicle
        return BUILTIN_DASH_METRICS
    }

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
        const val DEFAULT_DASH_INTERVAL = 300
        const val DEFAULT_DASH_THEME = "blue"
        const val DEFAULT_DASH_ORIENTATION = "auto"
        val DASH_INTERVALS = listOf(30, 60, 300, 900, 3600)
        val DEFAULT_DASH_PARAMS = listOf("rpm", "speed", "maf", "coolantTemp", "engineLoad", "voltage")
        val BUILTIN_DASH_METRICS = listOf(
            MetricInfo("rpm", "Обороты", "об/мин"),
            MetricInfo("speed", "Скорость", "км/ч"),
            MetricInfo("maf", "Расход воздуха", "г/с"),
            MetricInfo("coolantTemp", "Температура ОЖ", "°C"),
            MetricInfo("engineLoad", "Нагрузка", "%"),
            MetricInfo("voltage", "Напряжение", "В"),
            MetricInfo("intakeTemp", "Температура впуска", "°C"),
            MetricInfo("ambientTemp", "Температура воздуха", "°C"),
            MetricInfo("oilTemp", "Температура масла", "°C"),
            MetricInfo("throttle", "Дроссель", "%"),
            MetricInfo("pedal", "Педаль", "%"),
            MetricInfo("fuelLevel", "Топливо", "%"),
            MetricInfo("absLoad", "Абс. нагрузка", "%"),
            MetricInfo("map", "Давление впуска", "кПа"),
            MetricInfo("barometric", "Атм. давление", "кПа"),
            MetricInfo("fuelRate", "Расход топлива", "л/ч"),
            MetricInfo("timingAdvance", "Опережение", "°"),
            MetricInfo("runtime", "Время работы", "с"),
        )
    }
}

enum class AppMode {
    SERVICE,
    LIMITED,
    PANEL,
}

data class MetricInfo(
    val key: String,
    val title: String,
    val unit: String,
)
