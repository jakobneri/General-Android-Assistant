package com.n3ri.assistant.tools

import android.annotation.SuppressLint
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.math.pow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class HueRoom(val name: String, val group: String, val id: String, val lamps: Set<String> = emptySet())
class HueLamp(val name: String, val id: String, val on: Boolean, val brightness: Double?)
class HueScene(val name: String, val id: String, val room: String)
class HueRule(val name: String, val id: String, val on: Boolean)

/** An entertainment area that a program such as Hue Sync controls at the moment. */
class HueStream(val name: String, val id: String)

/** Everything on the bridge that the app uses. */
class HueHome(data: JSONArray) {
    private val byType = data.objects().groupBy { it.getString("type") }
    private fun of(type: String) = byType[type].orEmpty()
    private fun JSONObject.name() = optJSONObject("metadata")?.optString("name").orEmpty()

    private val groupsOn = of("grouped_light").associate { it.getString("id") to (it.optJSONObject("on")?.optBoolean("on") == true) }

    val rooms = (of("room") + of("zone")).mapNotNull { room ->
        val group = room.optJSONArray("services")?.objects()?.find { it.getString("rtype") == "grouped_light" } ?: return@mapNotNull null
        // A room contains devices, a zone contains lamps.
        val children = room.optJSONArray("children")?.objects().orEmpty().map { it.getString("rid") }.toSet()
        val inside = of("light").filter { it.getString("id") in children || it.optJSONObject("owner")?.optString("rid") in children }
        HueRoom(room.name(), group.getString("rid"), room.getString("id"), inside.map { it.getString("id") }.toSet())
    }
    val lamps = of("light").map {
        HueLamp(it.name(), it.getString("id"), it.getJSONObject("on").getBoolean("on"), it.optJSONObject("dimming")?.getDouble("brightness"))
    }
    val scenes = of("scene").map { scene ->
        val group = scene.getJSONObject("group").getString("rid")
        HueScene(scene.name(), scene.getString("id"), rooms.find { it.id == group }?.name.orEmpty())
    }
    val rules = of("behavior_instance").map { HueRule(it.name().ifEmpty { "Ohne Namen" }, it.getString("id"), it.getBoolean("enabled")) }

    private val activeAreas = of("entertainment_configuration").filter { it.optString("status") == "active" }
    val streams = activeAreas.map { HueStream(it.name().ifEmpty { "Ohne Namen" }, it.getString("id")) }

    /** Lamps that follow a stream. The bridge accepts other commands for them, but the light does not change. */
    val streamed: Set<String> = of("light").filter { it.optString("mode") == "streaming" }.map { it.getString("id") }.toSet() +
        activeAreas.flatMap { it.optJSONArray("light_services")?.objects().orEmpty().map { lamp -> lamp.getString("rid") } }

    /** The group with all lamps. */
    val everything = of("bridge_home").firstOrNull()?.optJSONArray("services")?.objects()
        ?.find { it.getString("rtype") == "grouped_light" }?.getString("rid")

    fun describe(): String = buildString {
        appendLine("Räume: " + rooms.joinToString { "${it.name} (${state(groupsOn[it.group] == true)})" })
        appendLine("Lampen: " + lamps.joinToString { lamp ->
            "${lamp.name} (${state(lamp.on)}${lamp.brightness?.takeIf { lamp.on }?.let { ", ${it.toInt()} %" }.orEmpty()})"
        })
        appendLine("Szenen: " + scenes.groupBy { it.room }.entries.joinToString("; ") { (room, all) -> "$room: ${all.joinToString { it.name }}" })
        if (streams.isNotEmpty() || streamed.isNotEmpty()) {
            appendLine(
                "Hue Entertainment, zum Beispiel Hue Sync, steuert gerade: " +
                    lamps.filter { it.id in streamed }.joinToString { it.name }.ifEmpty { streams.joinToString { it.name } },
            )
        }
        append("Automatisierungen: " + rules.joinToString { "${it.name} (${state(it.on)})" }.ifEmpty { "keine" })
    }

    private fun state(on: Boolean) = if (on) "an" else "aus"
}

/**
 * The local interface (CLIP v2) of one Hue Bridge. Its certificate is not from a public authority. The app keeps the
 * fingerprint from the pairing ([pin]) and refuses any other certificate later.
 */
class HueBridge(private val address: String, private val key: String = "", private val pin: String? = null) {
    /** Fingerprint of the certificate that the bridge showed last. */
    @Volatile var fingerprint: String? = null
        private set

    @SuppressLint("CustomX509TrustManager") // compares the fingerprint
    private val trust = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = throw CertificateException()
        override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) {
            val seen = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(chain[0].encoded))
            if (pin != null && pin != seen) throw CertificateException("other bridge")
            fingerprint = seen
        }
        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory, trust)
        // The name in the certificate is the ID of the bridge, not its address. The fingerprint takes its place.
        .hostnameVerifier { _, _ -> true }
        .build()

    /** The new key, or null while nobody pressed the button on the bridge. */
    fun pair(): String? {
        val body = JSONObject().put("devicetype", "assistant#android").put("generateclientkey", true)
        val answer = JSONArray(send("POST", "/api", body)).getJSONObject(0)
        return answer.optJSONObject("success")?.getString("username")
    }

    fun read() = HueHome(checked(send("GET", "/clip/v2/resource")).getJSONArray("data"))

    fun put(type: String, id: String, change: JSONObject) {
        checked(send("PUT", "/clip/v2/resource/$type/$id", change))
    }

    private fun checked(text: String): JSONObject {
        val answer = JSONObject(text)
        val errors = answer.optJSONArray("errors")?.objects().orEmpty()
        if (errors.isNotEmpty()) throw ToolProblem("Die Hue Bridge meldet: ${errors.joinToString { it.optString("description") }}")
        return answer
    }

    private fun send(method: String, path: String, body: JSONObject? = null): String {
        val request = Request.Builder().url("https://$address$path").header("hue-application-key", key)
            .method(method, body?.toString()?.toRequestBody("application/json".toMediaType())).build()
        return http.newCall(request).execute().use { response ->
            if (response.code == 403) throw ToolProblem("Die Hue Bridge kennt die App nicht mehr. Verbinde sie in der App neu.")
            val text = response.body.string()
            if (!text.startsWith("{") && !text.startsWith("[")) throw IOException("HTTP ${response.code}")
            text
        }
    }
}

internal fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

/** Color for the bridge, from a value like #ff8800. Brightness is a separate value. */
internal fun xyOf(hex: String): JSONObject {
    val digits = hex.removePrefix("#")
    if (!Regex("[0-9a-fA-F]{6}").matches(digits)) throw ToolProblem("„color“ muss eine Farbe wie #ff8800 sein.")
    val (r, g, b) = digits.chunked(2).map {
        val value = it.toInt(16) / 255.0
        if (value > 0.04045) ((value + 0.055) / 1.055).pow(2.4) else value / 12.92
    }
    val x = 0.4124 * r + 0.3576 * g + 0.1805 * b
    val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
    val z = 0.0193 * r + 0.1192 * g + 0.9505 * b
    val sum = x + y + z
    if (sum == 0.0) throw ToolProblem("Schwarz geht nicht. Zum Ausschalten „on“ auf false setzen.")
    return JSONObject().put("x", x / sum).put("y", y / sum)
}
