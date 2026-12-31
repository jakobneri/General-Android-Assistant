package com.n3ri.assistant.routine

import com.n3ri.assistant.tools.TOOLS
import com.n3ri.assistant.tools.ToolProblem
import java.time.DayOfWeek
import java.time.LocalTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineTest {
    private val light = Action("flashlight_set", JSONObject().put("on", true))
    private val volume = Action("volume_set", JSONObject().put("percent", 40))
    private val routine = Routine("1", "Auto", Trigger.Device("AA", "Radio", true), listOf(light, volume))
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
                val list = tool.parameters.getJSONObject(name).optJSONObject("items")
                if (tool.inRoutines) assertTrue(list == null || list.has("enum"))
            }
        }
    }

    @Test
    fun `a time survives the storage`() {
        val time = Trigger.Time(LocalTime.of(7, 5), setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
        val stored = Routine.list(Routine.text(listOf(routine.copy(trigger = time, byClient = true)))).single()
        assertEquals(time, stored.trigger)
        assertTrue(stored.byClient)
        assertEquals("Um 07:05 Uhr, Montag, Freitag", time.describe())
        assertFalse(stored.startsOn("AA", true))
    }

    @Test
    fun `an AI client can use only known actions with the right arguments`() {
        fun actions(text: String, off: Boolean = false) = actionsOf(JSONArray(text)) { off }
        val good = """[{"tool":"volume_set","arguments":{"percent":40}}]"""
        assertEquals("Lautstärke: 40", actions(good).single().describe())
        for (wrong in listOf(
            "[]",
            """[{"tool":"routine_delete","arguments":{"name":"x"}}]""",
            """[{"tool":"briefing_set","arguments":{}}]""",
            """[{"tool":"unknown"}]""",
            """[{"tool":"volume_set","arguments":{}}]""",
            """[{"tool":"volume_set","arguments":{"percent":"40"}}]""",
            """[{"tool":"volume_set","arguments":{"percent":40,"more":1}}]""",
            List(9) { good.trim('[', ']') }.joinToString(prefix = "[", postfix = "]"),
        )) {
            assertThrows(wrong, ToolProblem::class.java) { actions(wrong) }
        }
        assertThrows(ToolProblem::class.java) { actions(good, off = true) }
    }

    @Test
    fun `the trigger is a time, a paired device or a tap`() {
        fun trigger(text: String) = triggerOf(JSONObject(text)) { listOf("AA" to "Radio", "BB" to "Kopfhörer") }
        assertNull(trigger("{}"))
        assertEquals(Trigger.Time(LocalTime.of(7, 0), emptySet()), trigger("""{"time":"07:00"}"""))
        assertEquals(Trigger.Device("BB", "Kopfhörer", false), trigger("""{"device":"kopfhörer","connects":false}"""))
        assertThrows(ToolProblem::class.java) { trigger("""{"device":"Radio","connects":true,"time":"07:00"}""") }
        assertThrows(ToolProblem::class.java) { trigger("""{"device":"Radio"}""") }
        assertThrows(ToolProblem::class.java) { trigger("""{"device":"Fernseher","connects":true}""") }
    }

    @Test
    fun `a text cannot look like another action`() {
        val call = Action("whatsapp_draft", JSONObject().put("text", "Hallo\n2. Taschenlampe: an\u2028x"))
        assertEquals(
            "Test\nNur durch Tippen\n1. WhatsApp-Entwurf: Hallo 2. Taschenlampe: an x",
            Routine("1", "Test\n", null, listOf(call)).summary(),
        )
    }
}
