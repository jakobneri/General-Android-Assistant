package com.n3ri.assistant.wake

import android.app.SearchManager
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import com.n3ri.assistant.EventLog

/**
 * Starts the default assistant the way Android does it for a long press on the power button.
 * SearchManager.launchAssist is a system API without a permission check in Android 16. The list of
 * non-SDK interfaces allows it for apps, but it is not in the public SDK, hence the reflection.
 */
object PowerButtonAssist {
    /** Value of AssistUtils.INVOCATION_TYPE_POWER_BUTTON_LONG_PRESS. */
    private const val POWER_BUTTON_LONG_PRESS = 6

    /** Returns false if this Android version refuses the call. */
    fun launch(context: Context): Boolean {
        val args = Bundle().apply {
            putInt("invocation_type", POWER_BUTTON_LONG_PRESS)
            putLong("android.intent.extra.TIME", SystemClock.uptimeMillis())
        }
        return try {
            SearchManager::class.java.getMethod("launchAssist", Bundle::class.java)
                .invoke(context.getSystemService(SearchManager::class.java), args)
            EventLog.add(context, "Assistent wie mit Ein/Aus aufgerufen")
            true
        } catch (e: ReflectiveOperationException) {
            EventLog.add(context, "Aufruf wie mit Ein/Aus nicht möglich: ${e.cause ?: e}")
            false
        }
    }
}
