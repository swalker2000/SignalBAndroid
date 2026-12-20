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
    private var currentHeader = ""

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
        currentHeader = ""
    }

    fun readSample(params: List<ObdParam>): Sample {
        if (System.currentTimeMillis() - lastProbeAt >= PROBE_MS) {
            missing.clear()
            lastProbeAt = System.currentTimeMillis()
        }
        val values = linkedMapOf<String, Double>()
        val selected = params.ifEmpty { DEFAULT_PARAMS }
        for (param in selected) {
            if (param.command.isBlank()) continue
            val data = bytes(param) ?: continue
            val value = ObdFormula.evaluate(param.formula, data) ?: continue
            values[param.key] = value
        }
        return Sample(
            recordedAt = java.time.Instant.now().toString(),
            values = values,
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
        currentHeader = ""
    }

    private fun bytes(param: ObdParam): IntArray? {
        val data = pid(param) ?: return null
        if (data.size < param.minBytes) {
            missing += param.command
            return null
        }
        return data
    }

    private fun pid(param: ObdParam): IntArray? {
        val code = param.command
        if (!connected || code in missing) return null
        applyHeader(param.header)
        val raw = command(code)
        if (!connected) return null
        val hex = raw.replace("[^0-9A-Fa-f]".toRegex(), "")
        val marker = responseMarker(code)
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

    private fun applyHeader(header: String) {
        val next = header.trim().uppercase()
        if (next == currentHeader) return
        if (next.isBlank()) command("ATAR")
        else command("ATSH$next")
        currentHeader = next
    }

    private fun responseMarker(code: String): String {
        val clean = code.uppercase()
        if (clean.length < 2) return clean
        val mode = clean.substring(0, 2).toIntOrNull(16) ?: return "41" + clean.substring(2)
        val reply = (mode + 0x40).toString(16).uppercase().padStart(2, '0')
        return reply + clean.substring(2)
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
        val DEFAULT_PARAMS = listOf(
            ObdParam("speed", "010D", "", "A", 1),
            ObdParam("rpm", "010C", "", "(A*256+B)/4", 2),
            ObdParam("coolantTemp", "0105", "", "A-40", 1),
            ObdParam("intakeTemp", "010F", "", "A-40", 1),
            ObdParam("ambientTemp", "0146", "", "A-40", 1),
            ObdParam("oilTemp", "015C", "", "A-40", 1),
            ObdParam("throttle", "0111", "", "A*100/255", 1),
            ObdParam("pedal", "0149", "", "A*100/255", 1),
            ObdParam("fuelLevel", "012F", "", "A*100/255", 1),
            ObdParam("engineLoad", "0104", "", "A*100/255", 1),
            ObdParam("absLoad", "0143", "", "((A*256)+B)*100/255", 2),
            ObdParam("map", "010B", "", "A", 1),
            ObdParam("barometric", "0133", "", "A", 1),
            ObdParam("maf", "0110", "", "(A*256+B)/100", 2),
            ObdParam("fuelRate", "015E", "", "(A*256+B)/20", 2),
            ObdParam("timingAdvance", "010E", "", "A/2-64", 1),
            ObdParam("runtime", "011F", "", "A*256+B", 2),
            ObdParam("voltage", "0142", "", "(A*256+B)/1000", 2),
        )
    }
}
