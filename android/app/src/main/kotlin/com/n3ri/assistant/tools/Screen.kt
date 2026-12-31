package com.n3ri.assistant.tools

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo
import com.n3ri.assistant.EventLog
import com.n3ri.assistant.PhoneControlService

/** What the accessibility service sees. [T] is the node of Android, tests use their own. */
class Seen<T>(
    val source: T,
    val text: String?,
    val type: String = "",
    val checked: Boolean? = null,
    val scrollable: Boolean = false,
    val clickable: Boolean = false,
    /** A field that the owner can write in. */
    val input: Boolean = false,
    val top: Int = 0,
    /** The description for a screen reader, if the text says something different. */
    val also: String? = null,
    /** The name that the developer gave to the element. */
    val id: String = "",
    val children: List<Seen<T>> = emptyList(),
) {
    fun all(): Sequence<Seen<T>> = sequence {
        yield(this@Seen)
        children.forEach { yieldAll(it.all()) }
    }

    val isSwitch get() = checked != null && type.endsWith("Switch")
}

typealias View = Seen<AccessibilityNodeInfo>

/** Works in the windows of one app. Only one tool at a time can use the screen. */
class Screen private constructor(private val service: AccessibilityService, val target: String) {
    fun roots(): List<View> = service.windows.mapNotNull { it.root }.filter { it.packageName?.toString() == target }.map { read(it, 0) }

    fun back() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

    /** Moves the largest list that can go in this direction. Unlike [scroll], it never turns to a page at the side. */
    fun move(down: Boolean): Boolean {
        val action = if (down) AccessibilityAction.ACTION_SCROLL_DOWN else AccessibilityAction.ACTION_SCROLL_UP
        val list = views().map { it.source }.filter { action in it.actionList }.maxByOrNull { node ->
            Rect().also(node::getBoundsInScreen).let { it.width() * it.height() }
        }
        if (list == null) return false
        return list.performAction(action.id).also { Thread.sleep(SETTLE_MS) }
    }

    fun views(): List<View> = roots().flatMap { it.all() }

    /** Waits until [find] gives a result. */
    fun <R : Any> await(limitMs: Long = 4_000, find: (List<View>) -> R?): R? {
        val end = System.currentTimeMillis() + limitMs
        while (true) {
            find(views())?.let { return it }
            if (System.currentTimeMillis() > end) return null
            Thread.sleep(TICK_MS)
        }
    }

    fun tap(view: View): Boolean {
        var node: AccessibilityNodeInfo? = view.source
        repeat(MAX_PARENTS) {
            val current = node ?: return false
            if (current.isClickable) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            node = current.parent
        }
        return false
    }

    fun scroll(forward: Boolean): Boolean {
        val list = views().firstOrNull { it.scrollable } ?: return false
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return list.source.performAction(action).also { Thread.sleep(SETTLE_MS) }
    }

    /** Ends the tool and keeps what the app shows in the log, so that the steps can be corrected. */
    fun fail(reason: String): Nothing {
        val shown = views().mapNotNull { view -> view.text?.let { "${view.type.substringAfterLast('.')}:${it.take(60)}" } }.distinct().take(60)
        EventLog.add(service, "$reason Sichtbar: ${shown.joinToString(" | ")}")
        throw ToolProblem("$reason Das Protokoll der App zeigt, was zu sehen war.")
    }

    private fun read(node: AccessibilityNodeInfo, depth: Int): View = Seen(
        source = node,
        text = if (node.isPassword || node.isShowingHintText) null else (node.text ?: node.contentDescription)?.toString()?.takeIf(String::isNotBlank),
        type = node.className?.toString().orEmpty(),
        checked = if (node.isCheckable) node.isOn() else null,
        scrollable = node.isScrollable,
        clickable = node.isClickable && node.isEnabled,
        input = node.isEditable,
        also = if (node.isPassword || node.text.isNullOrBlank()) null else node.contentDescription?.toString()?.takeIf { it.isNotBlank() && it != node.text.toString() },
        id = node.viewIdResourceName?.substringAfterLast('/').orEmpty(),
        top = Rect().also(node::getBoundsInScreen).top,
        children = if (depth > MAX_DEPTH) emptyList() else {
            (0 until node.childCount).mapNotNull(node::getChild)
                // An app can show a part of a different app, for example a widget.
                .filter { it.isVisibleToUser && it.packageName?.toString() == target }.map { read(it, depth + 1) }
        },
    )

    @Suppress("DEPRECATION") // the replacement needs Android 16
    private fun AccessibilityNodeInfo.isOn() = isChecked

    companion object {
        private const val TICK_MS = 150L
        private const val SETTLE_MS = 400L
        private const val MAX_PARENTS = 6
        private const val MAX_DEPTH = 40
        private val lock = Any()

        /**
         * Works in the app that the owner looks at. A window of an app in [above] can cover it in part, for example Claude
         * while it listens. [check] gets the package before the app reads anything.
         */
        fun <R> open(context: Context, above: Set<String>, check: (String) -> Unit, work: Screen.() -> R): R = synchronized(lock) {
            val service = control()
            needUnlocked(context)
            val target = service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.sortedByDescending { it.layer }
                .map { it.root?.packageName?.toString() ?: throw ToolProblem("Android zeigt gerade nicht, welche App offen ist.") }
                .firstOrNull { it !in above }
                ?: throw ToolProblem("Es ist keine andere App zu sehen. Claude darf sie nicht ganz verdecken.")
            check(target)
            Screen(service, target).work()
        }

        /** No other tool can use the screen at the same time. */
        fun <R> alone(work: () -> R): R = synchronized(lock) { work() }

        private fun needUnlocked(context: Context) {
            if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                throw ToolProblem("Das Handy ist gesperrt. Dafür muss es entsperrt sein.")
            }
        }

        /** Opens an app, works in it and goes back. */
        fun <R> use(context: Context, intent: Intent, target: String, work: Screen.() -> R): R = synchronized(lock) {
            val service = control()
            needUnlocked(context)
            service.start(intent.setPackage(target), target)
            try {
                Screen(service, target).work()
            } finally {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            }
        }
    }
}

/** Android lets the accessibility service open an app from the background. */
internal fun control(): PhoneControlService = PhoneControlService.instance
    ?: throw ToolProblem("In der App „Assistant“ fehlt die Bedienungshilfe. Ohne sie darf die App keine andere App öffnen.")

internal fun openApp(context: Context, intent: Intent, name: String) {
    if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
        throw ToolProblem("Das Handy ist gesperrt. $name geht erst nach dem Entsperren auf.")
    }
    Screen.alone { control().start(intent, name) }
}

private fun Context.start(intent: Intent, name: String) = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
} catch (_: ActivityNotFoundException) {
    throw ToolProblem("$name lässt sich auf diesem Handy nicht öffnen.")
}
