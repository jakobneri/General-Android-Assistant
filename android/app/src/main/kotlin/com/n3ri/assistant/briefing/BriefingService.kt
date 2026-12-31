package com.n3ri.assistant.briefing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.R
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Reads the briefing aloud, as loud as an alarm. The speech engine writes files and this service plays them, because
 * Android silences sound from the background, and only this service has the right to play.
 */
class BriefingService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val sound = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(sound)
        .setOnAudioFocusChangeListener({ if (it < 0) stopSelf() }, main).build()
    private var engine: TextToSpeech? = null
    private var player: MediaPlayer? = null
    private var files = emptyList<File>()

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTICE, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (intent?.action == STOP) {
            stopSelf()
        } else if (!running) {
            running = true
            // The engine and the phone get this long, the weather included.
            main.postDelayed({ fail("Die Sprachausgabe antwortet nicht") }, ENGINE_MS)
            thread {
                val text = Briefing.of(this).script()
                main.post { if (running) speak(text) }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacksAndMessages(null)
        player?.release()
        engine?.shutdown()
        getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus)
        files.forEach(File::delete)
    }

    private fun speak(text: String) {
        engine = TextToSpeech(this) { status -> main.post { if (running) write(status, text) } }
    }

    private fun write(status: Int, text: String) {
        val engine = engine ?: return
        if (status != TextToSpeech.SUCCESS || engine.setLanguage(Locale.GERMANY) < TextToSpeech.LANG_AVAILABLE) {
            return fail("Es gibt keine deutsche Sprachausgabe")
        }
        val parts = parts(text, TextToSpeech.getMaxSpeechInputLength() - 1)
        files = parts.indices.map { File(cacheDir, "briefing$it.wav") }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit

            override fun onDone(id: String?) {
                if (id == files.lastIndex.toString()) main.post { if (running) begin() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                main.post { fail("Die Sprachausgabe hat einen Fehler") }
            }
        })
        parts.forEachIndexed { index, part -> engine.synthesizeToFile(part, null, files[index], index.toString()) }
    }

    private fun begin() {
        main.removeCallbacksAndMessages(null)
        val granted = getSystemService(AudioManager::class.java).requestAudioFocus(focus)
        if (granted != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return fail("Android lässt gerade keinen Ton zu")
        EventLog.add(this, "Briefing: wird vorgelesen")
        play(0)
    }

    private fun play(index: Int) {
        player?.release()
        player = null
        val file = files.getOrNull(index) ?: return stopSelf()
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(sound)
                setDataSource(file.path)
                setOnCompletionListener { play(index + 1) }
                setOnErrorListener { _, _, _ ->
                    fail("Der Ton lässt sich nicht abspielen")
                    true
                }
                prepare()
                start()
            }
        } catch (_: IOException) {
            fail("Der Ton lässt sich nicht abspielen")
        }
    }

    private fun fail(reason: String) {
        if (!running) return
        EventLog.add(this, "Briefing: $reason")
        stopSelf()
    }

    private fun notice(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.field_briefing), NotificationManager.IMPORTANCE_LOW),
        )
        val stop = PendingIntent.getService(this, 0, stopping(this), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(getString(R.string.field_briefing))
            .setContentText(getString(R.string.briefing_tap_to_stop))
            .setContentIntent(stop)
            .setDeleteIntent(stop)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null, getString(R.string.stop), stop).build())
            .build()
    }

    companion object {
        private const val NOTICE = 40
        private const val CHANNEL = "briefing"
        private const val STOP = "stop"
        private const val ENGINE_MS = 40_000L

        var running by mutableStateOf(false)
            private set

        /** Only while the app is open. */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, BriefingService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BriefingService::class.java))
        }

        private fun stopping(context: Context) = Intent(context, BriefingService::class.java).setAction(STOP)
    }
}
