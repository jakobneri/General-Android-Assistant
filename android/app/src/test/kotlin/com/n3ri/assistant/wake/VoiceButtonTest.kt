package com.n3ri.assistant.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceButtonTest {
    @Test
    fun prefersTheVoiceModeOverDictation() {
        assertEquals("Sprachmodus starten", pick("Spracheingabe", "Senden", "Sprachmodus starten"))
        assertEquals("Use voice mode", pick("Voice input", "Use voice mode"))
        assertNull(pick("Diktieren", "Spracheingabe", "Senden"))
    }

    private fun pick(vararg labels: String) = VoiceButton.pick(labels.toList()) { it }
}
