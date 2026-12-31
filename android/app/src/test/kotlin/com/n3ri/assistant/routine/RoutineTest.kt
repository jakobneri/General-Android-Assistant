package com.n3ri.assistant.routine

import com.n3ri.assistant.tools.TOOLS
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineTest {
    private val light = Action("flashlight_set", JSONObject().put("on", true))
    private val volume = Action("volume_set", JSONObject().put("percent", 40))
    private val routine = Routine("1", "Auto", Trigger("AA", "Radio", true), listOf(light, volume))
    private fun tool(name: String) = TOOLS.first { it.name == name }

    @Test
    fun `a routine survives the storage`() {
        val tap = Routine("2", "Licht", null, listOf(light), on = false, inWidget = false)
        val (first, second) = Routine.list(Routine.text(listOf(routine, tap)))
        assertEquals(routine.trigger, first.trigger)
        assertEquals(listOf("Taschenlampe: an", "Lautstärke: 40"), first.actions.map(Action::describe))
        assertNull(second.trigger)
        assertFalse(second.on || second.inWidget)
    }

    @Test
    fun `only the chosen device and direction start it`() {
        assertTrue(routine.startsOn("AA", true))
        assertFalse(routine.startsOn("AA", false))
        assertFalse(routine.startsOn("BB", true))
        assertFalse(routine.copy(on = false).startsOn("AA", true))
        assertFalse(routine.copy(trigger = null).startsOn("AA", true))
    }

    @Test
    fun `the editor makes arguments only from complete inputs`() {
        assertNull(argumentsOf(tool("volume_set"), emptyMap()))
        assertNull(argumentsOf(tool("volume_set"), mapOf("percent" to "laut")))
        assertEquals(40, argumentsOf(tool("volume_set"), mapOf("percent" to " 40 "))!!.getInt("percent"))
        val alarm = argumentsOf(tool("alarm_create"), mapOf("time" to "06:30", "label" to "", "days" to setOf("mo")))!!
        assertEquals("mo", alarm.getJSONArray("days").getString(0))
        assertFalse(alarm.has("label"))
        assertEquals(0, argumentsOf(tool("alarm_list"), emptyMap())!!.length())
    }

    @Test
    fun `each tool has a unique name and a form that the editor knows`() {
        assertEquals(TOOLS.size, TOOLS.map { it.name }.toSet().size)
        for (tool in TOOLS) {
            assertTrue(tool.required.all(tool.parameters::has))
            for (name in tool.parameters.keys()) {
                assertTrue(tool.parameters.getJSONObject(name).getString("type") in setOf("boolean", "string", "integer", "array"))
            }
        }
    }
}
