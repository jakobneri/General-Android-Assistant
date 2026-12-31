package com.n3ri.assistant.tools

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.view.WindowManager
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
    /** Where it is on the screen, in words. */
    val spot: String = "",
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

    private val size = service.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds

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
        spot = Rect().also(node::getBoundsInScreen).let { spotOf(it.centerX(), it.centerY(), size.width(), size.height()) },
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
        private const val UNCOVER_MS = 2_500L
        private const val AFTER_HOME_MS = 600L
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
            val target = front(service, above) ?: uncover(service, above, check)
            check(target)
            Screen(service, target).work()
        }

        /** The top app that is not in [above], or null if Android shows none. A small video window does not count. */
        private fun front(service: AccessibilityService, above: Set<String>): String? =
            service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
                .sortedByDescending { it.layer }
                .map { it.root?.packageName?.toString() ?: throw ToolProblem("Android zeigt gerade nicht, welche App offen ist.") }
                .firstOrNull { it !in above }

        /**
         * Android hides an app from the accessibility service as soon as a window above it takes all touches, also if the
         * owner still sees the app behind it. So the app that was open before comes to the front.
         */
        private fun uncover(service: PhoneControlService, above: Set<String>, check: (String) -> Unit): String {
            val last = service.lastApp ?: throw ToolProblem("Claude verdeckt die App, und welche es war, ist nicht bekannt. app_start holt sie nach vorn.")
            check(last)
            return raise(service, last, above)
        }

        /** Brings an app back that the owner had open. */
        fun raise(context: Context, app: String, above: Set<String>) {
            synchronized(lock) {
                needUnlocked(context)
                raise(control(), app, above)
            }
        }

        private fun raise(service: PhoneControlService, last: String, above: Set<String>): String {
            val launcher = service.packageManager.getLaunchIntentForPackage(last)?.component
                ?: throw ToolProblem("Die App ist verdeckt, und sie lässt sich nicht nach vorn holen.")
            // The same intent as from the home screen: the app comes back as the owner left it.
            fun show() = service.start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(launcher), last)
            fun wait(): String? {
                val end = System.currentTimeMillis() + UNCOVER_MS
                while (System.currentTimeMillis() < end) {
                    Thread.sleep(TICK_MS)
                    // While a window opens, Android can show it without content.
                    val seen = try { front(service, above) } catch (_: ToolProblem) { null }
                    if (seen == last) return seen.also { Thread.sleep(SETTLE_MS) }
                }
                return null
            }
            show()
            wait()?.let { return it }
            EventLog.add(service, "$last bleibt verdeckt: ${windows(service)}")
            // The window of an assistant stays above each app. Only the home gesture closes it.
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            Thread.sleep(AFTER_HOME_MS)
            show()
            wait()?.let { return it }
            EventLog.add(service, "$last kommt nicht nach vorn: ${windows(service)}")
            throw ToolProblem("Die App ist verdeckt, und sie kam nicht nach vorn. Das Protokoll der App zeigt, welche Fenster offen waren.")
        }

        /** Kinds and places of the windows, without their content. */
        private fun windows(service: AccessibilityService) = service.windows.joinToString(" | ") {
            "Art ${it.type}, Ebene ${it.layer}, ${it.root?.packageName ?: "unbekannt"}, ${Rect().also(it::getBoundsInScreen).toShortString()}"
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

/** „unten rechts“ for a point on the screen. */
internal fun spotOf(x: Int, y: Int, width: Int, height: Int): String {
    val row = when { y * 3 < height -> "oben"; y * 3 > height * 2 -> "unten"; else -> "Mitte" }
    val column = when { x * 3 < width -> "links"; x * 3 > width * 2 -> "rechts"; else -> "" }
    return "$row $column".trim()
}

/** Android lets the accessibility service open an app from the background. */
internal fun control(): PhoneControlService = PhoneControlService.instance
    ?: throw ToolProblem("In der App „Assistant“ fehlt die Bedienungshilfe. Ohne sie darf die App keine andere App öffnen.")

internal fun openApp(context: Context, intent: Intent, name: String) {
    if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
        throw ToolProblem("Das Handy ist gesperrt. $name geht erst nach dem Entsperren auf.")
    }
    Screen.alone {
        val service = control()
        service.start(intent, name)
        (intent.component?.packageName ?: intent.`package`)?.let { service.lastApp = it }
    }
}

private fun Context.start(intent: Intent, name: String) = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
} catch (_: ActivityNotFoundException) {
    throw ToolProblem("$name lässt sich auf diesem Handy nicht öffnen.")
}
