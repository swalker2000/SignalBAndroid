package su.lpkm.signalb

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val store by lazy { SettingsStore(this) }
    private val found = linkedMapOf<String, String>()
    private var scanning = false
    private var obdDialog: AlertDialog? = null
    private var obdLossAnnounced = false

    private val obdEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TelemetryService.ACTION_OBD) return
            val available = intent.getBooleanExtra(TelemetryService.EXTRA_AVAILABLE, true)
            showObdBanner(!available)
            if (!available) announceObdLoss()
            else {
                obdLossAnnounced = false
                obdDialog?.dismiss()
            }
        }
    }

    private val discovery = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    } ?: return
                    val name = device.name ?: device.address
                    found[device.address] = name
                    renderDevices()
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    scanning = false
                    status(R.id.settings_status, "Поиск завершён")
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<EditText>(R.id.login_server).setText(store.server.ifBlank { defaultServer() })
        findViewById<EditText>(R.id.login_name).setText(store.loginName)
        findViewById<Button>(R.id.enter).setOnClickListener { login() }
        findViewById<Button>(R.id.resolve).setOnClickListener { resolveVehicle() }
        findViewById<Button>(R.id.scan).setOnClickListener { scanObd() }
        findViewById<Button>(R.id.save).setOnClickListener { saveSettings() }
        showLogin()
        if (store.ready()) startTelemetry()
        requestNeededPermissions()
        showObdBanner(store.ready() && !store.obdAvailable)
    }

    override fun onResume() {
        super.onResume()
        findViewById<EditText>(R.id.login_password).setText("")
        showLogin()
        showObdBanner(store.ready() && !store.obdAvailable)
        if (store.ready() && !store.obdAvailable) announceObdLoss()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        val obdFilter = IntentFilter(TelemetryService.ACTION_OBD)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(discovery, filter, RECEIVER_NOT_EXPORTED)
            registerReceiver(obdEvents, obdFilter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(discovery, filter)
            registerReceiver(obdEvents, obdFilter)
        }
    }

    override fun onStop() {
        unregisterReceiver(discovery)
        unregisterReceiver(obdEvents)
        super.onStop()
    }

    private fun login() {
        val server = findViewById<EditText>(R.id.login_server).text.toString().trim()
        val login = findViewById<EditText>(R.id.login_name).text.toString().trim()
        val password = findViewById<EditText>(R.id.login_password).text.toString()
        if (server.isBlank()) {
            status(R.id.login_status, "Укажите адрес сервера")
            return
        }
        status(R.id.login_status, "Вхожу…")
        io.execute {
            try {
                val body = SignalApi(server).login(login, password)
                store.server = server
                store.loginName = login
                store.token = body.getString("token")
                main.post {
                    findViewById<EditText>(R.id.login_password).setText("")
                    showSettings()
                }
            } catch (error: Exception) {
                main.post { status(R.id.login_status, error.message ?: "Не вышло") }
            }
        }
    }

    private fun showLogin() {
        findViewById<View>(R.id.login).visibility = View.VISIBLE
        findViewById<View>(R.id.settings).visibility = View.GONE
        findViewById<EditText>(R.id.login_password).setText("")
        status(R.id.login_status, if (store.ready()) "Телеметрия собирается в фоне" else "")
    }

    private fun showSettings() {
        findViewById<View>(R.id.login).visibility = View.GONE
        findViewById<View>(R.id.settings).visibility = View.VISIBLE
        findViewById<EditText>(R.id.server).setText(store.server.ifBlank { defaultServer() })
        findViewById<EditText>(R.id.vehicle_id).setText(if (store.vehicleId > 0) store.vehicleId.toString() else "")
        findViewById<EditText>(R.id.auto_login).setText(store.autoLogin)
        findViewById<TextView>(R.id.vehicle_info).text = vehicleCaption()
        findViewById<TextView>(R.id.obd_status).text = obdCaption()
        status(R.id.settings_status, "")
        addPaired()
    }

    private fun resolveVehicle() {
        val server = findViewById<EditText>(R.id.server).text.toString().trim().ifBlank { defaultServer() }
        val idText = findViewById<EditText>(R.id.vehicle_id).text.toString().trim()
        val autoLogin = findViewById<EditText>(R.id.auto_login).text.toString().trim()
        status(R.id.settings_status, "Запрашиваю сервер…")
        io.execute {
            try {
                val api = SignalApi(server, store.token)
                val body = when {
                    autoLogin.isNotBlank() -> api.vehicleByLogin(autoLogin)
                    idText.isNotBlank() -> api.vehicle(idText.toLong())
                    else -> error("Укажите id или autoLogin")
                }
                store.server = server
                store.vehicleId = body.getLong("id")
                store.autoLogin = body.optString("autoLogin")
                store.brand = body.optString("brand")
                store.plate = body.optString("plate")
                main.post {
                    findViewById<EditText>(R.id.vehicle_id).setText(store.vehicleId.toString())
                    findViewById<EditText>(R.id.auto_login).setText(store.autoLogin)
                    findViewById<TextView>(R.id.vehicle_info).text = vehicleCaption()
                    status(R.id.settings_status, "Автомобиль получен с сервера")
                }
            } catch (error: Exception) {
                main.post { status(R.id.settings_status, error.message ?: "Не вышло") }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun scanObd() {
        requestNeededPermissions()
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null || !adapter.isEnabled) {
            status(R.id.settings_status, "Включите Bluetooth")
            return
        }
        addPaired()
        scanning = true
        adapter.startDiscovery()
        status(R.id.settings_status, "Ищу устройства…")
    }

    @SuppressLint("MissingPermission")
    private fun addPaired() {
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: return
        adapter.bondedDevices?.forEach { device ->
            found[device.address] = device.name ?: device.address
        }
        renderDevices()
    }

    private fun renderDevices() {
        val box = findViewById<LinearLayout>(R.id.devices)
        box.removeAllViews()
        found.forEach { (address, name) ->
            val button = Button(this).apply {
                text = "$name\n$address"
                setOnClickListener { connectObd(address, name) }
            }
            box.addView(button)
        }
    }

    private fun connectObd(address: String, name: String) {
        store.deviceAddress = address
        store.deviceName = name
        findViewById<TextView>(R.id.obd_status).text = obdCaption()
        status(R.id.settings_status, "Сканер выбран. Сохранение запустит сбор.")
    }

    private fun saveSettings() {
        val server = findViewById<EditText>(R.id.server).text.toString().trim()
        val idText = findViewById<EditText>(R.id.vehicle_id).text.toString().trim()
        val autoLogin = findViewById<EditText>(R.id.auto_login).text.toString().trim()
        if (server.isBlank()) {
            status(R.id.settings_status, "Укажите адрес сервера")
            return
        }
        status(R.id.settings_status, "Сохраняю…")
        io.execute {
            try {
                val api = SignalApi(server, store.token)
                val body = when {
                    autoLogin.isNotBlank() -> api.vehicleByLogin(autoLogin)
                    idText.isNotBlank() -> api.vehicle(idText.toLong())
                    else -> error("Укажите id или autoLogin")
                }
                store.server = server
                store.vehicleId = body.getLong("id")
                store.autoLogin = body.optString("autoLogin")
                store.brand = body.optString("brand")
                store.plate = body.optString("plate")
                store.configured = true
                main.post {
                    startTelemetry()
                    showLogin()
                }
            } catch (error: Exception) {
                main.post { status(R.id.settings_status, error.message ?: "Не вышло") }
            }
        }
    }

    private fun startTelemetry() {
        ContextCompat.startForegroundService(this, Intent(this, TelemetryService::class.java))
    }

    private fun vehicleCaption(): String {
        if (store.vehicleId <= 0) return "Марка и госномер придут с сервера"
        return "id ${store.vehicleId}: ${store.brand} ${store.plate}".trim()
    }

    private fun obdCaption(): String {
        return if (store.deviceAddress.isBlank()) "Сканер OBD не выбран"
        else "Сканер: ${store.deviceName} (${store.deviceAddress})"
    }

    private fun defaultServer(): String = "http://10.0.2.2:6070"

    private fun status(id: Int, text: String) {
        findViewById<TextView>(id).text = text
    }

    private fun requestNeededPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 31) {
            needed += Manifest.permission.BLUETOOTH_SCAN
            needed += Manifest.permission.BLUETOOTH_CONNECT
        }
        needed += Manifest.permission.ACCESS_FINE_LOCATION
        needed += Manifest.permission.ACCESS_COARSE_LOCATION
        if (Build.VERSION.SDK_INT >= 33) needed += Manifest.permission.POST_NOTIFICATIONS
        val missing = needed.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 7)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (store.ready()) startTelemetry()
    }

    private fun showObdBanner(lost: Boolean) {
        findViewById<TextView>(R.id.obd_banner).visibility = if (lost) View.VISIBLE else View.GONE
    }

    private fun announceObdLoss() {
        if (obdLossAnnounced) return
        obdLossAnnounced = true
        showObdLostDialog()
    }

    private fun showObdLostDialog() {
        if (isFinishing) return
        if (obdDialog?.isShowing == true) return
        obdDialog = AlertDialog.Builder(this)
            .setTitle("SignalB")
            .setMessage("Пропала связь с OBD-адаптером")
            .setPositiveButton("Понятно", null)
            .show()
    }
}
