package com.n3ri.assistant

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.n3ri.assistant.car.BluetoothReceiver
import com.n3ri.assistant.car.CarRule
import com.n3ri.assistant.car.CarStep
import com.n3ri.assistant.car.HeadUnitMenu
import com.n3ri.assistant.car.MenuRun
import com.n3ri.assistant.car.MenuStep
import com.n3ri.assistant.car.ServerCommand
import com.n3ri.assistant.car.Sight
import com.n3ri.assistant.wake.VoiceButton
import com.n3ri.assistant.wake.WakeWordService

/**
 * Taps in Android Auto and in the Claude app, and only after a trigger.
 * Here it reads nothing from other apps: each window and each node must belong to the target package. The tools of the
 * AI client read the open app only through tools/HandsFree.kt, which refuses the blocked apps.
 */
class PhoneControlService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private var job: Job? = null
    private var watchUntil = 0L

    /** The app that the owner had open before Claude. Android does not name it while Claude covers it. Stays in memory only. */
    @Volatile var lastApp: String? = null
    private val seenScreens = mutableSetOf<String>()

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = followCarRule()
    }
    private val followLater = Runnable { followCarRule() }

    override fun onServiceConnected() {
        store = Store.of(this)
        store.car = CarRule.afterBoot(store.car, BluetoothReceiver.bootCount(this))
        registerReceiver(
            screen,
            IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_ON)
            },
        )
        instance = this
        if (store.wakeOn && !WakeWordService.running) Notices.wakeOff(this)
        followCarRule()
    }

    /** Logs which screen of the Claude app opens after the wake phrase: the overlay or the full app. */
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val packageName = event.packageName?.toString()
        val screenClass = event.className?.toString()
        // Only activities count. Keyboards, notices and dialogs report themselves too.
        if (packageName != null && packageName != CLAUDE && screenClass != null && isActivity(packageName, screenClass)) lastApp = packageName
        if (SystemClock.elapsedRealtime() > watchUntil || event.packageName?.toString() != CLAUDE) return
        val screenName = event.className?.toString() ?: return
        if (seenScreens.add(screenName)) EventLog.add(this, "Claude zeigt: $screenName")
    }

    private fun isActivity(packageName: String, name: String) =
        runCatching { packageManager.getActivityInfo(ComponentName(packageName, name), 0) }.isSuccess

    fun watchClaude() {
        seenScreens.clear()
        watchUntil = SystemClock.elapsedRealtime() + WATCH_MS
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) {
            instance = null
            unregisterReceiver(screen)
        }
        main.removeCallbacksAndMessages(null)
        job = null
        return false
    }

    // Car

    fun followCarRule() {
        main.removeCallbacks(followLater)
        if (job != null) return
        when (val step = CarRule.next(store.car, isUnlocked(), System.currentTimeMillis(), store.minutesWithoutCar * 60_000L)) {
            CarStep.Start -> runServer(ServerCommand.START, byRule = true)
            CarStep.Stop -> runServer(ServerCommand.STOP, byRule = true)
            CarStep.AskUnlock -> Notices.askUnlock(this)
            is CarStep.Wait -> main.postDelayed(followLater, step.millis)
            CarStep.Nothing -> if (!store.car.connected) Notices.clearCar(this)
        }
    }

    fun runServer(command: ServerCommand, byRule: Boolean = false) {
        if (job != null) {
            EventLog.add(this, "Server-Befehl ${command.name} übersprungen, ein anderer läuft noch")
            return
        }
        val settings = SETTINGS_ACTIONS
            .map { Intent(it).setPackage(ANDROID_AUTO).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .firstOrNull { it.resolveActivity(packageManager) != null }
        if (settings == null) return serverFailed("Die Einstellungen von Android Auto sind nicht erreichbar")
        Notices.clearCar(this)
        EventLog.add(this, "Server ${if (command == ServerCommand.START) "starten" else "stoppen"}${if (byRule) " (automatisch)" else ""}")
        startActivity(settings)
        start(ServerJob(command, byRule))
    }

    private fun serverFailed(reason: String) {
        store.car = store.car.copy(hold = true)
        EventLog.add(this, reason)
        Notices.carProblem(this, reason)
    }

    private inner class ServerJob(command: ServerCommand, private val byRule: Boolean) : Job(ANDROID_AUTO, 20_000) {
        private val run = MenuRun(command)
        private var menuOpenedAt = 0L

        override fun step(nodes: List<AccessibilityNodeInfo>): Boolean {
            val seen = nodes.groupBy { minOf(HeadUnitMenu.read(it.text), HeadUnitMenu.read(it.contentDescription)) }
            val sight = seen.keys.minOrNull() ?: Sight.NOTHING
            val node = seen[sight]?.first()
            when (run.next(sight)) {
                MenuStep.TAP -> if (tap(node)) run.onTapped()
                MenuStep.OPEN_MENU -> if (SystemClock.elapsedRealtime() - menuOpenedAt > 1_500 && tap(node)) {
                    menuOpenedAt = SystemClock.elapsedRealtime()
                }
                MenuStep.WAIT -> Unit
                MenuStep.DONE -> {
                    succeed()
                    return true
                }
            }
            return false
        }

        private fun succeed() {
            val on = run.command == ServerCommand.START
            store.car = store.car.copy(
                serverOn = on,
                startedAt = if (on) System.currentTimeMillis() else 0,
                disconnectedAt = if (on) store.car.disconnectedAt else 0,
                hold = !on && !byRule,
            )
            EventLog.add(this@PhoneControlService, "Server ${if (on) "läuft" else "ist aus"}, laut Menü nach ${elapsed()} ms")
            // The first back closes the menu, the second one leaves the settings.
            performGlobalAction(GLOBAL_ACTION_BACK)
            main.postDelayed({
                performGlobalAction(GLOBAL_ACTION_BACK)
                if (on && byRule && store.openHeadunit) startOpenHeadunit()
            }, 500)
        }

        override fun failed(labels: List<String>) {
            serverFailed("Der Menüpunkt für den Server wurde nicht gefunden oder reagiert nicht")
            EventLog.add(this@PhoneControlService, "Android Auto zeigt: ${labels.joinToString(" | ")}")
        }
    }

    private fun startOpenHeadunit() {
        sendBroadcast(
            Intent("com.andrerinas.openheadunit.ACTION_START_SELF_MODE").setComponent(
                ComponentName(OPEN_HEADUNIT, "com.andrerinas.openheadunit.automation.AutomationReceiver"),
            ),
        )
        EventLog.add(this, "Open Headunit: Self-Mode angefordert")
    }

    // Claude

    fun tapVoiceMode() {
        if (job == null) start(VoiceJob())
    }

    private inner class VoiceJob : Job(CLAUDE, 8_000) {
        override fun step(nodes: List<AccessibilityNodeInfo>): Boolean {
            val button = VoiceButton.pick(nodes) { it.contentDescription ?: it.text } ?: return false
            if (!tap(button)) return false
            EventLog.add(this@PhoneControlService, "Sprachmodus angetippt nach ${elapsed()} ms")
            return true
        }

        override fun failed(labels: List<String>) =
            EventLog.add(this@PhoneControlService, "Kein Knopf für den Sprachmodus gefunden")
    }

    // Tapping

    private fun start(next: Job) {
        job = next
        main.postDelayed(next, TICK_MS)
    }

    private abstract inner class Job(private val target: String, private val limitMs: Long) : Runnable {
        private val start = SystemClock.elapsedRealtime()

        /** Returns true when the work is done. */
        abstract fun step(nodes: List<AccessibilityNodeInfo>): Boolean
        abstract fun failed(labels: List<String>)

        fun elapsed() = SystemClock.elapsedRealtime() - start

        override fun run() {
            val nodes = if (isUnlocked()) visibleNodes(target) else emptyList()
            val done = step(nodes)
            if (!done && elapsed() < limitMs) {
                main.postDelayed(this, TICK_MS)
                return
            }
            job = null
            if (!done) failed(nodes.mapNotNull { it.text ?: it.contentDescription }.map { it.toString().take(60) }.distinct().take(40))
            followCarRule()
        }
    }

    private fun visibleNodes(target: String): List<AccessibilityNodeInfo> {
        val found = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque(windows.mapNotNull { it.root })
        while (queue.isNotEmpty() && found.size < MAX_NODES) {
            val node = queue.removeFirst()
            if (node.packageName?.toString() != target || !node.isVisibleToUser) continue
            found += node
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::addLast)
        }
        return found
    }

    private fun tap(node: AccessibilityNodeInfo?): Boolean {
        var current = node
        repeat(MAX_PARENTS) {
            val candidate = current ?: return false
            if (candidate.isClickable) return candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            current = candidate.parent
        }
        return false
    }

    private fun isUnlocked() = !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
        getSystemService(PowerManager::class.java).isInteractive

    companion object {
        const val CLAUDE = "com.anthropic.claude"
        private const val ANDROID_AUTO = "com.google.android.projection.gearhead"
        private const val OPEN_HEADUNIT = "com.andrerinas.headunitrevived"
        private val SETTINGS_ACTIONS = listOf(
            "com.android.settings.action.IA_SETTINGS",
            "com.google.android.projection.gearhead.SETTINGS",
        )
        private const val TICK_MS = 300L
        private const val WATCH_MS = 8_000L
        private const val MAX_NODES = 600
        private const val MAX_PARENTS = 6

        /** Set while the owner has the accessibility service on. Main thread only. */
        var instance by mutableStateOf<PhoneControlService?>(null)
            private set
    }
}
