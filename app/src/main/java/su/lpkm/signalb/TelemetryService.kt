package su.lpkm.signalb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlin.concurrent.thread

class TelemetryService : Service() {
    private val store by lazy { SettingsStore(this) }
    private val queue by lazy { TelemetryStore(this) }
    private val gps by lazy { GpsTracker(this) }
    private val obd = ObdClient()
    @Volatile private var running = false
    private var worker: Thread? = null
    private var lastObd: Boolean? = null
    private var lastProfileAt = 0L

    private val wakeLock by lazy {
        (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "signalb:telemetry")
            .apply { setReferenceCounted(false) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!store.collecting()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground(store.obdAvailable)
        gps.start()
        if (!running) {
            running = true
            wakeLock.acquire()
            worker = thread(name = "signalb-obd", isDaemon = true) { loop() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        worker?.interrupt()
        gps.stop()
        obd.close()
        cancelLostAlert()
        if (wakeLock.isHeld) wakeLock.release()
        super.onDestroy()
    }

    private fun loop() {
        var lastStatus = 0L
        while (running) {
            if (!store.collecting()) {
                stopSelf()
                return
            }
            try {
                refreshProfile()
                val available = ensureObd()
                noteObd(available)
                val sample = if (available) obd.readSample(store.parameters()) else Sample(
                    recordedAt = java.time.Instant.now().toString(),
                    obdAvailable = false,
                )
                if (available) {
                    queue.add(withGps(sample))
                } else if (System.currentTimeMillis() - lastStatus > 15_000) {
                    queue.add(withGps(sample))
                }
                flush(available)
                if (System.currentTimeMillis() - lastStatus > 15_000) {
                    reportStatus(available)
                    lastStatus = System.currentTimeMillis()
                }
            } catch (_: Exception) {
                obd.close()
                noteObd(false)
                store.markServer(false)
                try { flush(false) } catch (_: Exception) {}
            }
            try {
                Thread.sleep(2_000)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    private fun refreshProfile() {
        if (!store.ready()) return
        if (System.currentTimeMillis() - lastProfileAt < 60_000) return
        try {
            val body = SignalApi(store.server, store.token).vehicle(store.vehicleId)
            store.applyVehicle(body)
            store.markServer(true)
            lastProfileAt = System.currentTimeMillis()
        } catch (_: Exception) {
            store.markServer(false)
        }
    }

    private fun ensureObd(): Boolean {
        if (obd.connected) return true
        val address = store.deviceAddress
        if (address.isBlank()) return false
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: return false
        return try {
            obd.connect(adapter, address)
            true
        } catch (_: Exception) {
            obd.close()
            false
        }
    }

    private fun withGps(sample: Sample): Sample =
        sample.copy(latitude = gps.latitude, longitude = gps.longitude)

    private fun flush(obdAvailable: Boolean) {
        if (!store.ready()) return
        val pending = queue.size()
        if (pending <= 0) return
        val batchSize = store.uploadBatchSize
        val intervalMs = store.uploadIntervalSeconds * 1_000L
        if (store.lastUploadAttemptAt == 0L) {
            store.lastUploadAttemptAt = System.currentTimeMillis()
        }
        val timedOut = System.currentTimeMillis() - store.lastUploadAttemptAt >= intervalMs
        if (pending < batchSize && !timedOut) return
        store.lastUploadAttemptAt = System.currentTimeMillis()
        val api = SignalApi(store.server, store.token)
        while (true) {
            val left = queue.size()
            if (left <= 0) break
            if (left < batchSize && !timedOut) break
            val limit = if (left >= batchSize) batchSize else left
            val (ids, samples) = queue.peek(limit)
            if (ids.isEmpty()) break
            api.telemetry(store.vehicleId, obdAvailable, samples, gps.latitude, gps.longitude)
            queue.delete(ids)
            store.markServer(true)
            if (ids.size < batchSize) break
        }
    }

    private fun reportStatus(obdAvailable: Boolean) {
        if (!store.ready()) return
        try {
            SignalApi(store.server, store.token).status(store.vehicleId, obdAvailable, gps.latitude, gps.longitude)
            store.markServer(true)
        } catch (_: Exception) {
            store.markServer(false)
        }
    }

    private fun noteObd(available: Boolean) {
        val previous = lastObd
        lastObd = available
        store.obdAvailable = available
        if (previous == available) return
        updateForeground(available)
        sendBroadcast(
            Intent(ACTION_OBD)
                .setPackage(packageName)
                .putExtra(EXTRA_AVAILABLE, available),
        )
        if (!available) showLostAlert()
        else cancelLostAlert()
    }

    private fun startInForeground(obdAvailable: Boolean) {
        ensureChannels()
        val notification = foregroundNotification(obdAvailable)
        val type = foregroundType()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun updateForeground(obdAvailable: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, foregroundNotification(obdAvailable))
    }

    private fun foregroundNotification(obdAvailable: Boolean): Notification {
        val pending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (obdAvailable) "Сбор телеметрии" else "Нет связи с OBD-адаптером"
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("SignalB")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }

    private fun showLostAlert() {
        ensureChannels()
        val pending = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL)
            .setContentTitle("SignalB")
            .setContentText("Пропала связь с OBD-адаптером")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Пропала связь с OBD-адаптером"))
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(ALERT_ID, notification)
    }

    private fun cancelLostAlert() {
        getSystemService(NotificationManager::class.java).cancel(ALERT_ID)
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Телеметрия", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL, "Связь с OBD", NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun foregroundType(): Int {
        if (Build.VERSION.SDK_INT < 29) return 0
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (gps.hasPermission()) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        return type
    }

    companion object {
        const val ACTION_OBD = "su.lpkm.signalb.OBD"
        const val EXTRA_AVAILABLE = "available"
        private const val CHANNEL = "telemetry"
        private const val ALERT_CHANNEL = "obd-alert"
        private const val NOTIFICATION_ID = 17
        private const val ALERT_ID = 18

        fun startIfNeeded(context: android.content.Context) {
            val store = SettingsStore(context)
            if (!store.collecting()) {
                context.stopService(Intent(context, TelemetryService::class.java))
                return
            }
            androidx.core.content.ContextCompat.startForegroundService(
                context,
                Intent(context, TelemetryService::class.java),
            )
        }

        fun stop(context: android.content.Context) {
            context.stopService(Intent(context, TelemetryService::class.java))
        }
    }
}
