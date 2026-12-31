package com.n3ri.assistant.tools

import android.app.KeyguardManager
import android.os.Handler
import android.os.Looper
import com.n3ri.assistant.Store
import com.n3ri.assistant.car.ServerCommand

val headUnitSet = Tool(
    name = "head_unit_set",
    title = "Headunit-Server",
    description = "Startet oder stoppt den Headunit-Server von Android Auto. Das Handy muss entsperrt sein.",
    parameters = parameters("on" to parameter("boolean", "true startet, false stoppt")),
    required = listOf("on"),
) { (context, arguments) ->
    val on = arguments.needSwitch()
    val service = control()
    if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
        throw ToolProblem("Das Handy ist gesperrt. Dafür muss es entsperrt sein.")
    }
    val store = Store.of(context)
    if (store.car.serverOn != on) {
        Handler(Looper.getMainLooper()).post { service.runServer(if (on) ServerCommand.START else ServerCommand.STOP) }
        if (!waitUntil(20_000) { store.car.serverOn == on }) throw ToolProblem("Der Headunit-Server hat nicht reagiert. Das Protokoll zeigt den Grund.")
    }
    "Der Headunit-Server ${if (on) "läuft" else "ist aus"}."
}
