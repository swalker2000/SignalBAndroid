package su.lpkm.signalb

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothSocket
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class ObdClient {
    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private val missing = mutableSetOf<String>()
    private var lastProbeAt = 0L

    val connected: Boolean
        get() = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    fun connect(adapter: BluetoothAdapter, address: String) {
        close()
        val device = adapter.getRemoteDevice(address)
        val created = device.createRfcommSocketToServiceRecord(SPP)
        adapter.cancelDiscovery()
        created.connect()
        socket = created
        input = created.inputStream
        output = created.outputStream
        command("ATZ")
        command("ATE0")
        command("ATL0")
        command("ATS0")
        command("ATH0")
        command("ATSP0")
        lastProbeAt = System.currentTimeMillis()
    }

    fun readSample(): Sample {
        if (System.currentTimeMillis() - lastProbeAt >= PROBE_MS) {
            missing.clear()
            lastProbeAt = System.currentTimeMillis()
        }
        return Sample(
            recordedAt = java.time.Instant.now().toString(),
            speed = bytes("010D", 1)?.let { it[0].toDouble() },
            rpm = bytes("010C", 2)?.let { ((it[0] * 256) + it[1]) / 4.0 },
            coolantTemp = bytes("0105", 1)?.let { it[0] - 40.0 },
            intakeTemp = bytes("010F", 1)?.let { it[0] - 40.0 },
            ambientTemp = bytes("0146", 1)?.let { it[0] - 40.0 },
            oilTemp = bytes("015C", 1)?.let { it[0] - 40.0 },
            throttle = bytes("0111", 1)?.let { it[0] * 100.0 / 255.0 },
            pedal = bytes("0149", 1)?.let { it[0] * 100.0 / 255.0 },
            fuelLevel = bytes("012F", 1)?.let { it[0] * 100.0 / 255.0 },
            engineLoad = bytes("0104", 1)?.let { it[0] * 100.0 / 255.0 },
            absLoad = bytes("0143", 2)?.let { ((it[0] * 256) + it[1]) * 100.0 / 255.0 },
            map = bytes("010B", 1)?.let { it[0].toDouble() },
            barometric = bytes("0133", 1)?.let { it[0].toDouble() },
            maf = bytes("0110", 2)?.let { ((it[0] * 256) + it[1]) / 100.0 },
            fuelRate = bytes("015E", 2)?.let { ((it[0] * 256) + it[1]) / 20.0 },
            timingAdvance = bytes("010E", 1)?.let { it[0] / 2.0 - 64.0 },
            runtime = bytes("011F", 2)?.let { ((it[0] * 256) + it[1]).toDouble() },
            voltage = bytes("0142", 2)?.let { ((it[0] * 256) + it[1]) / 1000.0 },
            obdAvailable = true,
        )
    }

    fun close() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        input = null
        output = null
        missing.clear()
        lastProbeAt = 0L
    }

    private fun bytes(code: String, count: Int): IntArray? {
        val data = pid(code) ?: return null
        if (data.size < count) {
            missing += code
            return null
        }
        return data
    }

    private fun pid(code: String): IntArray? {
        if (!connected || code in missing) return null
        val raw = command(code)
        if (!connected) return null
        val hex = raw.replace("[^0-9A-Fa-f]".toRegex(), "")
        val marker = "41" + code.substring(2)
        val index = hex.uppercase().indexOf(marker)
        if (index < 0) {
            missing += code
            return null
        }
        val data = hex.substring(index + marker.length)
        if (data.length < 2) {
            missing += code
            return null
        }
        val bytes = data.chunked(2).mapNotNull { it.toIntOrNull(16) }
        if (bytes.isEmpty()) {
            missing += code
            return null
        }
        return bytes.toIntArray()
    }

    private fun command(text: String): String {
        val out = output ?: error("Нет соединения с OBD")
        val inp = input ?: error("Нет соединения с OBD")
        out.write((text + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()
        val buffer = StringBuilder()
        val started = System.currentTimeMillis()
        while (System.currentTimeMillis() - started < 2_500) {
            if (inp.available() > 0) {
                val value = inp.read()
                if (value < 0) break
                val ch = value.toChar()
                if (ch == '>') break
                buffer.append(ch)
            } else {
                Thread.sleep(20)
            }
        }
        return buffer.toString()
    }

    companion object {
        val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val PROBE_MS = 5 * 60_000L
    }
}
