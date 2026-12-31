package com.n3ri.assistant.tools

import android.content.Context
import com.n3ri.assistant.R
import com.n3ri.assistant.briefing.briefingSet
import com.n3ri.assistant.link.Answer
import com.n3ri.assistant.link.CallEntry
import com.n3ri.assistant.link.CallLog
import com.n3ri.assistant.link.Grant
import com.n3ri.assistant.link.LinkSettings
import com.n3ri.assistant.link.Question
import com.n3ri.assistant.link.Questions
import com.n3ri.assistant.link.Secrets
import com.n3ri.assistant.link.ToolBox
import com.n3ri.assistant.routine.routineDelete
import com.n3ri.assistant.routine.routineList
import com.n3ri.assistant.routine.routineSave
import com.n3ri.assistant.routine.routineSet
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.json.JSONArray
import org.json.JSONObject

val TOOLS: List<Tool> = listOf(
    alarmCreate, alarmNext, alarmList, alarmSet, alarmDelete, timerStart,
    callStart, notificationsRead, messageReply, whatsappDraft,
    hueList, hueLightSet, hueSceneStart, hueAutomationSet, hueStreamingStop,
    plugList, plugSet,
    flashlightSet, wifiSet, bluetoothSet, headUnitSet,
    musicControl, musicPlay, volumeSet, navigationStart, appStart, mediaControl, briefingSet,
    screenRead, screenTap, screenScroll, screenBack,
    routineList, routineSave, routineSet, routineDelete,
)

/** Checks the mode of a tool, asks the owner if necessary, runs the tool and writes the log. */
class PhoneTools(
    private val context: Context,
    private val settings: LinkSettings,
    private val log: CallLog,
) : ToolBox {
    override fun list() = JSONArray(TOOLS.filter { settings.mode(it) != Mode.OFF }.map(Tool::toJson))

    override fun call(client: Grant, name: String, arguments: JSONObject) = perform(client.name, name, arguments, trusted = false)

    /** [trusted]: the owner started this in the app, the widget or an automation. Calls and messages still ask. */
    fun perform(who: String, name: String, arguments: JSONObject, trusted: Boolean): Answer {
        val answer = try {
            Answer(run(who, name, arguments, trusted))
        } catch (problem: ToolProblem) {
            Answer(problem.message.orEmpty(), failed = true)
        } catch (error: Exception) {
            Answer("Unerwarteter Fehler: ${error.javaClass.simpleName}", failed = true)
        }
        // A reason can name what is on the screen, so it stays out of the log too.
        val hidden = TOOLS.any { it.name == name && it.privateResult }
        log.add(CallEntry(System.currentTimeMillis(), who, name.take(60), if (!hidden) answer.text else if (answer.failed) CallLog.HIDDEN_FAILURE else CallLog.HIDDEN, answer.failed))
        return answer
    }

    private fun run(who: String, name: String, arguments: JSONObject, trusted: Boolean): String {
        val tool = TOOLS.find { it.name == name } ?: throw ToolProblem("Diese Funktion gibt es nicht.")
        if (!trusted) when (settings.mode(tool)) {
            Mode.OFF -> throw ToolProblem("„${tool.title}“ ist in der App ausgeschaltet.")
            Mode.ASK -> if (!tool.alwaysAsks) {
                confirm(who, tool, arguments.keys().asSequence().joinToString("\n") { "$it: ${arguments.get(it)}" })
            }
            Mode.ALLOW -> Unit
        }
        return tool.run(ToolCall(context, arguments) { confirm(who, tool, it) })
    }

    private fun confirm(who: String, tool: Tool, details: String) {
        val answer = CompletableFuture<Boolean>()
        val question = Question(
            Secrets.random(8), context.getString(R.string.confirm_title, who, tool.title), details, answer::complete,
        )
        Questions.ask(context, question, CONFIRM_MS)
        val yes = try {
            answer.get(CONFIRM_MS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            throw ToolProblem("Auf dem Handy hat niemand bestätigt. Es ist nichts passiert.")
        }
        if (!yes) throw ToolProblem("Auf dem Handy abgelehnt. Es ist nichts passiert.")
    }

    private companion object {
        /** Shorter than the time that the relay waits for an answer. */
        const val CONFIRM_MS = 40_000L
    }
}
