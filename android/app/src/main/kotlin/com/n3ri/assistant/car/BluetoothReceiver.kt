package com.n3ri.assistant.car

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.Notices
import com.n3ri.assistant.PhoneControlService
import com.n3ri.assistant.R
import com.n3ri.assistant.Store

class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
            else -> return
        }
        val store = Store.of(context)
        val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        if (device == null || device.address != store.carAddress) return

        val before = CarRule.afterBoot(store.car, bootCount(context))
        val after = CarRule.onBluetooth(before, connected, System.currentTimeMillis())
        store.car = after
        if (before.connected != after.connected) {
            EventLog.add(context, if (connected) "Auto verbunden" else "Auto getrennt")
        }
        val control = PhoneControlService.instance
        when {
            control != null -> control.followCarRule()
            connected -> Notices.carProblem(context, context.getString(R.string.log_no_control))
        }
    }

    companion object {
        fun bootCount(context: Context): Int =
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    }
}
