package su.lpkm.signalb

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.time.Instant
import java.util.Locale

class DashboardActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val store by lazy { SettingsStore(this) }
    private val history by lazy { TelemetryStore(this) }
    private val tiles = linkedMapOf<String, View>()
    private var appliedTheme = ""
    private var appliedOrientation = ""
    private var appliedKeys = emptyList<String>()

    private val refresh = object : Runnable {
        override fun run() {
            render()
            main.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientation()
        setContentView(R.layout.activity_dashboard)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        findViewById<Button>(R.id.dash_back).setOnClickListener { finish() }
        findViewById<Button>(R.id.dash_menu).setOnClickListener {
            startActivity(Intent(this, DashboardSettingsActivity::class.java))
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        applyOrientation()
        if (store.collecting()) TelemetryService.startIfNeeded(this)
        render()
        main.removeCallbacks(refresh)
        main.post(refresh)
    }

    override fun onPause() {
        main.removeCallbacks(refresh)
        super.onPause()
    }

    private fun applyOrientation() {
        val next = when (store.dashOrientation) {
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
        if (requestedOrientation != next) requestedOrientation = next
        appliedOrientation = store.dashOrientation
    }

    private fun render() {
        if (appliedOrientation != store.dashOrientation) applyOrientation()
        val palette = DashPalette.of(store.dashTheme)
        if (appliedTheme != palette.id) {
            appliedTheme = palette.id
            applyPalette(palette)
        }
        bindLinkIcons(palette)
        renderTiles(palette)
    }

    private fun applyPalette(palette: DashPalette) {
        findViewById<BlueprintLayout>(R.id.dash_root).applyPalette(palette)
        findViewById<TextView>(R.id.dash_heading).setTextColor(palette.ink)
        window.statusBarColor = palette.bgDeep
        window.navigationBarColor = palette.bgDeep
        tiles.values.forEach { tile ->
            (tile as? CadPanelLayout)?.applyPalette(palette)
            tile.findViewById<MetricChartView>(R.id.dash_chart).setPalette(palette)
        }
    }

    private fun bindLinkIcons(palette: DashPalette) {
        val collecting = store.collecting()
        findViewById<View>(R.id.dash_obd_icon).setBackgroundResource(
            when {
                !store.ready() || !collecting -> R.drawable.bg_status_idle
                store.obdAvailable -> R.drawable.bg_status_ok
                else -> R.drawable.bg_status_bad
            },
        )
        findViewById<View>(R.id.dash_server_icon).setBackgroundResource(
            when {
                !store.ready() || !collecting -> R.drawable.bg_status_idle
                store.serverAvailable -> R.drawable.bg_status_ok
                else -> R.drawable.bg_status_bad
            },
        )
        findViewById<View>(R.id.dash_obd_icon).contentDescription =
            if (store.obdAvailable) "OBD на связи" else "Нет связи с OBD"
        findViewById<View>(R.id.dash_server_icon).contentDescription =
            if (store.serverAvailable) "Сервер на связи" else "Нет связи с сервером"
        findViewById<TextView>(R.id.dash_heading).setTextColor(palette.ink)
        findViewById<TextView>(R.id.dash_obd_label).setTextColor(palette.muted)
        findViewById<TextView>(R.id.dash_server_label).setTextColor(palette.muted)
    }

    private fun renderTiles(palette: DashPalette) {
        val metrics = store.dashMetrics()
        val keys = metrics.map { it.key }
        val grid = findViewById<GridLayout>(R.id.dash_grid)
        val columns = columnCount(metrics.size)
        if (appliedKeys != keys || grid.columnCount != columns) {
            grid.removeAllViews()
            tiles.clear()
            grid.columnCount = columns
            grid.rowCount = ((metrics.size + columns - 1) / columns).coerceAtLeast(1)
            metrics.forEach { metric ->
                val tile = LayoutInflater.from(this).inflate(R.layout.item_dash_tile, grid, false)
                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(6, 6, 6, 6)
                }
                tile.layoutParams = params
                (tile as CadPanelLayout).applyPalette(palette)
                tile.findViewById<TextView>(R.id.dash_title).text = metric.title
                tile.findViewById<TextView>(R.id.dash_unit).text = metric.unit
                tile.findViewById<MetricChartView>(R.id.dash_chart).apply {
                    setShowCurrentLine(true)
                    setPalette(palette)
                }
                grid.addView(tile)
                tiles[metric.key] = tile
            }
            appliedKeys = keys
        }

        val interval = store.dashIntervalSec
        val now = Instant.now()
        val since = now.minusSeconds(interval.toLong())
        val samples = history.history(since)
        val latest = history.latest()
        val windowStart = since.toEpochMilli()
        val windowEnd = now.toEpochMilli()
        metrics.forEach { metric ->
            val tile = tiles[metric.key] ?: return@forEach
            val points = samples.mapNotNull { sample ->
                val value = sample.value(metric.key) ?: return@mapNotNull null
                val time = runCatching { Instant.parse(sample.recordedAt).toEpochMilli() }.getOrNull()
                    ?: return@mapNotNull null
                time to value
            }
            val lastPoint = points.lastOrNull()
            val current = latest?.value(metric.key) ?: lastPoint?.second
            val lastAt = lastPoint?.first
            val stale = lastAt == null || windowEnd - lastAt > 10_000
            val valueView = tile.findViewById<TextView>(R.id.dash_value)
            val unitView = tile.findViewById<TextView>(R.id.dash_unit)
            val titleView = tile.findViewById<TextView>(R.id.dash_title)
            val staleView = tile.findViewById<TextView>(R.id.dash_stale)
            valueView.text = formatValue(current, metric.unit)
            valueView.setTextColor(if (stale) palette.muted else palette.ink)
            unitView.setTextColor(if (stale) palette.muted else palette.inkSecondary)
            titleView.setTextColor(palette.muted)
            staleView.visibility = if (stale) View.VISIBLE else View.GONE
            staleView.setTextColor(palette.muted)
            tile.findViewById<MetricChartView>(R.id.dash_chart).apply {
                setPalette(palette)
                setWindow(windowStart, windowEnd)
                setStale(stale)
                setPoints(points)
                setCurrentValue(current)
            }
        }
    }

    private fun columnCount(count: Int): Int {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return when {
            count <= 1 -> 1
            landscape && count >= 3 -> 3
            else -> 2
        }
    }

    private fun formatValue(value: Double?, unit: String): String {
        if (value == null) return "—"
        val digits = if (unit == "об/мин" || unit == "с" || unit == "км") 0 else 1
        return String.format(Locale.US, "%.${digits}f", value)
    }
}
