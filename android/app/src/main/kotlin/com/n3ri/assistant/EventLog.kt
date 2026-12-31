package com.n3ri.assistant

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Test log. It stays on the phone until the owner shares it. Newest entry first. */
object EventLog {
    private const val MAX_LINES = 400
    private val time = DateTimeFormatter.ofPattern("dd.MM. HH:mm:ss.SSS")
    private var loaded = false
    val lines = mutableStateListOf<String>()

    @Synchronized
    fun add(context: Context, text: String) {
        load(context)
        lines.add(0, "${LocalDateTime.now().format(time)}  $text")
        while (lines.size > MAX_LINES) lines.removeAt(lines.lastIndex)
        file(context).writeText(lines.joinToString("\n"))
    }

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        file(context).takeIf { it.exists() }?.readLines()?.let(lines::addAll)
    }

    @Synchronized
    fun clear(context: Context) {
        lines.clear()
        file(context).delete()
    }

    private fun file(context: Context) = File(context.filesDir, "log.txt")
}
