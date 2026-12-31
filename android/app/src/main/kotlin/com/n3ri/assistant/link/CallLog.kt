package com.n3ri.assistant.link

import androidx.compose.runtime.mutableStateListOf
import java.io.File
import org.json.JSONObject

data class CallEntry(val time: Long, val client: String, val tool: String, val result: String, val failed: Boolean)

/** Each tool call of an AI client. Newest entry first, 30 days long. */
class CallLog(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    val entries = mutableStateListOf<CallEntry>()

    init {
        if (file.exists()) {
            val kept = file.readLines().mapNotNull(::parse).filter(::isFresh)
            // Older versions kept the texts of the messages.
            val clean = kept.map { if (it.tool == "notifications_read" && !it.failed) it.copy(result = HIDDEN) else it }
            entries += clean.asReversed()
            if (clean != kept) write()
        }
    }

    @Synchronized
    fun add(entry: CallEntry) {
        entries.add(0, entry)
        if (entries.removeAll { !isFresh(it) }) {
            write()
        } else {
            file.appendText(format(entry))
        }
    }

    private fun write() = file.writeText(entries.asReversed().joinToString("") { format(it) })

    private fun isFresh(entry: CallEntry) = entry.time > now() - KEEP_MS

    private fun format(entry: CallEntry) = JSONObject()
        .put("time", entry.time).put("client", entry.client).put("tool", entry.tool)
        .put("result", entry.result).put("failed", entry.failed).toString() + "\n"

    private fun parse(line: String) = runCatching {
        JSONObject(line).run {
            CallEntry(getLong("time"), getString("client"), getString("tool"), getString("result"), getBoolean("failed"))
        }
    }.getOrNull()

    companion object {
        const val HIDDEN = "Erledigt. Der Inhalt bleibt aus dem Protokoll."
        const val HIDDEN_FAILURE = "Nicht geklappt. Der Grund bleibt aus dem Protokoll."
        private const val KEEP_MS = 30L * 24 * 60 * 60_000
    }
}
