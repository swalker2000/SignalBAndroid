package su.lpkm.signalb

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView

class DashboardSettingsBinder(
    private val activity: Activity,
    private val store: SettingsStore,
    private val root: View,
    private val onChanged: () -> Unit,
) {
    private val density = activity.resources.displayMetrics.density

    fun bind() {
        renderParams()
        renderInterval()
        renderThemes()
        renderOrientation()
        applyPalette(DashPalette.of(store.dashTheme))
    }

    fun applyPalette(palette: DashPalette) {
        paintTree(root, palette)
        listOf(
            R.id.dash_params_panel,
            R.id.dash_interval_panel,
            R.id.dash_theme_panel,
            R.id.dash_orientation_panel,
        ).forEach { id ->
            root.findViewById<CadPanelLayout>(id)?.applyPalette(palette)
        }
    }

    private fun renderParams() {
        val list = root.findViewById<LinearLayout>(R.id.dash_params_list)
        list.removeAllViews()
        val choices = store.dashChoices()
        val selected = store.dashParams.toMutableList()
        choices.forEach { metric ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (56 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            val caption = TextView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = if (metric.unit.isBlank()) metric.title else "${metric.title}, ${metric.unit}"
                setTextColor(DashPalette.of(store.dashTheme).ink)
                textSize = 15f
            }
            val box = CheckBox(activity).apply {
                buttonDrawable = activity.getDrawable(R.drawable.bg_check_box)
                background = null
                layoutParams = LinearLayout.LayoutParams((22 * density).toInt(), (22 * density).toInt())
                minWidth = (22 * density).toInt()
                minHeight = (22 * density).toInt()
                setPadding(0, 0, 0, 0)
                isChecked = metric.key in selected
                setOnCheckedChangeListener { _, checked ->
                    val next = store.dashParams.toMutableList()
                    if (checked) {
                        if (metric.key !in next) next += metric.key
                    } else {
                        if (next.size <= 1) {
                            isChecked = true
                            return@setOnCheckedChangeListener
                        }
                        next.remove(metric.key)
                    }
                    store.dashParams = next
                    updateCount()
                    onChanged()
                }
            }
            row.addView(caption)
            row.addView(box)
            row.setOnClickListener { box.toggle() }
            list.addView(row)
        }
        updateCount()
    }

    private fun updateCount() {
        root.findViewById<TextView>(R.id.dash_params_count).text = "Выбрано: ${store.dashMetrics().size}"
    }

    private fun renderInterval() {
        val row = root.findViewById<LinearLayout>(R.id.dash_interval_row)
        row.removeAllViews()
        val labels = listOf(30 to "30 с", 60 to "1 мин", 300 to "5 мин", 900 to "15 мин", 3600 to "1 ч")
        labels.forEach { (seconds, title) ->
            row.addView(segment(title, store.dashIntervalSec == seconds) {
                store.dashIntervalSec = seconds
                renderInterval()
                onChanged()
            })
        }
    }

    private fun renderThemes() {
        val row = root.findViewById<LinearLayout>(R.id.dash_theme_row)
        row.removeAllViews()
        DashPalette.ALL.forEach { palette ->
            val preview = ThemePreviewView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    marginEnd = (6 * density).toInt()
                }
                bind(palette, store.dashTheme == palette.id)
                setOnClickListener {
                    store.dashTheme = palette.id
                    renderThemes()
                    applyPalette(palette)
                    onChanged()
                }
            }
            row.addView(preview)
        }
    }

    private fun renderOrientation() {
        val row = root.findViewById<LinearLayout>(R.id.dash_orientation_row)
        row.removeAllViews()
        val labels = listOf("auto" to "Авто", "portrait" to "Портрет", "landscape" to "Альбом")
        labels.forEach { (id, title) ->
            row.addView(segment(title, store.dashOrientation == id) {
                store.dashOrientation = id
                renderOrientation()
                onChanged()
            })
        }
    }

    private fun segment(title: String, selected: Boolean, click: () -> Unit): TextView {
        return TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, (40 * density).toInt(), 1f).apply {
                marginEnd = (4 * density).toInt()
            }
            gravity = Gravity.CENTER
            text = title
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setBackgroundResource(R.drawable.bg_segment)
            isSelected = selected
            setTextColor(DashPalette.of(store.dashTheme).ink)
            setOnClickListener { click() }
        }
    }

    private fun paintTree(view: View, palette: DashPalette) {
        when (view) {
            is TextView -> {
                if (view.id != R.id.dash_params_count) {
                    if (view.currentTextColor == 0xFF76A9DA.toInt() || view.textAppearanceMuted()) {
                        view.setTextColor(palette.muted)
                    } else {
                        view.setTextColor(palette.ink)
                    }
                } else {
                    view.setTextColor(palette.inkSecondary)
                }
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) paintTree(view.getChildAt(index), palette)
        }
    }

    private fun TextView.textAppearanceMuted(): Boolean {
        return textSize <= 12f * density && letterSpacing > 0.04f
    }
}
