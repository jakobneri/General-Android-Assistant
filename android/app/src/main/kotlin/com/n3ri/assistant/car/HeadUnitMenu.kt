package com.n3ri.assistant.car

enum class ServerCommand { START, STOP }

/** What the settings screen of Android Auto shows now. The order is the priority. */
enum class Sight { START_ITEM, STOP_ITEM, MENU_BUTTON, NOTHING }

/**
 * Knows the labels in the developer menu of Android Auto. There is no public command for the server,
 * and the entries have no stable IDs, so the text is the only sign. The German text is not
 * documented, so the match is loose: an entry must name the server and a start or stop word.
 */
object HeadUnitMenu {
    private val start = listOf("start", "aktivier", "einschalt")
    private val stop = listOf("stop", "beend", "anhalt", "deaktivier", "ausschalt")
    private val menuButton = setOf("more options", "weitere optionen", "mehr optionen", "optionen", "menü", "menu")

    fun read(label: CharSequence?): Sight {
        val text = label?.toString()?.trim()?.lowercase() ?: return Sight.NOTHING
        if (text in menuButton) return Sight.MENU_BUTTON
        if ("server" !in text || text.length > MAX_LABEL) return Sight.NOTHING
        return when {
            stop.any { it in text } -> Sight.STOP_ITEM
            start.any { it in text } -> Sight.START_ITEM
            else -> Sight.NOTHING
        }
    }

    private const val MAX_LABEL = 50
}

enum class MenuStep { TAP, OPEN_MENU, WAIT, DONE }

/** One start or stop. The proof of success is that the menu offers the opposite action. */
class MenuRun(val command: ServerCommand) {
    private var tapped = false

    fun next(sight: Sight): MenuStep {
        val todo = if (command == ServerCommand.START) Sight.START_ITEM else Sight.STOP_ITEM
        return when (sight) {
            Sight.NOTHING -> MenuStep.WAIT
            Sight.MENU_BUTTON -> MenuStep.OPEN_MENU
            todo -> if (tapped) MenuStep.WAIT else MenuStep.TAP
            else -> MenuStep.DONE
        }
    }

    fun onTapped() {
        tapped = true
    }
}
