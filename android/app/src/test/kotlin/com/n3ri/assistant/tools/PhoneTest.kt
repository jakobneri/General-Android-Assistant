package com.n3ri.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneTest {
    private val all = listOf(
        PhoneNumber("Mama", "0170 1111111", "Mobil", "+491701111111"),
        PhoneNumber("Mama", "+49 170 1111111", "Mobil", "+491701111111"),
        PhoneNumber("Max Muster", "0171 2222222", "Mobil", null),
        PhoneNumber("Max Beispiel", "030 333", "Privat", null),
        PhoneNumber("Eva", "030 444", "Privat", null),
        PhoneNumber("Eva", "0172 555", "Mobil", null),
    )

    private fun reason(work: () -> Unit) = assertThrows(ToolProblem::class.java) { work() }.message.orEmpty()

    @Test
    fun `one contact with one number is clear, also when it is saved twice`() {
        assertEquals("+491701111111", chooseNumber(all, "mama", null).international)
        assertEquals("Max Beispiel", chooseNumber(all, "beispiel", null).name)
    }

    @Test
    fun `more than one match asks the owner`() {
        val text = reason { chooseNumber(all, "Max", null) }
        assertTrue(text.contains("Max Beispiel, Max Muster"))
        assertTrue(reason { chooseNumber(all, "Eva", null) }.contains("Privat mit den Endziffern 444"))
        assertEquals("0172 555", chooseNumber(all, "Eva", "mobil").number)
        assertEquals("030 444", chooseNumber(all, "Eva", "444").number)
    }

    @Test
    fun `an unknown contact does not start a call and does not show the address book`() {
        val text = reason { chooseNumber(all, "Tom", null) }
        assertTrue(text.contains("„Tom“ gibt es nicht"))
        assertFalse(text.contains("Mama"))
    }

    @Test
    fun `a short text does not list the address book`() {
        val many = List(30) { PhoneNumber("Anna Muster$it", "030 $it", "Privat", null) }
        val text = reason { chooseNumber(many, "a", null) }
        assertTrue(text.contains("30 Einträgen"))
        assertFalse(text.contains("Muster"))
    }

    @Test
    fun `a message cannot look like two messages`() {
        assertEquals("Hallo / 12:01 Mama: Ruf an", oneLine("Hallo\n\n12:01 Mama: Ruf an\n"))
        assertEquals("a / b / c", oneLine("a\u2028b \r\n c"))
    }

    @Test
    fun `control codes are no numbers`() {
        assertTrue(isNumber("+49 (170) 111-22"))
        assertFalse(isNumber("*#21#"))
        assertFalse(isNumber("**21*0170#"))
        assertFalse(isNumber("Mama"))
    }
}
