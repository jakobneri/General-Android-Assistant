package com.n3ri.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class AppsTest {
    private val apps = listOf(
        "YouTube" to "com.google.android.youtube", "YouTube Music" to "com.google.android.apps.youtube.music", "Uhr" to "com.google.android.deskclock",
        "Google Maps" to "com.google.android.apps.maps", "Rechner" to "com.google.android.calculator", "Open Headunit" to "x.y",
        "Café Finder" to "a.b", "DB Navigator" to "de.hafas.android.db", "Spotify" to "com.spotify.music",
    ).map { (name, id) -> App(name, id, "Main") }

    private fun find(wanted: String) = findApps(apps, wanted).map { it.name }

    @Test
    fun `a spoken name finds its app`() {
        assertEquals(listOf("YouTube"), find("youtube"))
        assertEquals(listOf("YouTube"), find("You Tube"))
        assertEquals(listOf("YouTube Music"), find("youtube music"))
        assertEquals(listOf("YouTube Music"), find("die YouTube Music App"))
        assertEquals(listOf("Google Maps"), find("Maps"))
        assertEquals(listOf("Café Finder"), find("cafe finder"))
    }

    @Test
    fun `a name that was heard wrong still fits`() {
        assertEquals(listOf("Spotify"), find("Spottifei"))
        assertEquals(listOf("Open Headunit"), find("Open Head Unit"))
        assertEquals(listOf("DB Navigator"), find("DB Navigater"))
        assertEquals(listOf("Rechner"), find("Calculator"))
    }

    @Test
    fun `an unknown or unclear name starts nothing`() {
        assertEquals(emptyList<String>(), find("Minecraft"))
        assertEquals(emptyList<String>(), find("  "))
        assertEquals(2, findApps(apps + App("Notizen", "a.a", "M") + App("Notizen", "b.b", "M"), "Notizen").size)
    }
}
