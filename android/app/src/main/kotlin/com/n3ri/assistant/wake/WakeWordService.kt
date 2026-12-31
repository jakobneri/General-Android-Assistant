package com.n3ri.assistant.wake

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.Notices
import com.n3ri.assistant.PhoneControlService
import com.n3ri.assistant.R
import com.n3ri.assistant.StartMethod
import com.n3ri.assistant.Store
import com.n3ri.assistant.battery.BatteryTrial

/** Listens for the wake phrase and gives the microphone to the Claude app when it hears it. */
class WakeWordService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var audio: AudioManager
    private var worker: Worker? = null
    private var trial: BatteryTrial? = null
    private var handover: Handover? = null

    private val power = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = restartSegment()
    }

    override fun onCreate() {
        super.onCreate()
        store = Store.of(this)
        audio = getSystemService(AudioManager::class.java)
        registerReceiver(
            power,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                store.wakeOn = false
                stopSelf()
            }
            ACTION_PHASE -> nextPhase()
            ACTION_TEST -> main.postDelayed(::test, TEST_DELAY_MS)
            else -> begin()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        try {
            startForeground(
                Notices.LISTENING,
                Notices.listening(this, getString(R.string.notice_listening_text)),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: RuntimeException) {
            // Android refuses the microphone if the app is not visible.
            EventLog.add(this, "Lauschen nicht möglich: ${e.message}")
            Notices.wakeOff(this)
            stopSelf()
            return
        }
        Notices.clearWakeOff(this)
        running = true
        stopTrial()
        stopListening()
        endHandover()
        startListening()
        if (store.trialEndsAt > System.currentTimeMillis()) startTrial()
    }

    override fun onDestroy() {
        running = false
        unregisterReceiver(power)
        main.removeCallbacksAndMessages(null)
        stopTrial()
        endHandover()
        stopListening()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null

    // Listening

    private fun startListening() {
        if (worker != null) return
        worker = Worker().also { it.start() }
    }

    private fun resumeListening() {
        if (handover == null && trial?.listening != false) startListening()
    }

    private fun stopListening() {
        worker?.let {
            it.active = false
            it.join(JOIN_MS)
        }
        worker = null
    }

    private inner class Worker : Thread("wake-word") {
        @Volatile var active = true

        @SuppressLint("MissingPermission") // checked below
        override fun run() {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return fail("Die Mikrofon-Berechtigung fehlt")
            }
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            var record: AudioRecord? = null
            try {
                Detector(assets, store.sensitivity).use { detector ->
                    val bytes = maxOf(
                        AudioRecord.getMinBufferSize(
                            Detector.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        ),
                        BUFFER_BYTES,
                    )
                    record = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION, Detector.SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bytes,
                    ).also { it.startRecording() }
                    val pcm = ShortArray(SpeechGate.CLOSED_BLOCK)
                    var loudAt = 0L
                    while (active) {
                        val count = record.read(pcm, 0, detector.nextBlock)
                        if (count < 0) error("AudioRecord $count")
                        if (count == 0) continue
                        val readAt = SystemClock.elapsedRealtime()
                        val heard = detector.accept(FloatArray(count) { pcm[it] / 32768f })
                        if (detector.isLoud) loudAt = readAt
                        if (heard && active) {
                            // The signal and the free microphone come first, the model closes after that.
                            WakeActivity.vibrate(this@WakeWordService)
                            record.release()
                            val delay = SystemClock.elapsedRealtime() - loudAt
                            main.post { if (worker === this) onHeard("„Hey Claude“ erkannt $delay ms nach dem letzten Ton") }
                            break
                        }
                    }
                }
            } catch (e: Exception) {
                if (active) fail("Mikrofon-Fehler: ${e.message}")
            } finally {
                record?.release()
            }
        }

        private fun fail(reason: String) {
            main.post {
                if (worker !== this) return@post
                worker = null
                EventLog.add(this@WakeWordService, reason)
                main.postDelayed({ if (running) resumeListening() }, RETRY_MS)
            }
        }
    }

    private fun test() {
        if (handover != null) return
        stopListening()
        WakeActivity.vibrate(this)
        onHeard("Test ohne Sprache")
    }

    private fun onHeard(reason: String) {
        worker = null
        val keyguard = getSystemService(android.app.KeyguardManager::class.java)
        val locked = keyguard.isKeyguardLocked
        val state = when {
            keyguard.isDeviceLocked -> "gesperrt"
            locked -> "entsperrt, Sperrbildschirm noch zu"
            else -> "entsperrt"
        }
        EventLog.add(this, "$reason, Handy $state")
        restartSegment()
        PhoneControlService.instance?.watchClaude()
        val inUse = !locked && getSystemService(android.os.PowerManager::class.java).isInteractive
        if (!inUse || Store.of(this).startMethod != StartMethod.ASSIST || !PowerButtonAssist.launch(this)) {
            // The accessibility service gives the app the right to open a screen from the background.
            val source: Context = PhoneControlService.instance ?: this
            source.startActivity(WakeActivity.intent(this))
        }
        handover = Handover().also { main.post(it) }
    }

    private fun endHandover() {
        handover?.let(main::removeCallbacks)
        handover = null
    }

    /** Waits until the Claude app has finished with the microphone. Also measures how fast it started. */
    private inner class Handover : Runnable {
        private val start = SystemClock.elapsedRealtime()
        private var lastUse = start
        private var taken = false

        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (audio.activeRecordingConfigurations.isNotEmpty()) {
                lastUse = now
                if (!taken) {
                    taken = true
                    EventLog.add(this@WakeWordService, "Mikrofon übernommen nach ${now - start} ms")
                }
            }
            val patience = if (taken) QUIET_MS else NO_START_MS
            if (now - lastUse < patience) {
                main.postDelayed(this, if (taken) 1_000 else 100)
                return
            }
            if (!taken) EventLog.add(this@WakeWordService, "Keine App hat das Mikrofon übernommen")
            handover = null
            resumeListening()
        }
    }

    // Battery trial: listening and pause take turns, so that both see the same phone.

    private fun startTrial() {
        trial = BatteryTrial(store.totals, listening = true)
        restartSegment()
        scheduleNextPhase()
    }

    private fun nextPhase() {
        val current = trial ?: return
        closeSegment()
        if (System.currentTimeMillis() >= store.trialEndsAt) {
            trial = null
            EventLog.add(this, "Akku-Messung beendet")
            resumeListening()
            return
        }
        current.listening = !current.listening
        if (current.listening) {
            resumeListening()
        } else {
            stopListening()
        }
        restartSegment()
        scheduleNextPhase()
    }

    private fun stopTrial() {
        closeSegment()
        trial = null
        getSystemService(AlarmManager::class.java).cancel(phaseIntent())
    }

    /** Only time with the screen off and no charger counts. */
    private fun restartSegment() {
        val current = trial ?: return
        closeSegment()
        val dark = !getSystemService(PowerManager::class.java).isInteractive
        val battery = getSystemService(BatteryManager::class.java)
        if (dark && !battery.isCharging && !plugged() && handover == null) {
            current.open(SystemClock.elapsedRealtime(), charge())
        }
    }

    private fun closeSegment() {
        val current = trial ?: return
        val level = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        current.close(SystemClock.elapsedRealtime(), charge(), level)
        store.totals = current.totals
    }

    private fun plugged(): Boolean =
        registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0

    private fun charge(): Long =
        getSystemService(BatteryManager::class.java).getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)

    private fun scheduleNextPhase() = getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
        AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + BatteryTrial.PHASE_MS, phaseIntent(),
    )

    private fun phaseIntent() = PendingIntent.getService(
        this, 1, Intent(this, WakeWordService::class.java).setAction(ACTION_PHASE), PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val ACTION_STOP = "stop"
        private const val ACTION_PHASE = "phase"
        private const val ACTION_TEST = "test"
        private const val TEST_DELAY_MS = 5_000L
        private const val BUFFER_BYTES = 64_000 // 2 s
        private const val JOIN_MS = 1_500L
        private const val RETRY_MS = 10_000L
        private const val QUIET_MS = 5_000L
        private const val NO_START_MS = 10_000L

        var running by mutableStateOf(false)
            private set

        /** Call this only while the app is visible. It also applies changed settings. */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, WakeWordService::class.java))
        }

        /** Starts the Assistant after 5 seconds, as if the wake phrase was heard. */
        fun test(context: Context) {
            context.startService(Intent(context, WakeWordService::class.java).setAction(ACTION_TEST))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }
    }
}
