package com.n3ri.assistant.link

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.n3ri.assistant.tools.Mode
import com.n3ri.assistant.tools.Tool
import com.n3ri.assistant.tools.WHATSAPP

/** Address, approvals and tool modes. The secrets stay in the private storage of the app, without a backup. */
class LinkSettings private constructor(context: Context) : GrantStore {
    private val prefs = context.getSharedPreferences("link", Context.MODE_PRIVATE)

    private var onState by mutableStateOf(prefs.getBoolean("on", false))
    private var hostState by mutableStateOf(prefs.getString("host", null).orEmpty())
    private var grantState by mutableStateOf(Grant.list(prefs.getString("grants", null) ?: "[]"))
    private var readableState by mutableStateOf(prefs.getStringSet("readable", null)?.toSet() ?: setOf(WHATSAPP))
    private var modeState by mutableStateOf(
        prefs.all.filterKeys { it.startsWith(MODE) }.map { (key, value) -> key.removePrefix(MODE) to value.toString() }.toMap(),
    )

    var on: Boolean
        get() = onState
        set(value) {
            prefs.edit { putBoolean("on", value) }
            onState = value
        }

    var host: String
        get() = hostState
        set(value) {
            prefs.edit { putString("host", value) }
            hostState = value
        }

    /** Packages whose notifications an AI client can read. */
    var readable: Set<String>
        get() = readableState
        set(value) {
            prefs.edit { putStringSet("readable", value) }
            readableState = value
        }

    var home: String?
        get() = prefs.getString("home", null)
        set(value) = prefs.edit { putString("home", value) }

    override var grants: List<Grant>
        get() = grantState
        set(value) {
            prefs.edit { putString("grants", Grant.text(value)) }
            grantState = value
        }

    /** Proves to the relay that this phone owns its address. */
    val secret = kept("secret")

    /** Signs the IDs of AI clients. */
    val key = kept("key")

    val base: String get() = "https://$host/p/${Secrets.phoneId(secret)}"

    fun mode(tool: Tool): Mode = tool.modes.find { it.name == modeState[tool.name] } ?: tool.mode

    fun setMode(tool: Tool, mode: Mode) {
        prefs.edit { putString(MODE + tool.name, mode.name) }
        modeState = modeState + (tool.name to mode.name)
    }

    private fun kept(name: String): String =
        prefs.getString(name, null) ?: Secrets.random(32).also { prefs.edit(commit = true) { putString(name, it) } }

    companion object {
        private const val MODE = "mode."
        @Volatile private var instance: LinkSettings? = null

        fun of(context: Context): LinkSettings = instance ?: synchronized(this) {
            instance ?: LinkSettings(context.applicationContext).also { instance = it }
        }

        /** The host from anything that the owner can paste, or null. */
        fun hostFrom(text: String): String? = text.trim().lowercase()
            .removePrefix("https://").substringBefore("/")
            .takeIf { Regex("[a-z0-9-]+(\\.[a-z0-9-]+)+").matches(it) }
    }
}
