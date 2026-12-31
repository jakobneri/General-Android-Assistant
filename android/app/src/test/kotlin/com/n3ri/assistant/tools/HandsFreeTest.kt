package com.n3ri.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsFreeTest {
    private fun text(text: String) = Seen(Unit, text)
    private fun area(vararg children: Seen<Unit>) = Seen(Unit, null, children = children.toList())
    private fun button(text: String?, vararg children: Seen<Unit>) = Seen(Unit, text, clickable = true, children = children.toList())

    private val page = area(
        text("Startseite"),
        button(null, text("Katzen\n[antippbar] Falsch"), area(text("3 Minuten")), button("Mehr")),
        button(null),
        button("Katzen 2"),
        Seen(Unit, "Autoplay", "android.widget.Switch", true),
    )
    private val items = items(listOf(page))

    @Test
    fun `the screen becomes a list from top to bottom`() {
        assertEquals(
            listOf("Startseite", "[antippbar] Katzen / [antippbar] Falsch, 3 Minuten", "[antippbar] Mehr", "[antippbar] Katzen 2", "[Schalter an] Autoplay"),
            items.map { it.toString() },
        )
    }

    @Test
    fun `an element is found by a part of its text`() {
        assertEquals("Katzen 2", choose(items, "katzen 2", 0).label)
        assertEquals("Katzen 2", choose(items, "Katzen", 2).label)
        assertThrows(ToolProblem::class.java) { choose(items, "Katzen", 0) }
        assertThrows(ToolProblem::class.java) { choose(items, "Katzen", 3) }
        assertThrows(ToolProblem::class.java) { choose(items, "Startseite", 0) }
        assertThrows(ToolProblem::class.java) { choose(items, "Hunde", 0) }
    }

    @Test
    fun `sending, buying and agreeing need a yes`() {
        for (label in listOf("Senden", "Nachricht senden", "Jetzt kaufen", "Löschen", "Videoanruf", "Installieren", "OK, zulassen", "Sign in", "Place order", "Bezahlen, 12,99 € mit der gespeicherten Karte, Lieferung morgen zwischen 8 und 12 Uhr")) {
            assertTrue(label, needsYes(label))
        }
        for (label in listOf("Katzen 2", "Sendungen A bis Z", "Weiter", "Abspielen", "Startseite", "Ein sehr langer Titel über Katzen und Hunde, in dem jemand am Ende etwas kaufen will")) {
            assertFalse(label, needsYes(label))
        }
    }

    @Test
    fun `banking and password apps are off limits`() {
        for ((id, name) in listOf(
            "de.sparkasse.app" to "Sparkasse", "com.example.x" to "Meine Bank", "com.x8bit.bitwarden" to "Bitwarden", "de.number26.android" to "N26",
            "com.ingdiba.bankingapp" to "ING", "com.google.android.apps.walletnfcrel" to "Google Wallet", "com.google.android.apps.authenticator2" to "Authenticator",
        )) {
            assertTrue(name, isSensitive(id, name))
        }
        for ((id, name) in listOf("com.google.android.youtube" to "YouTube", "com.whatsapp" to "WhatsApp", "com.spotify.music" to "Spotify", "com.amazon.kindle" to "Kindle")) {
            assertFalse(name, isSensitive(id, name))
        }
    }
}
