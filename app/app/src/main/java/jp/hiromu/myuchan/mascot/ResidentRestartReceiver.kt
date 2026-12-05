package jp.hiromu.myuchan.mascot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ResidentRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            MascotService.restoreResident(context)
        }
    }
}
