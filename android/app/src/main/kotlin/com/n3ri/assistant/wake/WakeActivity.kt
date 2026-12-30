package com.n3ri.assistant.wake

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager
import android.view.View
import android.widget.Toast
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.PhoneControlService
import com.n3ri.assistant.R
import com.n3ri.assistant.StartMethod
import com.n3ri.assistant.Store

/**
 * Invisible screen that starts the Claude app, also above the lock screen.
 * [Activity.showAssist] is the public way to start the default assistant, but Claude answers it
 * with its full app. It is only the fallback for [PowerButtonAssist].
 */
class WakeActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(View(this))
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        vibrate(this)
        main.postDelayed(::finish, TIMEOUT_MS)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || started) return
        started = true
        when (Store.of(this).startMethod) {
            StartMethod.ASSIST -> openLockScreenIfTrusted(::startAssistant)
            StartMethod.TAP -> openClaude()
        }
    }

    /**
     * Extend Unlock can keep the phone unlocked behind the lock screen. Claude still asks for an
     * unlock then, so the lock screen goes first. A phone that needs the PIN stays locked.
     */
    private fun openLockScreenIfTrusted(next: () -> Unit) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked || keyguard.isDeviceLocked) return next()
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = next()
                override fun onDismissCancelled() = failed()
                override fun onDismissError() = failed()
                private fun failed() {
                    EventLog.add(this@WakeActivity, "Sperrbildschirm ließ sich nicht schließen")
                    next()
                }
            },
        )
    }

    private fun startAssistant() {
        if (PowerButtonAssist.launch(this)) main.postDelayed(::finish, SESSION_MS) else callAssistant(attempt = 1)
    }

    /** Android refuses the call until this window is drawn, and the focus can arrive earlier than that. */
    private fun callAssistant(attempt: Int) {
        if (showAssist(Bundle())) {
            EventLog.add(this, "Assistent angenommen beim $attempt. Versuch")
            main.postDelayed(::finish, SESSION_MS)
        } else if (attempt < MAX_ATTEMPTS) {
            main.postDelayed({ callAssistant(attempt + 1) }, RETRY_MS)
        } else {
            EventLog.add(this, "Assistent abgelehnt nach $attempt Versuchen")
            Toast.makeText(this, R.string.assist_refused, Toast.LENGTH_LONG).show()
            openClaude()
        }
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun openClaude() {
        val launch = packageManager.getLaunchIntentForPackage(PhoneControlService.CLAUDE)
        if (launch == null) {
            EventLog.add(this, getString(R.string.log_claude_missing))
            finish()
            return
        }
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) return tapVoiceMode(launch)
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = tapVoiceMode(launch)
                override fun onDismissCancelled() = finish()
                override fun onDismissError() = finish()
            },
        )
    }

    private fun tapVoiceMode(launch: Intent) {
        startActivity(launch)
        val control = PhoneControlService.instance
        if (control == null) EventLog.add(this, getString(R.string.log_no_control)) else control.tapVoiceMode()
        finish()
    }

    companion object {
        private const val TIMEOUT_MS = 30_000L
        private const val SESSION_MS = 1_500L
        private const val RETRY_MS = 100L
        private const val MAX_ATTEMPTS = 25

        fun vibrate(context: Context) = context.getSystemService(VibratorManager::class.java).defaultVibrator
            .vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))

        fun intent(context: Context): Intent = Intent(context, WakeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
