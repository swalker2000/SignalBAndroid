package su.lpkm.signalb

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.GridLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.time.Instant
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val store by lazy { SettingsStore(this) }
    private val history by lazy { TelemetryStore(this) }
    private var obdDialog: AlertDialog? = null
    private var obdLossAnnounced = false
    private val widgets = linkedMapOf<String, View>()

    private val refresh = object : Runnable {
        override fun run() {
            renderDashboard()
            main.postDelayed(this, 2_000)
        }
    }

    private val obdEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TelemetryService.ACTION_OBD) return
            val available = intent.getBooleanExtra(TelemetryService.EXTRA_AVAILABLE, true)
            renderDashboard()
            if (!store.collecting()) return
            showObdBanner(!available)
            if (!available) announceObdLoss()
            else {
                obdLossAnnounced = false
                obdDialog?.dismiss()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<Button>(R.id.open_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.open_dashboard).setOnClickListener {
            startActivity(Intent(this, DashboardActivity::class.java))
        }
        if (savedInstanceState == null && store.panelMode) {
            startActivity(Intent(this, DashboardActivity::class.java))
        }
        findViewById<SwitchCompat>(R.id.collection_switch).setOnCheckedChangeListener { _, checked ->
            if (!store.collectionSwitchAvailable()) return@setOnCheckedChangeListener
            if (store.collectionEnabled == checked) return@setOnCheckedChangeListener
            store.collectionEnabled = checked
            if (checked) TelemetryService.startIfNeeded(this)
            else {
                TelemetryService.stop(this)
                store.serverAvailable = false
            }
            renderDashboard()
        }
        requestNeededPermissions()
        if (store.collecting()) TelemetryService.startIfNeeded(this)
        renderDashboard()
    }

    override fun onResume() {
        super.onResume()
        if (store.collecting()) TelemetryService.startIfNeeded(this)
        else TelemetryService.stop(this)
        renderDashboard()
        main.removeCallbacks(refresh)
        main.post(refresh)
        if (store.collecting() && !store.obdAvailable) announceObdLoss()
    }

    override fun onPause() {
        main.removeCallbacks(refresh)
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(TelemetryService.ACTION_OBD)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(obdEvents, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(obdEvents, filter)
    }

    override fun onStop() {
        unregisterReceiver(obdEvents)
        super.onStop()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (store.collecting()) TelemetryService.startIfNeeded(this)
    }

    private fun renderDashboard() {
        val caption = if (store.vehicleId > 0) {
            listOf(store.brand, store.model, store.plate).filter { it.isNotBlank() }.joinToString(" ")
                .ifBlank { "id ${store.vehicleId}" }
        } else {
            "Автомобиль ещё не выбран"
        }
        findViewById<TextView>(R.id.vehicle_caption).text = caption

        val bar = findViewById<View>(R.id.collection_bar)
        val toggle = findViewById<SwitchCompat>(R.id.collection_switch)
        bar.visibility = if (store.collectionSwitchAvailable()) View.VISIBLE else View.GONE
        if (toggle.isChecked != store.collectionEnabled) toggle.isChecked = store.collectionEnabled
        findViewById<TextView>(R.id.collection_state).text =
            if (store.collectionEnabled) "Включён" else "Выключен"

        val collecting = store.collecting()
        bindStatus(
            R.id.obd_dot,
            R.id.obd_status,
            when {
                !store.ready() -> Status.IDLE to "Не настроено"
                !collecting -> Status.IDLE to "Сбор выключен"
                store.obdAvailable -> Status.OK to "На связи"
                else -> Status.BAD to "Нет связи"
            },
        )
        bindStatus(
            R.id.server_dot,
            R.id.server_status,
            when {
                !store.ready() -> Status.IDLE to "Не настроено"
                !collecting -> Status.IDLE to "Сбор выключен"
                store.serverAvailable -> Status.OK to "На связи"
                else -> Status.BAD to "Нет связи"
            },
        )
        showObdBanner(collecting && store.ready() && !store.obdAvailable)
        renderWidgets()
    }

    private fun bindStatus(dotId: Int, textId: Int, state: Pair<Status, String>) {
        val (status, text) = state
        findViewById<View>(dotId).setBackgroundResource(
            when (status) {
                Status.OK -> R.drawable.bg_status_ok
                Status.BAD -> R.drawable.bg_status_bad
                Status.IDLE -> R.drawable.bg_status_idle
            },
        )
        findViewById<TextView>(textId).text = text
    }

    private fun renderWidgets() {
        val grid = findViewById<GridLayout>(R.id.widgets)
        val empty = findViewById<TextView>(R.id.widgets_empty)
        val metrics = store.metrics()
        empty.visibility = if (metrics.isEmpty()) View.VISIBLE else View.GONE
        val keys = metrics.map { it.key }
        if (widgets.keys.toList() != keys) {
            grid.removeAllViews()
            widgets.clear()
            metrics.forEach { metric ->
                val view = LayoutInflater.from(this).inflate(R.layout.item_metric, grid, false)
                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = GridLayout.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(6, 6, 6, 6)
                }
                view.layoutParams = params
                view.findViewById<TextView>(R.id.metric_title).text =
                    if (metric.unit.isBlank()) metric.title else "${metric.title}, ${metric.unit}"
                grid.addView(view)
                widgets[metric.key] = view
            }
        }
        val samples = history.history(Instant.now().minusSeconds(3600))
        val latest = history.latest()
        metrics.forEach { metric ->
            val view = widgets[metric.key] ?: return@forEach
            val current = latest?.value(metric.key) ?: samples.lastOrNull { it.value(metric.key) != null }?.value(metric.key)
            view.findViewById<TextView>(R.id.metric_value).text = formatValue(current, metric.unit)
            val points = samples.mapNotNull { sample ->
                val value = sample.value(metric.key) ?: return@mapNotNull null
                val time = runCatching { Instant.parse(sample.recordedAt).toEpochMilli() }.getOrNull() ?: return@mapNotNull null
                time to value
            }
            view.findViewById<MetricChartView>(R.id.metric_chart).setPoints(points)
        }
    }

    private fun formatValue(value: Double?, unit: String): String {
        if (value == null) return "—"
        val digits = if (unit == "об/мин" || unit == "с" || unit == "км") 0 else 1
        val number = String.format(Locale.US, "%.${digits}f", value)
        return if (unit.isBlank()) number else "$number $unit"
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

    private enum class Status { OK, BAD, IDLE }
}
