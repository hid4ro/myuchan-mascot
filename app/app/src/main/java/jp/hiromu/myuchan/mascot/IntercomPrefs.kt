package jp.hiromu.myuchan.mascot

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

internal object IntercomPrefs {
    val goodbyeText: String? = null

    fun file(context: Context) = context.getSharedPreferences("intercom_preferences", Context.MODE_PRIVATE)

    fun isEnabled(context: Context) = file(context).getBoolean("recording_enabled", false)

    fun setEnabled(context: Context, enabled: Boolean) {
        file(context).edit().putBoolean("recording_enabled", enabled).apply()
    }

    fun address(context: Context) = file(context).getString("device_address", null)
    fun deviceName(context: Context) = file(context).getString("device_name", null)

    fun select(context: Context, address: String, name: String) {
        file(context).edit().putString("device_address", address).putString("device_name", name).apply()
    }

    fun saysGoodbye(context: Context) = file(context).getBoolean("connection_message", false)

    fun setSaysGoodbye(context: Context, enabled: Boolean) {
        file(context).edit().putBoolean("connection_message", enabled).apply()
    }

    fun reserveGoodbye(context: Context, stamp: IntercomStamp): Boolean {
        val prefs = file(context)
        val lastTime = prefs.getLong("last_goodbye_elapsed", -1L)
        val lastBoot = prefs.getInt("last_goodbye_boot", -1)
        val wallTime = stamp.at.toEpochMilli()
        val elapsed = stamp.elapsedMs - lastTime
        val wallElapsed = wallTime - prefs.getLong("last_goodbye_wall", 0L)
        val age = if (stamp.bootCount == lastBoot && lastTime >= 0 && elapsed >= 0) elapsed else wallElapsed
        if (age in 0 until 60 * 60 * 1_000L) return false
        prefs.edit()
            .putLong("last_goodbye_elapsed", stamp.elapsedMs)
            .putInt("last_goodbye_boot", stamp.bootCount)
            .putLong("last_goodbye_wall", wallTime)
            .apply()
        return true
    }

    fun hasPermission(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun adapter(context: Context) = context.getSystemService(BluetoothManager::class.java)?.adapter
}
