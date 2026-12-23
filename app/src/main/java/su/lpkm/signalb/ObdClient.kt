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
    private val noDataFails = mutableMapOf<String, Int>()
    private var lastProbeAt = 0L
    private var probeIntervalMs = FIRST_PROBE_MS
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
        command("ATZ", INIT_TIMEOUT_MS)
        command("ATE0", INIT_TIMEOUT_MS)
        command("ATL0", INIT_TIMEOUT_MS)
        command("ATS0", INIT_TIMEOUT_MS)
        command("ATH0", INIT_TIMEOUT_MS)
        command("ATSP0", INIT_TIMEOUT_MS)
        currentHeader = ""
        warmupBus()
        missing.clear()
        noDataFails.clear()
        lastProbeAt = System.currentTimeMillis()
        probeIntervalMs = FIRST_PROBE_MS
    }

    fun readSample(params: List<ObdParam>): Sample {
        if (System.currentTimeMillis() - lastProbeAt >= probeIntervalMs) {
            missing.clear()
            noDataFails.clear()
            lastProbeAt = System.currentTimeMillis()
            probeIntervalMs = PROBE_MS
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
        noDataFails.clear()
        lastProbeAt = 0L
        probeIntervalMs = FIRST_PROBE_MS
        currentHeader = ""
    }

    private fun warmupBus() {
        drainInput()
        repeat(WARMUP_ATTEMPTS) {
            val reply = command("0100", INIT_TIMEOUT_MS)
            val compact = compact(reply.text)
            if (reply.complete && (compact.contains("4100") || compact.contains("NODATA"))) return
            Thread.sleep(200)
        }
    }

    private fun bytes(param: ObdParam): IntArray? {
        val data = pid(param) ?: return null
        if (data.size < param.minBytes) {
            noteTransient(param.command)
            return null
        }
        return data
    }

    private fun pid(param: ObdParam): IntArray? {
        val code = param.command
        if (!connected || code in missing) return null
        applyHeader(param.header)
        val reply = command(code)
        if (!connected) return null
        val parsed = parsePid(reply, code)
        return when (parsed.outcome) {
            PidOutcome.OK -> {
                noDataFails.remove(code)
                missing.remove(code)
                parsed.bytes
            }
            PidOutcome.NO_DATA -> {
                noteNoData(code)
                null
            }
            PidOutcome.TRANSIENT -> {
                noteTransient(code)
                null
            }
        }
    }

    private fun parsePid(reply: ElmReply, code: String): ParsedPid {
        if (!reply.complete) return ParsedPid(PidOutcome.TRANSIENT)
        val hex = reply.text.replace("[^0-9A-Fa-f]".toRegex(), "")
        val marker = responseMarker(code)
        val index = hex.uppercase().indexOf(marker)
        if (index >= 0) {
            val data = hex.substring(index + marker.length)
            val bytes = data.chunked(2).mapNotNull { it.toIntOrNull(16) }
            if (data.length >= 2 && bytes.isNotEmpty()) {
                return ParsedPid(PidOutcome.OK, bytes.toIntArray())
            }
        }
        val compact = compact(reply.text)
        if (compact.contains("NODATA") || compact.contains("?")) {
            return ParsedPid(PidOutcome.NO_DATA)
        }
        return ParsedPid(PidOutcome.TRANSIENT)
    }

    private fun noteNoData(code: String) {
        val fails = (noDataFails[code] ?: 0) + 1
        noDataFails[code] = fails
        if (fails >= FAIL_THRESHOLD) missing += code
    }

    private fun noteTransient(code: String) {
        noDataFails.remove(code)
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

    private fun command(text: String, timeoutMs: Long = CMD_TIMEOUT_MS): ElmReply {
        val out = output ?: error("Нет соединения с OBD")
        val inp = input ?: error("Нет соединения с OBD")
        drainInput()
        out.write((text + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()
        val buffer = StringBuilder()
        val started = System.currentTimeMillis()
        var complete = false
        while (System.currentTimeMillis() - started < timeoutMs) {
            if (inp.available() > 0) {
                val value = inp.read()
                if (value < 0) break
                val ch = value.toChar()
                if (ch == '>') {
                    complete = true
                    break
                }
                buffer.append(ch)
            } else {
                Thread.sleep(20)
            }
        }
        if (!complete) resync(inp)
        return ElmReply(buffer.toString(), complete)
    }

    private fun resync(inp: InputStream) {
        val started = System.currentTimeMillis()
        while (System.currentTimeMillis() - started < RESYNC_TIMEOUT_MS) {
            if (inp.available() > 0) {
                val value = inp.read()
                if (value < 0 || value.toChar() == '>') break
            } else {
                Thread.sleep(20)
            }
        }
        drainInput()
    }

    private fun drainInput() {
        val inp = input ?: return
        while (inp.available() > 0) {
            if (inp.read() < 0) break
        }
    }

    private fun compact(raw: String): String =
        raw.uppercase().replace(" ", "").replace("\r", "").replace("\n", "")

    private data class ElmReply(val text: String, val complete: Boolean)

    private data class ParsedPid(val outcome: PidOutcome, val bytes: IntArray? = null)

    private enum class PidOutcome { OK, NO_DATA, TRANSIENT }

    companion object {
        val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CMD_TIMEOUT_MS = 2_500L
        private const val INIT_TIMEOUT_MS = 5_000L
        private const val RESYNC_TIMEOUT_MS = 1_500L
        private const val FIRST_PROBE_MS = 10_000L
        private const val PROBE_MS = 5 * 60_000L
        private const val FAIL_THRESHOLD = 3
        private const val WARMUP_ATTEMPTS = 4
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
