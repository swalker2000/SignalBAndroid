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
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

class SettingsActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val store by lazy { SettingsStore(this) }
    private val found = linkedMapOf<String, String>()
    private var scanning = false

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
                    if (!loggedIn()) return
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
        setContentView(R.layout.activity_settings)
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.enter).setOnClickListener { login() }
        findViewById<Button>(R.id.resolve).setOnClickListener { resolveVehicle() }
        findViewById<Button>(R.id.scan).setOnClickListener { scanObd() }
        findViewById<Button>(R.id.save).setOnClickListener { saveSettings() }
        findViewById<SwitchCompat>(R.id.service_mode).setOnCheckedChangeListener { _, checked ->
            if (!loggedIn()) {
                findViewById<SwitchCompat>(R.id.service_mode).isChecked = store.serviceMode
                return@setOnCheckedChangeListener
            }
            store.serviceMode = checked
            if (checked) {
                val typed = findViewById<EditText>(R.id.login_password).text.toString()
                if (typed.isNotBlank()) store.password = typed
            } else {
                store.collectionEnabled = true
                findViewById<EditText>(R.id.login_password).setText("")
            }
            if (store.collecting()) TelemetryService.startIfNeeded(this)
            else TelemetryService.stop(this)
        }
        bindForm()
        applyAccess()
        requestNeededPermissions()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(discovery, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(discovery, filter)
    }

    override fun onStop() {
        unregisterReceiver(discovery)
        super.onStop()
    }

    private fun bindForm() {
        findViewById<SwitchCompat>(R.id.service_mode).isChecked = store.serviceMode
        findViewById<EditText>(R.id.server).setText(store.server.ifBlank { defaultServer() })
        findViewById<EditText>(R.id.login_name).setText(store.loginName)
        findViewById<EditText>(R.id.login_password).setText(if (store.serviceMode) store.password else "")
        findViewById<EditText>(R.id.vehicle_id).setText(if (store.vehicleId > 0) store.vehicleId.toString() else "")
        findViewById<EditText>(R.id.auto_login).setText(store.autoLogin)
        findViewById<TextView>(R.id.vehicle_info).text = vehicleCaption()
        findViewById<TextView>(R.id.obd_device).text = obdCaption()
        if (loggedIn()) addPaired()
    }

    private fun loggedIn(): Boolean = store.settingsSession && store.token.isNotBlank()

    override fun finish() {
        store.settingsSession = false
        if (!store.serviceMode) store.password = ""
        super.finish()
    }

    private fun applyAccess() {
        val unlocked = loggedIn()
        val visibility = if (unlocked) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.settings_lock_hint).visibility = if (unlocked) View.GONE else View.VISIBLE
        findViewById<View>(R.id.service_mode_panel).visibility = visibility
        findViewById<View>(R.id.vehicle_panel).visibility = visibility
        findViewById<SwitchCompat>(R.id.service_mode).isEnabled = unlocked
        findViewById<EditText>(R.id.vehicle_id).isEnabled = unlocked
        findViewById<EditText>(R.id.auto_login).isEnabled = unlocked
        findViewById<Button>(R.id.resolve).isEnabled = unlocked
        findViewById<Button>(R.id.scan).isEnabled = unlocked
        findViewById<Button>(R.id.save).isEnabled = unlocked
        if (unlocked) addPaired()
        else findViewById<LinearLayout>(R.id.devices).removeAllViews()
    }

    private fun login() {
        val server = findViewById<EditText>(R.id.server).text.toString().trim()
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
                store.password = if (store.serviceMode) password else ""
                store.markServer(true)
                main.post {
                    if (isFinishing) return@post
                    store.settingsSession = true
                    if (!store.serviceMode) findViewById<EditText>(R.id.login_password).setText("")
                    status(R.id.login_status, "Вход выполнен")
                    applyAccess()
                }
            } catch (error: Exception) {
                store.markServer(false)
                main.post { status(R.id.login_status, error.message ?: "Не вышло") }
            }
        }
    }

    private fun resolveVehicle() {
        val server = findViewById<EditText>(R.id.server).text.toString().trim().ifBlank { defaultServer() }
        val idText = findViewById<EditText>(R.id.vehicle_id).text.toString().trim()
        val autoLogin = findViewById<EditText>(R.id.auto_login).text.toString().trim()
        if (!loggedIn()) {
            status(R.id.settings_status, "Сначала войдите на сервер")
            return
        }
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
                store.applyVehicle(body)
                store.markServer(true)
                main.post {
                    findViewById<EditText>(R.id.vehicle_id).setText(store.vehicleId.toString())
                    findViewById<EditText>(R.id.auto_login).setText(store.autoLogin)
                    findViewById<TextView>(R.id.vehicle_info).text = vehicleCaption()
                    status(R.id.settings_status, "Автомобиль получен с сервера")
                }
            } catch (error: Exception) {
                store.markServer(false)
                main.post { status(R.id.settings_status, error.message ?: "Не вышло") }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun scanObd() {
        if (!loggedIn()) {
            status(R.id.settings_status, "Сначала войдите на сервер")
            return
        }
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
        if (!loggedIn()) return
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
        if (!loggedIn()) {
            status(R.id.settings_status, "Сначала войдите на сервер")
            return
        }
        store.deviceAddress = address
        store.deviceName = name
        findViewById<TextView>(R.id.obd_device).text = obdCaption()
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
        if (!loggedIn()) {
            status(R.id.settings_status, "Сначала войдите на сервер")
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
                store.applyVehicle(body)
                store.configured = true
                store.markServer(true)
                if (store.serviceMode) {
                    val typed = findViewById<EditText>(R.id.login_password).text.toString()
                    if (typed.isNotBlank()) store.password = typed
                }
                main.post {
                    TelemetryService.startIfNeeded(this)
                    bindForm()
                    applyAccess()
                    status(R.id.settings_status, "Сохранено")
                }
            } catch (error: Exception) {
                store.markServer(false)
                main.post { status(R.id.settings_status, error.message ?: "Не вышло") }
            }
        }
    }

    private fun vehicleCaption(): String {
        if (store.vehicleId <= 0) return "Марка, модель и госномер придут с сервера"
        return "id ${store.vehicleId}: ${store.brand} ${store.model} ${store.plate}".trim()
    }

    private fun obdCaption(): String {
        return if (store.deviceAddress.isBlank()) "Сканер OBD не выбран"
        else "Сканер: ${store.deviceName} (${store.deviceAddress})"
    }

    private fun defaultServer(): String = BuildConfig.DEFAULT_SERVER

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
}
