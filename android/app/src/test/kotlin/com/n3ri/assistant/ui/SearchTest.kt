package com.n3ri.assistant.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTest {
    private val place = Place(null, More.TOOLS)
    private val entries = listOf(
        Entry("Steckdose", "Was Claude darf, Licht", place, "Funktion"),
        Entry("Hue-Licht", "Was Claude darf", place),
        Entry("Philips Hue", "Geräte", place, "Lampe Bridge"),
        Entry("Licht aus", "Abläufe", place),
        Entry("WLAN", "Handy", place, "Wi-Fi"),
    )

    private fun titles(query: String) = find(entries, query).map { it.title }

    @Test
    fun bestMatchComesFirst() = assertEquals(listOf("Licht aus", "Hue-Licht", "Steckdose"), titles("licht"))

    @Test
    fun otherNamesWork() {
        assertEquals(listOf("Philips Hue"), titles("Lampe"))
        assertEquals(listOf("WLAN"), titles("wifi"))
    }

    @Test
    fun umlautsAndCapitalsDoNotMatter() = assertEquals(listOf("Licht aus"), titles("ABLAUFE"))

    @Test
    fun eachWordMustMatch() {
        assertEquals(listOf("Licht aus"), titles("licht abläufe"))
        assertEquals(emptyList<String>(), titles("licht wlan"))
    }

    @Test
    fun emptyQueryFindsNothing() = assertEquals(emptyList<String>(), titles("  "))
}
