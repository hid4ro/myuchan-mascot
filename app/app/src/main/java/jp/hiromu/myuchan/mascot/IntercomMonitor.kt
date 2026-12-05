package jp.hiromu.myuchan.mascot

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.util.Log

@SuppressLint("MissingPermission")
internal class IntercomMonitor(private val context: Context, private val handler: Handler) {
    private var registered = false
    private var active = false
    private var receivedPermission: Boolean? = null
    private var selectedAddress: String? = null
    private var proxy: BluetoothProfile? = null
    private var proxyType = 0
    private var pendingProfile = 0
    private var profileGeneration = 0
    private var destroyed = false

    private val snapshot = object : Runnable {
        override fun run() {
            if (!active) return
            snapshotNow()
            handler.postDelayed(this, SNAPSHOT_INTERVAL_MS)
        }
    }
    private val profileTimeout = Runnable {
        if (pendingProfile == BluetoothProfile.HEADSET) requestProfile(BluetoothProfile.A2DP)
        else {
            pendingProfile = 0
            profileGeneration++
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!active || !updatePermission()) return
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> when (
                    intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                ) {
                    BluetoothAdapter.STATE_OFF -> {
                        record(IntercomType.ADAPTER_OFF, IntercomSource.APP)
                        closeProfile()
                    }
                    BluetoothAdapter.STATE_ON -> {
                        record(IntercomType.ADAPTER_ON, IntercomSource.APP)
                        snapshotNow()
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    if (intent.intercomAddress() == selectedAddress && selectedAddress != null) {
                        aclEventType(intent.action)?.let { record(it, IntercomSource.ACL) }
                    }
                }
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                    if (intent.intercomAddress() != selectedAddress || selectedAddress == null) return
                    when (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)) {
                        BluetoothProfile.STATE_CONNECTED -> record(IntercomType.CONNECTED, IntercomSource.HFP)
                        BluetoothProfile.STATE_DISCONNECTED -> record(IntercomType.DISCONNECTED, IntercomSource.HFP)
                    }
                }
            }
        }
    }

    fun start() {
        refresh()
    }

    fun refresh() {
        if (destroyed) return
        val enabled = IntercomPrefs.isEnabled(context)
        if (!enabled) {
            if (active) record(IntercomType.SERVICE_STOPPED, IntercomSource.APP)
            active = false
            receivedPermission = null
            handler.removeCallbacks(snapshot)
            closeProfile()
            unregister()
            return
        }

        val address = IntercomPrefs.address(context)
        val wasActive = active
        val previousPermission = receivedPermission
        val changedDevice = selectedAddress != address
        selectedAddress = address
        active = true

        if (!wasActive) record(IntercomType.SERVICE_STARTED, IntercomSource.APP)
        val permitted = updatePermission()
        if (!permitted) {
            unregister()
            closeProfile()
        } else {
            register()
        }
        if (!wasActive || previousPermission != permitted || changedDevice) {
            handler.removeCallbacks(snapshot)
            handler.post(snapshot)
        }
    }

    fun stop() {
        if (active) record(IntercomType.SERVICE_STOPPED, IntercomSource.APP)
        destroyed = true
        active = false
        unregister()
        handler.removeCallbacks(snapshot)
        closeProfile()
    }

    private fun updatePermission(): Boolean {
        val granted = IntercomPrefs.hasPermission(context)
        if (receivedPermission != granted) {
            receivedPermission = granted
            IntercomRecorder.observePermission(context, granted)
        }
        return granted
    }

    private fun register() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            registered = true
        } catch (e: RuntimeException) {
            Log.w("IntercomMonitor", "Unable to register Bluetooth receiver", e)
        }
    }

    private fun unregister() {
        if (!registered) return
        context.unregisterReceiver(receiver)
        registered = false
    }

    private fun snapshotNow() {
        if (!active) return
        if (!updatePermission()) {
            closeProfile()
            unregister()
            return
        }
        register()
        val address = selectedAddress ?: return
        val adapter = IntercomPrefs.adapter(context) ?: return
        try {
            if (!adapter.isEnabled) {
                record(IntercomType.SNAPSHOT, IntercomSource.SNAPSHOT, connected = false)
                return
            }
            val current = proxy
            if (current != null) {
                val connected = current.connectedDevices.any { it.address == address }
                record(IntercomType.SNAPSHOT, IntercomSource.SNAPSHOT, connected)
            } else if (pendingProfile == 0) {
                requestProfile(BluetoothProfile.HEADSET)
            }
        } catch (_: SecurityException) {
            updatePermission()
        }
    }

    private fun requestProfile(profile: Int) {
        val adapter = IntercomPrefs.adapter(context) ?: return
        val generation = ++profileGeneration
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(type: Int, connectedProxy: BluetoothProfile) {
                handler.post {
                    if (!active || generation != profileGeneration) {
                        releaseProxy(adapter, type, connectedProxy)
                        return@post
                    }
                    handler.removeCallbacks(profileTimeout)
                    pendingProfile = 0
                    proxy = connectedProxy
                    proxyType = type
                    snapshotNow()
                }
            }

            override fun onServiceDisconnected(type: Int) {
                handler.post {
                    if (generation != profileGeneration) return@post
                    val old = proxy
                    proxy = null
                    proxyType = 0
                    if (old != null) releaseProxy(adapter, type, old)
                    if (active && updatePermission() && type == BluetoothProfile.HEADSET) {
                        requestProfile(BluetoothProfile.A2DP)
                    }
                }
            }
        }
        handler.removeCallbacks(profileTimeout)
        pendingProfile = profile
        val requested = try {
            adapter.getProfileProxy(context.applicationContext, listener, profile)
        } catch (_: SecurityException) {
            updatePermission()
            false
        }
        if (requested) {
            handler.postDelayed(profileTimeout, PROFILE_TIMEOUT_MS)
        } else if (profile == BluetoothProfile.HEADSET && updatePermission()) {
            requestProfile(BluetoothProfile.A2DP)
        } else {
            pendingProfile = 0
        }
    }

    private fun closeProfile() {
        ++profileGeneration
        pendingProfile = 0
        handler.removeCallbacks(profileTimeout)
        val current = proxy
        if (current != null) {
            IntercomPrefs.adapter(context)?.let { releaseProxy(it, proxyType, current) }
        }
        proxy = null
        proxyType = 0
    }

    private fun releaseProxy(adapter: BluetoothAdapter, type: Int, current: BluetoothProfile) {
        try {
            adapter.closeProfileProxy(type, current)
        } catch (e: RuntimeException) {
            Log.w("IntercomMonitor", "Unable to close Bluetooth profile", e)
        }
    }

    private fun record(type: IntercomType, source: IntercomSource, connected: Boolean? = null) {
        IntercomRecorder.append(context, type, source, connected = connected)
    }

    companion object {
        private const val SNAPSHOT_INTERVAL_MS = 15 * 60 * 1_000L
        private const val PROFILE_TIMEOUT_MS = 5_000L
    }
}

class IntercomBootstrapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val type = aclEventType(intent.action) ?: return
        if (!IntercomPrefs.isEnabled(context)) return
        if (!IntercomPrefs.hasPermission(context)) {
            val pending = goAsync()
            IntercomRecorder.observePermission(context, granted = false, complete = pending::finish)
            return
        }
        val address = IntercomPrefs.address(context) ?: return
        if (intent.intercomAddress() != address) return
        val pending = goAsync()
        IntercomRecorder.append(context, type, IntercomSource.MANIFEST, complete = pending::finish)
    }
}

private fun aclEventType(action: String?): IntercomType? = when (action) {
    BluetoothDevice.ACTION_ACL_CONNECTED -> IntercomType.CONNECTED
    BluetoothDevice.ACTION_ACL_DISCONNECTED -> IntercomType.DISCONNECTED
    else -> null
}

@Suppress("DEPRECATION")
private fun Intent.intercomAddress(): String? = try {
    val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
    } else {
        getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
    }
    device?.address
} catch (_: RuntimeException) {
    null
}
