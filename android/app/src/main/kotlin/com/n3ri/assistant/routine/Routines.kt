package com.n3ri.assistant.routine

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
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
import com.n3ri.assistant.tools.nextRing
import java.time.ZonedDateTime
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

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
    @Synchronized
    fun save(routine: Routine) {
        all = if (all.any { it.id == routine.id }) all.map { if (it.id == routine.id) routine else it } else all + routine
        schedule(routine)
    }

    @Synchronized
    fun delete(id: String) {
        all.find { it.id == id }?.let { schedule(it.copy(on = false)) }
        all = all.filter { it.id != id }
    }

    @Synchronized
    fun moveUp(id: String) {
        val index = all.indexOfFirst { it.id == id }
        if (index > 0) all = all.toMutableList().apply { add(index - 1, removeAt(index)) }
    }

    /** Android forgets alarms at a restart, and a new clock setting moves them. */
    fun scheduleAll() = all.forEach(::schedule)

    private fun schedule(routine: Routine) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val start = PendingIntent.getBroadcast(
            context, routine.id.hashCode(), Intent(context, Receiver::class.java).setAction(ON_TIME).putExtra("id", routine.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val trigger = routine.trigger as? Trigger.Time
        if (trigger == null || !routine.on) return alarms.cancel(start)
        val next = nextRing(trigger.time, trigger.days, ZonedDateTime.now()).toInstant().toEpochMilli()
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, start)
    }

    /** Main thread only. All actions run, also after one that fails. */
    fun run(routine: Routine, done: () -> Unit = {}) {
        val tools = Link.of(context).tools
        worker.execute {
            val answers = routine.actions.map { it to tools.perform(routine.name, it.tool, it.arguments, trusted = !routine.byClient) }
            val told = answers.filter { (action, answer) -> answer.failed || TOOLS.find { it.name == action.tool }?.readOnly == true }
            if (told.isNotEmpty()) notify(routine, told.joinToString("\n") { it.second.text }, told.any { it.second.failed })
            done()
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
            if (intent.action == ON_TIME) {
                if (!routine.on || routine.trigger !is Trigger.Time) return
                routines.schedule(routine)
            }
            context.getSystemService(NotificationManager::class.java).cancel(CHANNEL, routine.id.hashCode())
            // Keeps the phone awake for the actions, but not longer than Android allows.
            val waiting = AtomicReference(goAsync())
            val finish = Runnable { waiting.getAndSet(null)?.finish() }
            main.postDelayed(finish, MAX_AWAKE_MS)
            routines.run(routine, finish::run)
        }
    }

    class Reschedule : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action in RESCHEDULE) of(context).scheduleAll()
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
        private const val MAX_AWAKE_MS = 50_000L
        private const val ON_TIME = "time"
        private val RESCHEDULE = setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
        )
        private val main = Handler(Looper.getMainLooper())
        private val waiting = mutableMapOf<String, Runnable>()
        private val last = mutableMapOf<String, Boolean>()
        @Volatile private var instance: Routines? = null

        fun of(context: Context): Routines = instance ?: synchronized(this) {
            instance ?: Routines(context.applicationContext).also { instance = it }
        }

        fun start(context: Context, routine: Routine): PendingIntent = PendingIntent.getBroadcast(
            context, routine.id.hashCode(), Intent(context, Receiver::class.java).putExtra("id", routine.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
