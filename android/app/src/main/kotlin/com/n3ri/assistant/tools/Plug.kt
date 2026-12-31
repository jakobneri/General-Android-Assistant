package com.n3ri.assistant.tools

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.io.IOException
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

class SavedPlug(val id: String, val address: String, val name: String)

/** The Tapo plugs of the owner: search, sign-in and access. */
@SuppressLint("StaticFieldLeak") // application context
class Plugs private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("tapo", Context.MODE_PRIVATE)

    var saved by mutableStateOf(
        JSONArray(prefs.getString("plugs", null) ?: "[]").objects()
            .map { SavedPlug(it.getString("id"), it.getString("address"), it.getString("name")) },
    )
        private set
    var searching by mutableStateOf(false)
        private set
    /** Why the last pairing failed. */
    var problem by mutableStateOf<String?>(null)
        private set

    /** Checks the account at the plugs. The password does not leave this function. */
    fun pair(mail: String, password: String) {
        if (searching) return
        searching = true
        problem = null
        thread {
            try {
                // Plugs know the address as it was written when the account was made.
                val accounts = listOf(mail.trim(), mail.trim().lowercase()).distinct().map { TapoPlug.account(it, password) }
                val found = searchPlugs(millis = 3_000)
                if (found.isEmpty()) throw ToolProblem("Keine Steckdose gefunden. Das Handy muss im selben WLAN sein.")
                val results = found.map { plug -> runCatching { greet(plug, accounts) } }
                val good = results.mapNotNull { it.getOrNull() }
                if (good.isEmpty()) throw results.first().exceptionOrNull()!!
                prefs.edit { putString("account", Vault.lock(good.first().second)) }
                save(good.map { it.first })
            } catch (reason: ToolProblem) {
                problem = reason.message
            } catch (_: Exception) {
                problem = AWAY
            } finally {
                searching = false
            }
        }
    }

    fun forget() {
        prefs.edit { clear() }
        saved = emptyList()
        problem = null
    }

    /** Name and state of each plug. */
    fun describe(): String {
        need()
        return saved.map { plug ->
            try {
                use(plug) { it.read() }.let { "${it.name}: ${if (it.on) "an" else "aus"}" }
            } catch (reason: ToolProblem) {
                "${plug.name}: ${reason.message}"
            }
        }.joinToString("\n")
    }

    fun set(target: String?, on: Boolean): String {
        need()
        val plug = when {
            target != null -> matchOne(saved, target, "Eine Steckdose") { it.name }
            else -> saved.singleOrNull() ?: throw ToolProblem("Welche Steckdose? Vorhanden: ${saved.joinToString { it.name }}.")
        }
        val state = use(plug) {
            it.set(on)
            it.read()
        }
        if (state.on != on) throw ToolProblem("Die Steckdose ${state.name} hat nicht geschaltet.")
        return "${state.name}: ${if (on) "an" else "aus"}."
    }

    private fun need() {
        if (saved.isEmpty()) throw ToolProblem("In der App „Assistant“ ist noch keine Tapo-Steckdose verbunden.")
    }

    private fun <R> use(plug: SavedPlug, work: (TapoPlug) -> R): R {
        val account = Vault.open(prefs.getString("account", null).orEmpty())
            ?: throw ToolProblem("Die Anmeldung ist nicht mehr lesbar. Verbinde die Steckdose in der App neu.")
        val accounts = listOf(account)
        return try {
            work(TapoPlug(plug.address, accounts))
        } catch (_: IOException) {
            // The router can give the plug a new address, and new firmware can change the protocol.
            val now = runCatching { searchPlugs() }.getOrNull()?.find { it.id == plug.id } ?: throw ToolProblem(AWAY)
            val result = talk(now) { work(TapoPlug(now.address, accounts)) }
            if (now.address != plug.address) save(saved.map { if (it.id == plug.id) SavedPlug(it.id, now.address, it.name) else it })
            result
        }
    }

    private fun greet(found: FoundPlug, accounts: List<ByteArray>): Pair<SavedPlug, ByteArray> = talk(found) {
        val plug = TapoPlug(found.address, accounts)
        SavedPlug(found.id, found.address, plug.read().name) to plug.account
    }

    private fun save(plugs: List<SavedPlug>) {
        val text = JSONArray(plugs.map { JSONObject().put("id", it.id).put("address", it.address).put("name", it.name) }).toString()
        prefs.edit { putString("plugs", text) }
        saved = plugs
    }

    companion object {
        @Volatile private var instance: Plugs? = null

        fun of(context: Context): Plugs = instance ?: synchronized(this) {
            instance ?: Plugs(context.applicationContext).also { instance = it }
        }
    }
}

private const val AWAY = "Steckdose nicht erreichbar. Das Handy muss im selben WLAN sein, unterwegs geht es noch nicht."

/** Turns a failure at a plug that answered the search into a reason that helps the owner. */
internal fun <R> talk(plug: FoundPlug, work: () -> R): R {
    when (plug.protocol) {
        "KLAP" -> Unit
        "TPAP" -> throw ToolProblem(
            "Die Steckdose lässt andere Apps nicht zu. Schalte in der Tapo-App unter „Ich“ die Kompatibilität mit " +
                "Drittanbietern an (Third-Party Compatibility) und versuch es nach einer Minute noch einmal.",
        )
        "AES" -> throw ToolProblem("Die Steckdose hat eine alte Firmware. Aktualisiere sie in der Tapo-App.")
        else -> throw ToolProblem("Die Steckdose nutzt ein unbekanntes Protokoll (${plug.protocol.take(20)}).")
    }
    return try {
        work()
    } catch (_: WrongAccount) {
        throw ToolProblem("E-Mail oder Passwort stimmt nicht. Es sind die Daten aus der Tapo-App, Groß- und Kleinschreibung zählt.")
    } catch (refused: Refused) {
        throw ToolProblem("Die Steckdose hat die Anfrage abgelehnt (${refused.message}).")
    } catch (_: IOException) {
        throw ToolProblem(AWAY)
    }
}

val plugList = Tool(
    name = "plug_list",
    title = "Steckdosen anzeigen",
    description = "Nennt die Tapo-Steckdosen und ob sie an sind.",
    readOnly = true,
) { (context) -> Plugs.of(context).describe() }

val plugSet = Tool(
    name = "plug_set",
    title = "Steckdose",
    description = "Schaltet eine Tapo-Steckdose an oder aus.",
    parameters = parameters(
        "target" to parameter("string", "Name der Steckdose, nur nötig, wenn es mehrere gibt"),
        "on" to parameter("boolean", "true schaltet an, false schaltet aus"),
    ),
    required = listOf("on"),
) { (context, arguments) -> Plugs.of(context).set(arguments.text("target"), arguments.needSwitch()) }
