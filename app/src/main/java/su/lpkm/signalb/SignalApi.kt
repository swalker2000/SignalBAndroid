package su.lpkm.signalb

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class SignalApi(private val server: String, private val token: String = "") {
    fun login(login: String, password: String): JSONObject =
        request("POST", "/api/device/auth", JSONObject().put("login", login).put("password", password), auth = false)

    fun vehicle(id: Long): JSONObject = request("GET", "/api/device/vehicles/$id")

    fun vehicleByLogin(autoLogin: String): JSONObject =
        request("GET", "/api/device/vehicles/by-login/${java.net.URLEncoder.encode(autoLogin, "UTF-8")}")

    fun telemetry(
        vehicleId: Long,
        obdAvailable: Boolean,
        samples: JSONArray,
        latitude: Double? = null,
        longitude: Double? = null,
    ): JSONObject =
        request(
            "POST",
            "/api/device/telemetry",
            JSONObject()
                .put("vehicleId", vehicleId)
                .put("obdAvailable", obdAvailable)
                .putOpt("latitude", latitude)
                .putOpt("longitude", longitude)
                .put("samples", samples),
        )

    fun status(
        vehicleId: Long,
        obdAvailable: Boolean,
        latitude: Double? = null,
        longitude: Double? = null,
    ): JSONObject =
        request(
            "POST",
            "/api/device/status",
            JSONObject()
                .put("vehicleId", vehicleId)
                .put("obdAvailable", obdAvailable)
                .putOpt("latitude", latitude)
                .putOpt("longitude", longitude),
        )

    private fun request(method: String, path: String, body: JSONObject? = null, auth: Boolean = true): JSONObject {
        val connection = (URL(server.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            if (auth && token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
        }
        val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
        val json = if (text.isBlank()) JSONObject() else JSONObject(text)
        if (connection.responseCode !in 200..299) {
            throw IllegalStateException(json.optString("error", "Ошибка сервера ${connection.responseCode}"))
        }
        return json
    }
}
