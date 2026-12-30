package com.n3ri.assistant.link

import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/** A request from the internet, as the relay passes it to the phone. Header names are lower case. */
class Request(
    val method: String,
    val path: String,
    val query: String = "",
    val headers: Map<String, String> = emptyMap(),
    val body: String = "",
)

class Reply(val status: Int, val body: String = "", val headers: Map<String, String> = emptyMap())

fun json(data: JSONObject, status: Int = 200) =
    Reply(status, data.toString(), mapOf("content-type" to "application/json", "cache-control" to "no-store"))

fun formOf(text: String): Map<String, String> = text.split("&").filter { "=" in it }.associate {
    val (name, value) = it.split("=", limit = 2)
    URLDecoder.decode(name, "UTF-8") to URLDecoder.decode(value, "UTF-8")
}

fun withQuery(url: String, vararg values: Pair<String, String?>): String {
    val added = values.filter { it.second != null }
        .joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }
    return url + (if ("?" in url) "&" else "?") + added
}

object Secrets {
    private val source = SecureRandom()
    private val base64 = Base64.getUrlEncoder().withoutPadding()

    fun random(bytes: Int): String = base64(ByteArray(bytes).also(source::nextBytes))

    fun code(): String = "%04d".format(source.nextInt(10_000))

    fun base64(data: ByteArray): String = base64.encodeToString(data)

    fun hash(text: String): String = base64(sha256(text))

    /** Address of the phone at the relay. Only the owner of the secret can connect there. */
    fun phoneId(secret: String): String = sha256(secret).joinToString("") { "%02x".format(it) }.take(40)

    fun sign(key: String, text: String): String =
        base64(Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key.toByteArray(), algorithm)) }.doFinal(text.toByteArray()))

    fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
}
