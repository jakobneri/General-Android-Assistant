package com.n3ri.assistant.tools

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.text.Normalizer

class App(val name: String, val packageName: String, val activity: String)

val appStart = Tool(
    name = "app_start",
    title = "App starten",
    description = "Startet jede App, die auf dem Handy installiert ist. Den Namen so angeben, wie der Nutzer ihn sagt, das Handy " +
        "sucht selbst und verzeiht Hörfehler. Nicht nachfragen, einfach starten. Das Handy muss entsperrt sein.",
    parameters = parameters("name" to parameter("string", "Name der App")),
    required = listOf("name"),
) { (context, arguments) ->
    val wanted = arguments.need("name")
    val found = findApps(installedApps(context), wanted)
    val app = found.firstOrNull() ?: throw ToolProblem("Auf dem Handy gibt es keine App, die nach „$wanted“ klingt.")
    if (found.size > 1) throw ToolProblem("„$wanted“ passt zu mehreren: ${found.take(6).joinToString { it.name }}. Frag, was gemeint ist.")
    val start = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(ComponentName(app.packageName, app.activity)).addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    openApp(context, start, app.name)
    "${app.name} ist gestartet."
}

internal fun installedApps(context: Context): List<App> {
    val packages = context.packageManager
    return packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { App(it.loadLabel(packages).toString(), it.activityInfo.packageName, it.activityInfo.name) }
}

/** The best matches for a spoken name. More than one app only if they fit equally well. */
internal fun findApps(apps: List<App>, wanted: String): List<App> {
    val text = simple(wanted)
    if (text.isEmpty()) return emptyList()
    val names = apps.associateWith { simple(it.name) }
    val tests = listOf<(App, String) -> Boolean>(
        { _, name -> name == text },
        { app, _ -> app.name.split(' ', '-', '.', ':').any { simple(it) == text } },
        { _, name -> name.startsWith(text) },
        { _, name -> text in name },
        // „YouTube Music App“ or „die Kamera“
        { _, name -> name.length > 2 && name in text },
    )
    for (test in tests) {
        val found = names.filter { (app, name) -> test(app, name) }
        if (found.isEmpty()) continue
        // A name inside the spoken text: the longest one says the most.
        return if (test === tests.last()) found.filterValues { it.length == found.values.maxOf(String::length) }.keys.toList() else found.keys.toList()
    }
    val near = names.mapValues { (_, name) -> distance(name, text) }.filter { (app, steps) -> steps * 3 <= maxOf(names.getValue(app).length, text.length) }
    if (near.isNotEmpty()) return near.filterValues { it == near.values.min() }.keys.toList()
    // The label can be in another language than the spoken name.
    return if (text.length > 3) apps.filter { app -> app.packageName.lowercase().split('.').drop(1).any { it == text } } else emptyList()
}

/** Letters and digits only, without accents. */
private fun simple(text: String) =
    Normalizer.normalize(text.lowercase().replace("ß", "ss"), Normalizer.Form.NFD).filter(Char::isLetterOrDigit)

/** Number of single letters to change, add or remove. */
private fun distance(a: String, b: String): Int {
    var row = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val next = IntArray(b.length + 1)
        next[0] = i + 1
        for (j in b.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
        row = next
    }
    return row[b.length]
}
