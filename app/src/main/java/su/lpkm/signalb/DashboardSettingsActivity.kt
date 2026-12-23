package su.lpkm.signalb

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class DashboardSettingsActivity : AppCompatActivity() {
    private val store by lazy { SettingsStore(this) }
    private lateinit var binder: DashboardSettingsBinder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        setContentView(R.layout.activity_dashboard_settings)
        findViewById<Button>(R.id.dash_settings_back).setOnClickListener { finish() }
        binder = DashboardSettingsBinder(this, store, findViewById(R.id.dash_settings_body)) {
            applyChrome()
        }
        binder.bind()
        applyChrome()
    }

    override fun onResume() {
        super.onResume()
        binder.bind()
        applyChrome()
    }

    private fun applyChrome() {
        val palette = DashPalette.of(store.dashTheme)
        findViewById<BlueprintLayout>(R.id.dash_settings_screen).applyPalette(palette)
        findViewById<TextView>(R.id.dash_settings_heading).setTextColor(palette.ink)
        binder.applyPalette(palette)
        window.statusBarColor = palette.bgDeep
        window.navigationBarColor = palette.bgDeep
    }
}
