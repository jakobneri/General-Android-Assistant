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
        for (label in listOf("Senden", "Nachricht senden", "Jetzt kaufen", "Löschen", "Videoanruf", "Installieren", "OK, zulassen", "Sign in", "Place order", "Nummer wählen", "Dial", "Zurückrufen", "Gruppenanruf", "Beitreten", "Sofortkauf", "be\u00ADstellen", "Sen\u200Bden", "Antworten", "Teilen", "Ja", "OK", "Rückruf", "Einverstanden", "Bezahlen, 12,99 € mit der gespeicherten Karte, Lieferung morgen zwischen 8 und 12 Uhr")) {
            assertTrue(label, needsYes(button(label)))
        }
        for (label in listOf("Katzen 2", "Sendungen A bis Z", "Weiter", "Abspielen", "Startseite", "Januar", "Ein sehr langer Titel über Katzen und Hunde, in dem jemand am Ende etwas kaufen will")) {
            assertFalse(label, needsYes(button(label)))
        }
    }

    @Test
    fun `the question shows who gets what, and a change ends the yes`() {
        fun chat(name: String, draft: String) = Seen(
            Unit, null,
            children = listOf(
                Seen(Unit, "Alte Nachricht", top = 500),
                Seen(Unit, null, top = 900, children = listOf(Seen(Unit, draft, input = true, top = 900), Seen(Unit, "Senden", clickable = true, top = 900))),
                Seen(Unit, name, clickable = true, top = 50),
            ),
        )
        fun scene(root: Seen<Unit>) = sceneOf("com.whatsapp", listOf(root), choose(items(listOf(root)), "Senden", 0))
        val scene = scene(chat("Anna", "Bis gleich"))
        val question = scene.question("WhatsApp")!!
        assertTrue(question, question.contains("Oben steht: „Anna") && question.contains("Eingegeben ist: „Bis gleich“"))
        assertEquals(scene, scene(chat("Anna", "Bis gleich")))
        assertFalse(scene == scene(chat("Ben", "Bis gleich")))
        assertFalse(scene == scene(chat("Anna", "Etwas anderes")))
    }

    @Test
    fun `equal buttons show their row`() {
        fun row(name: String) = area(text(name), button("Löschen"))
        val roots = listOf(area(row("Eins"), row("Zwei")))
        val scene = sceneOf("x", roots, choose(items(roots), "Löschen", 2))
        assertTrue(scene.question("X")!!.contains("In der Zeile: „Zwei, Löschen“"))
    }

    @Test
    fun `each part of an element and its hidden names count`() {
        assertTrue(needsYes(button(null, text("Ein langer Produktname mit vielen Wörtern, der weit über sechzig Zeichen geht"), text("Jetzt kaufen"))))
        assertTrue(needsYes(Seen(Unit, "→", clickable = true, also = "Senden")))
        assertTrue(needsYes(Seen(Unit, "Lähetä", clickable = true, id = "btnSend")))
        assertFalse(needsYes(button("Katzen", button("Teilen"))))
        assertEquals("→, Senden", items(listOf(Seen(Unit, "→", clickable = true, also = "Senden"))).single().label)
    }

    @Test
    fun `a page needs a readable address, and its buttons need a yes`() {
        fun page(address: String?) = listOf(area(Seen(Unit, address, id = "url_bar"), button("Weiter")))
        val link = button("Weiter")
        assertFalse(webNeedsYes(page("example.org/a"), link))
        assertTrue(webNeedsYes(page("example.org"), Seen(Unit, "Weiter", "android.widget.Button", clickable = true)))
        assertTrue(webNeedsYes(page(null), link))
        assertTrue(webNeedsYes(page("Suchen"), link))
        assertTrue(isSensitive("", addressesOf(page("https://www.ing.de/konto")).single()))
        assertFalse(isSensitive("", addressesOf(page("example.org")).single()))
    }

    @Test
    fun `a picture without a text has a name and a place, and needs a yes`() {
        val picture = Seen(Unit, null, clickable = true, id = "mini_player", spot = spotOf(950, 2000, 1080, 2410))
        assertEquals("[antippbar] ohne Text: mini_player, unten rechts", items(listOf(picture)).single().toString())
        assertTrue(needsYes(picture))
        assertEquals("Mitte", spotOf(540, 1200, 1080, 2410))
        assertEquals("oben links", spotOf(10, 10, 1080, 2410))
    }

    @Test
    fun `the next element can have one of several names`() {
        val player = items(listOf(area(button("Pause"), button("Enter fullscreen"))))
        assertEquals("Enter fullscreen", nextOf(player, listOf("Vollbild", "fullscreen"))?.label)
        assertEquals(null, nextOf(player, listOf("Vollbild")))
    }

    @Test
    fun `a contact in a long list still gets a question`() {
        val status = "Hey there! I am using WhatsApp and this is a rather long status that goes on and on for more than a hundred characters in total"
        val contacts = (1..12).map { button(null, text("Kontakt $it"), text(status)) }
        val roots = listOf(area(text("Kontakt auswählen und eine sehr lange Überschrift dazu"), area(*contacts.toTypedArray())))
        val question = sceneOf("com.whatsapp", roots, choose(items(roots), "Kontakt 3", 0)).question("WhatsApp")
        assertTrue(question, question != null && question.contains("antippen: „Kontakt 3,") && question.length <= 300)
    }

    @Test
    fun `a typed text is whole in the question or there is none`() {
        fun question(draft: String): String? {
            val roots = listOf(area(button("Anna Beispiel, zuletzt online"), Seen(Unit, draft, input = true), button("Senden")))
            return sceneOf("com.whatsapp", roots, choose(items(roots), "Senden", 0)).question("WhatsApp")
        }
        val draft = "Ich komme etwas später, ".repeat(5).trim()
        assertTrue(question(draft)!!.contains(draft))
        assertEquals(null, question("Ich komme etwas später, ".repeat(12)))
    }

    @Test
    fun `a full question keeps a long text, and only a running clock may change`() {
        fun scene(top: String, draft: String) = listOf(area(text(top), Seen(Unit, draft, input = true), button("Senden"))).let { sceneOf("x", it, choose(items(it), "Senden", 0)) }
        val draft = "Ein langer Text. ".repeat(40).trim()
        assertTrue(scene("0:35", draft).fullQuestion("X").contains(draft))
        assertTrue(scene("0:35", draft).sameAs(scene("0:41", draft)))
        assertFalse(scene("Anna", draft).sameAs(scene("Ben", draft)))
        assertFalse(scene("0:35", "um 10:00").sameAs(scene("0:35", "um 11:00")))
    }

    @Test
    fun `a hidden page does not tell its texts in an error`() {
        val problem = assertThrows(ToolProblem::class.java) { choose(items, "Katzen", 0, hidden = true) }
        assertEquals("„Katzen“ passt zu 2 Elementen. Gib mehr Text oder „position“ an.", problem.message)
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
