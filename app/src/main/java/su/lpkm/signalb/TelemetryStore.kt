package su.lpkm.signalb

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

class TelemetryStore(context: Context) : SQLiteOpenHelper(context, "telemetry.db", null, 5) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE samples (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              recorded_at TEXT NOT NULL,
              speed REAL,
              rpm REAL,
              coolant_temp REAL,
              intake_temp REAL,
              ambient_temp REAL,
              oil_temp REAL,
              throttle REAL,
              pedal REAL,
              fuel_level REAL,
              engine_load REAL,
              abs_load REAL,
              intake_map REAL,
              barometric REAL,
              maf REAL,
              fuel_rate REAL,
              timing_advance REAL,
              runtime REAL,
              voltage REAL,
              extra_json TEXT,
              latitude REAL,
              longitude REAL,
              obd_available INTEGER NOT NULL,
              uploaded INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE samples ADD COLUMN latitude REAL")
            db.execSQL("ALTER TABLE samples ADD COLUMN longitude REAL")
        }
        if (oldVersion < 3) {
            listOf(
                "ambient_temp", "oil_temp", "pedal", "abs_load", "intake_map",
                "barometric", "maf", "fuel_rate", "timing_advance", "runtime",
            ).forEach { column ->
                db.execSQL("ALTER TABLE samples ADD COLUMN $column REAL")
            }
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE samples ADD COLUMN extra_json TEXT")
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE samples ADD COLUMN uploaded INTEGER NOT NULL DEFAULT 0")
        }
    }

    fun add(sample: Sample) {
        writableDatabase.insert(
            "samples",
            null,
            ContentValues().apply {
                put("recorded_at", sample.recordedAt)
                put("speed", sample.value("speed"))
                put("rpm", sample.value("rpm"))
                put("coolant_temp", sample.value("coolantTemp"))
                put("intake_temp", sample.value("intakeTemp"))
                put("ambient_temp", sample.value("ambientTemp"))
                put("oil_temp", sample.value("oilTemp"))
                put("throttle", sample.value("throttle"))
                put("pedal", sample.value("pedal"))
                put("fuel_level", sample.value("fuelLevel"))
                put("engine_load", sample.value("engineLoad"))
                put("abs_load", sample.value("absLoad"))
                put("intake_map", sample.value("map"))
                put("barometric", sample.value("barometric"))
                put("maf", sample.value("maf"))
                put("fuel_rate", sample.value("fuelRate"))
                put("timing_advance", sample.value("timingAdvance"))
                put("runtime", sample.value("runtime"))
                put("voltage", sample.value("voltage"))
                put("extra_json", sample.extraJson())
                put("latitude", sample.latitude)
                put("longitude", sample.longitude)
                put("obd_available", if (sample.obdAvailable) 1 else 0)
                put("uploaded", 0)
            },
        )
        prune()
    }

    fun peek(limit: Int = 40): Pair<List<Long>, JSONArray> {
        val ids = mutableListOf<Long>()
        val array = JSONArray()
        readableDatabase.query(
            "samples",
            null,
            "uploaded = 0",
            null,
            null,
            null,
            "id ASC",
            limit.toString(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                ids += cursor.getLong(cursor.getColumnIndexOrThrow("id"))
                array.put(rowJson(cursor))
            }
        }
        return ids to array
    }

    fun delete(ids: List<Long>) {
        if (ids.isEmpty()) return
        writableDatabase.execSQL("UPDATE samples SET uploaded = 1 WHERE id IN (${ids.joinToString(",")})")
        prune()
    }

    fun history(since: Instant = Instant.now().minusSeconds(3600)): List<Sample> {
        val items = mutableListOf<Sample>()
        readableDatabase.query(
            "samples",
            null,
            "recorded_at >= ?",
            arrayOf(since.toString()),
            null,
            null,
            "recorded_at ASC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                items += rowSample(cursor)
            }
        }
        return items
    }

    fun latest(): Sample? {
        readableDatabase.query("samples", null, null, null, null, null, "id DESC", "1").use { cursor ->
            return if (cursor.moveToFirst()) rowSample(cursor) else null
        }
    }

    fun size(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM samples WHERE uploaded = 0", null).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    private fun prune() {
        val cutoff = Instant.now().minusSeconds(3600).toString()
        writableDatabase.delete("samples", "uploaded = 1 AND recorded_at < ?", arrayOf(cutoff))
    }

    private fun rowJson(cursor: android.database.Cursor): JSONObject {
        val item = JSONObject()
            .put("recordedAt", cursor.getString(cursor.getColumnIndexOrThrow("recorded_at")))
            .putOpt("speed", cursor.doubleOrNull("speed"))
            .putOpt("rpm", cursor.doubleOrNull("rpm"))
            .putOpt("coolantTemp", cursor.doubleOrNull("coolant_temp"))
            .putOpt("intakeTemp", cursor.doubleOrNull("intake_temp"))
            .putOpt("ambientTemp", cursor.doubleOrNull("ambient_temp"))
            .putOpt("oilTemp", cursor.doubleOrNull("oil_temp"))
            .putOpt("throttle", cursor.doubleOrNull("throttle"))
            .putOpt("pedal", cursor.doubleOrNull("pedal"))
            .putOpt("fuelLevel", cursor.doubleOrNull("fuel_level"))
            .putOpt("engineLoad", cursor.doubleOrNull("engine_load"))
            .putOpt("absLoad", cursor.doubleOrNull("abs_load"))
            .putOpt("map", cursor.doubleOrNull("intake_map"))
            .putOpt("barometric", cursor.doubleOrNull("barometric"))
            .putOpt("maf", cursor.doubleOrNull("maf"))
            .putOpt("fuelRate", cursor.doubleOrNull("fuel_rate"))
            .putOpt("timingAdvance", cursor.doubleOrNull("timing_advance"))
            .putOpt("runtime", cursor.doubleOrNull("runtime"))
            .putOpt("voltage", cursor.doubleOrNull("voltage"))
            .putOpt("latitude", cursor.doubleOrNull("latitude"))
            .putOpt("longitude", cursor.doubleOrNull("longitude"))
            .put("obdAvailable", cursor.getInt(cursor.getColumnIndexOrThrow("obd_available")) == 1)
        val extra = cursor.stringOrNull("extra_json")
        if (!extra.isNullOrBlank()) {
            val json = JSONObject(extra)
            json.keys().forEach { key -> item.put(key, json.get(key)) }
        }
        return item
    }

    private fun rowSample(cursor: android.database.Cursor): Sample {
        val json = rowJson(cursor)
        val values = linkedMapOf<String, Double>()
        json.keys().forEach { key ->
            if (key in setOf("recordedAt", "obdAvailable", "latitude", "longitude")) return@forEach
            val number = json.optDouble(key, Double.NaN)
            if (!number.isNaN()) values[key] = number
        }
        return Sample(
            recordedAt = json.optString("recordedAt"),
            values = values,
            latitude = cursor.doubleOrNull("latitude"),
            longitude = cursor.doubleOrNull("longitude"),
            obdAvailable = json.optBoolean("obdAvailable"),
        )
    }

    private fun android.database.Cursor.doubleOrNull(column: String): Double? {
        val index = getColumnIndex(column)
        if (index < 0 || isNull(index)) return null
        return getDouble(index)
    }

    private fun android.database.Cursor.stringOrNull(column: String): String? {
        val index = getColumnIndex(column)
        if (index < 0 || isNull(index)) return null
        return getString(index)
    }
}

data class Sample(
    val recordedAt: String,
    val values: Map<String, Double> = emptyMap(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val obdAvailable: Boolean = false,
) {
    fun value(key: String): Double? = values[key]

    fun extraJson(): String? {
        val extras = values.filterKeys { it !in COLUMN_KEYS }
        if (extras.isEmpty()) return null
        val json = JSONObject()
        extras.forEach { (key, value) -> json.put(key, value) }
        return json.toString()
    }

    fun copy(latitude: Double? = this.latitude, longitude: Double? = this.longitude) =
        Sample(recordedAt, values, latitude, longitude, obdAvailable)

    companion object {
        val COLUMN_KEYS = setOf(
            "speed", "rpm", "coolantTemp", "intakeTemp", "ambientTemp", "oilTemp",
            "throttle", "pedal", "fuelLevel", "engineLoad", "absLoad", "map",
            "barometric", "maf", "fuelRate", "timingAdvance", "runtime", "voltage",
        )
    }
}
