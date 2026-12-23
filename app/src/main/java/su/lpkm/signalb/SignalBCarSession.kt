package su.lpkm.signalb

import android.content.Intent
import androidx.car.app.Screen
import androidx.car.app.Session

class SignalBCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = DashboardCarScreen(carContext)
}
