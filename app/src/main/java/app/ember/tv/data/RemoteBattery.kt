package app.ember.tv.data

import android.Manifest
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * #875: the battery level of a connected Bluetooth remote, for the top bar's status area. Android
 * reports it for paired peripherals (remotes, keyboards); a remote that doesn't report one shows nothing.
 */
object RemoteBattery {
    /** Broadcast when a device's battery level changes. */
    const val CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"

    /** Android 12 and later ask before an app may look at paired devices. */
    fun needsPermission(context: Context): Boolean = Build.VERSION.SDK_INT >= 31 &&
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED

    /** The lowest level among connected remotes, 0 to 100, or null when there is none or it can't be read. */
    fun level(context: Context): Int? {
        if (needsPermission(context)) return null
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return null
        return runCatching {
            @Suppress("MissingPermission")
            adapter.bondedDevices.orEmpty()
                .filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PERIPHERAL && connected(it) }
                .mapNotNull { battery(it) }
                .minOrNull()
        }.getOrNull()
    }

    private fun connected(device: BluetoothDevice): Boolean =
        runCatching { device.javaClass.getMethod("isConnected").invoke(device) as Boolean }.getOrDefault(false)

    private fun battery(device: BluetoothDevice): Int? =
        runCatching { (device.javaClass.getMethod("getBatteryLevel").invoke(device) as Int).takeIf { it in 0..100 } }.getOrNull()
}
