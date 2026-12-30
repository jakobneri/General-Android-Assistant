package com.n3ri.assistant.tools

import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager

val flashlightSet = Tool(
    name = "flashlight_set",
    title = "Taschenlampe",
    description = "Schaltet die Taschenlampe des Handys ein oder aus.",
    parameters = parameters("on" to parameter("boolean", "true schaltet ein, false schaltet aus")),
    required = listOf("on"),
) { context, arguments ->
    val on = arguments.opt("on") as? Boolean ?: throw ToolProblem("„on“ muss true oder false sein.")
    val cameras = context.getSystemService(CameraManager::class.java)
    try {
        val camera = cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it)[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true
        } ?: throw ToolProblem("Dieses Handy hat keine Taschenlampe.")
        cameras.setTorchMode(camera, on)
    } catch (_: CameraAccessException) {
        throw ToolProblem("Eine andere App benutzt gerade die Kamera, deshalb lässt sich die Taschenlampe nicht schalten.")
    }
    if (on) "Die Taschenlampe ist an." else "Die Taschenlampe ist aus."
}
