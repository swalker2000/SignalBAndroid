package su.lpkm.signalb

import android.os.Handler
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.util.Locale

class DashboardCarScreen(carContext: CarContext) : Screen(carContext) {
    private val main = Handler(Looper.getMainLooper())
    private val store = SettingsStore(carContext)
    private val history = TelemetryStore(carContext)
    private val refresh = object : Runnable {
        override fun run() {
            invalidate()
            main.postDelayed(this, 1_000)
        }
    }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (store.collecting()) TelemetryService.startIfNeeded(carContext)
                main.removeCallbacks(refresh)
                main.post(refresh)
            }

            override fun onStop(owner: LifecycleOwner) {
                main.removeCallbacks(refresh)
            }
        })
    }

    override fun onGetTemplate(): Template {
        if (!store.ready()) {
            return message("Автомобиль ещё не выбран. Откройте SignalB на телефоне и сохраните настройки.")
        }
        if (!store.collecting()) {
            return message("Сбор телеметрии выключен.")
        }

        val latest = history.latest()
        val metrics = store.dashMetrics().ifEmpty { store.metrics() }
        if (metrics.isEmpty()) {
            return message("Нет выбранных показаний.")
        }

        val limit = runCatching {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_GRID)
        }.getOrDefault(6).coerceAtLeast(1)
        val metricLimit = (limit - 2).coerceAtLeast(1)

        val list = ItemList.Builder()
        metrics.take(metricLimit).forEach { metric ->
            list.addItem(
                GridItem.Builder()
                    .setTitle(metric.title)
                    .setText(formatValue(latest?.value(metric.key), metric.unit))
                    .build(),
            )
        }
        if (limit >= 2) {
            list.addItem(
                GridItem.Builder()
                    .setTitle("OBD")
                    .setText(if (store.obdAvailable) "На связи" else "Нет связи")
                    .build(),
            )
        }
        if (limit >= 3) {
            list.addItem(
                GridItem.Builder()
                    .setTitle("Сервер")
                    .setText(if (store.serverAvailable) "На связи" else "Нет связи")
                    .build(),
            )
        }

        return GridTemplate.Builder()
            .setHeader(
                Header.Builder()
                    .setTitle("SignalB")
                    .setStartHeaderAction(Action.APP_ICON)
                    .build(),
            )
            .setSingleList(list.build())
            .build()
    }

    private fun message(text: String): Template =
        MessageTemplate.Builder(text)
            .setHeader(
                Header.Builder()
                    .setTitle("SignalB")
                    .setStartHeaderAction(Action.APP_ICON)
                    .build(),
            )
            .build()

    private fun formatValue(value: Double?, unit: String): String {
        if (value == null) return "—"
        val digits = if (unit == "об/мин" || unit == "с" || unit == "км") 0 else 1
        val number = String.format(Locale.US, "%.${digits}f", value)
        return if (unit.isBlank()) number else "$number $unit"
    }
}
