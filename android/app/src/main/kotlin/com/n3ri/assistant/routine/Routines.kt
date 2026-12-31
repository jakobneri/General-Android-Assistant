package com.n3ri.assistant.routine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.n3ri.assistant.R
import com.n3ri.assistant.link.Link
import com.n3ri.assistant.tools.TOOLS
import java.util.concurrent.Executors

/** The automations of the owner. They run on the phone, without an AI client and without the internet. */
@SuppressLint("StaticFieldLeak") // application context
class Routines private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("routines", Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()
    private var state by mutableStateOf(Routine.list(prefs.getString("all", null) ?: "[]"))

    var all: List<Routine>
        get() = state
        private set(value) {
            prefs.edit { putString("all", Routine.text(value)) }
            state = value
            RoutineWidget.update(context)
        }

    /** Replaces the routine with the same ID or adds a new one. */
    fun save(routine: Routine) {
        all = if (all.any { it.id == routine.id }) all.map { if (it.id == routine.id) routine else it } else all + routine
    }

    fun delete(id: String) {
        all = all.filter { it.id != id }
    }

    fun moveUp(id: String) {
        val index = all.indexOfFirst { it.id == id }
        if (index > 0) all = all.toMutableList().apply { add(index - 1, removeAt(index)) }
    }

    /** Main thread only. All actions run, also after one that fails. */
    fun run(routine: Routine) {
        val tools = Link.of(context).tools
        worker.execute {
            val answers = routine.actions.map { it to tools.perform(routine.name, it.tool, it.arguments, trusted = true) }
            val told = answers.filter { (action, answer) -> answer.failed || TOOLS.find { it.name == action.tool }?.readOnly == true }
            if (told.isNotEmpty()) notify(routine, told.joinToString("\n") { it.second.text }, told.any { it.second.failed })
        }
    }

    private fun notify(routine: Routine, text: String, failed: Boolean) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_routines), NotificationManager.IMPORTANCE_HIGH),
        )
        val notice = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(routine.name)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
        if (failed) {
            // Most failures come from a locked phone, so the second try needs the unlock.
            notice.addAction(
                Notification.Action.Builder(null, context.getString(R.string.again), start(context, routine))
                    .setAuthenticationRequired(true).build(),
            )
        }
        manager.notify(CHANNEL, routine.id.hashCode(), notice.build())
    }

    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val routines = of(context)
            val routine = routines.all.find { it.id == intent.getStringExtra("id") } ?: return
            context.getSystemService(NotificationManager::class.java).cancel(CHANNEL, routine.id.hashCode())
            routines.run(routine)
        }
    }

    class BluetoothTrigger : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val connects = when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> true
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
                else -> return
            }
            val address = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)?.address ?: return
            // The link between two devices can drop for a moment. The last state after a short time counts.
            waiting.remove(address)?.let(main::removeCallbacks)
            val start = Runnable {
                waiting.remove(address)
                if (last.put(address, connects) == connects) return@Runnable
                of(context).run { all.filter { it.startsOn(address, connects) }.forEach(::run) }
            }
            waiting[address] = start
            main.postDelayed(start, SETTLE_MS)
        }
    }

    companion object {
        private const val CHANNEL = "routines"
        private const val SETTLE_MS = 3_000L
        private val main = Handler(Looper.getMainLooper())
        private val waiting = mutableMapOf<String, Runnable>()
        private val last = mutableMapOf<String, Boolean>()
        private var instance: Routines? = null

        /** Main thread only. */
        fun of(context: Context): Routines = instance ?: Routines(context.applicationContext).also { instance = it }

        fun start(context: Context, routine: Routine): PendingIntent = PendingIntent.getBroadcast(
            context, routine.id.hashCode(), Intent(context, Receiver::class.java).putExtra("id", routine.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
