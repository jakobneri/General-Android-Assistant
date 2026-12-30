package com.n3ri.assistant.car

import android.app.Activity
import android.app.KeyguardManager
import android.os.Bundle
import com.n3ri.assistant.PhoneControlService

/** Opens from the car notification, asks for the unlock and lets the car rule continue. */
class UnlockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) return proceed()
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = proceed()
                override fun onDismissCancelled() = finish()
                override fun onDismissError() = finish()
            },
        )
    }

    private fun proceed() {
        PhoneControlService.instance?.followCarRule()
        finish()
    }
}
