package com.n3ri.assistant

import android.app.Application
import com.n3ri.assistant.briefing.Briefing
import com.n3ri.assistant.link.Link
import com.n3ri.assistant.routine.Routines

/** The accessibility service keeps this process alive, so the link needs no service of its own. */
class AssistantApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Link.of(this).follow()
        Briefing.of(this).follow()
        Routines.of(this).scheduleAll()
    }
}
