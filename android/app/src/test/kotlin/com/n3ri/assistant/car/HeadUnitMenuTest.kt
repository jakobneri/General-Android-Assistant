package com.n3ri.assistant.car

import org.junit.Assert.assertEquals
import org.junit.Test

class HeadUnitMenuTest {
    @Test
    fun readsEnglishAndGermanLabels() {
        for (label in listOf("Start head unit server", "Headunit-Server starten", "Server der Haupteinheit starten")) {
            assertEquals(label, Sight.START_ITEM, HeadUnitMenu.read(label))
        }
        for (label in listOf("Stop head unit server", "Headunit-Server beenden", "Headunit-Server stoppen", "Server deaktivieren")) {
            assertEquals(label, Sight.STOP_ITEM, HeadUnitMenu.read(label))
        }
        assertEquals(Sight.MENU_BUTTON, HeadUnitMenu.read("Weitere Optionen"))
        for (label in listOf(null, "", "Automatisch starten", "Entwicklereinstellungen", "Server")) {
            assertEquals(Sight.NOTHING, HeadUnitMenu.read(label))
        }
    }

    @Test
    fun tapsOnceAndWaitsForTheProof() {
        val run = MenuRun(ServerCommand.START)
        assertEquals(MenuStep.OPEN_MENU, run.next(Sight.MENU_BUTTON))
        assertEquals(MenuStep.TAP, run.next(Sight.START_ITEM))
        run.onTapped()
        assertEquals(MenuStep.WAIT, run.next(Sight.START_ITEM))
        assertEquals(MenuStep.OPEN_MENU, run.next(Sight.MENU_BUTTON))
        assertEquals(MenuStep.DONE, run.next(Sight.STOP_ITEM))
    }

    @Test
    fun leavesARunningServerAlone() {
        assertEquals(MenuStep.DONE, MenuRun(ServerCommand.START).next(Sight.STOP_ITEM))
        assertEquals(MenuStep.DONE, MenuRun(ServerCommand.STOP).next(Sight.START_ITEM))
    }
}
