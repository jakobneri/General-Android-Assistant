package com.n3ri.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenTest {
    private fun node(text: String? = null, vararg children: Seen<Unit>) = Seen(Unit, text, children = children.toList())
    private fun switch(on: Boolean, text: String? = null) = Seen(Unit, text, "android.widget.Switch", on)
    private fun Seen<Unit>.views() = all().toList()

    @Test
    fun `each row has one time and one switch`() {
        val list = node(
            null,
            node(null, node("6:30"), node("Mo–Fr"), node("Arbeit"), switch(true)),
            node(null, node(null, node("22:00"), node("Morgen")), switch(false, "Wecker um 22:00")),
            node("Wecker"),
        )
        assertEquals(listOf("06:30, Mo–Fr, Arbeit, an", "22:00, Morgen, aus"), rows(list.views()).map { it.toString() })
    }

    @Test
    fun `an open row with more boxes is still one alarm`() {
        val box = Seen(Unit, "Vibration", "android.widget.CheckBox", true)
        val open = node(null, node(null, node("06:30"), switch(true)), node(null, box, node("Löschen")))
        val row = rows(node(null, open, node(null, node("07:00"), switch(false))).views())
        assertEquals(listOf("06:30", "07:00"), row.map { it.time })
    }

    @Test
    fun `a single alarm on the screen is found`() {
        assertEquals(1, rows(node(null, node(null, node("06:30"), switch(true))).views()).size)
    }

    @Test
    fun `the switch belongs to the row with the name`() {
        val label = Regex("(?i).*(wlan|wi-?fi).*")
        val page = node(null, node(null, node("Flugmodus"), switch(false)), node(null, node("WLAN"), switch(true)))
        assertEquals(true, radioSwitch(page.views(), label, true)?.checked)
        assertNull(radioSwitch(page.views(), label, false))
    }
}
