package com.n3ri.assistant.tools

import java.io.BufferedInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONException
import org.json.JSONObject

/** The plug answers, but does not know the account. */
class WrongAccount : IOException("wrong account")

/** The plug answers with an HTTP error. */
class Refused(status: String?) : IOException("HTTP $status")

class PlugState(val name: String, val on: Boolean)

/**
 * The local interface (KLAP) of one Tapo plug. Both sides prove that they know the account, then all requests are encrypted.
 * The plug has no TLS. The app talks to it through a socket, so that Android still forbids plain HTTP for everything else.
 */
class TapoPlug(address: String, private val accounts: List<ByteArray>) {
    private val host = address.substringBefore(':')
    private val port = address.substringAfter(':', "80").toInt()
    private var cookie: String? = null
    private var session: KlapSession? = null

    /** The one of [accounts] that the plug knows. */
    lateinit var account: ByteArray
        private set

    fun read(): PlugState {
        val info = ask(JSONObject().put("method", "get_device_info")).getJSONObject("result")
        val name = runCatching { Base64.getDecoder().decode(info.optString("nickname")).decodeToString().trim() }.getOrDefault("")
        return PlugState(name.ifEmpty { "Steckdose" }, info.getBoolean("device_on"))
    }

    fun set(on: Boolean) {
        ask(JSONObject().put("method", "set_device_info").put("params", JSONObject().put("device_on", on)))
    }

    private fun ask(request: JSONObject): JSONObject {
        val klap = session ?: connect().also { session = it }
        val sealed = klap.seal(request.toString().encodeToByteArray())
        val text = klap.open(post("request?seq=${klap.sequence}", sealed)).decodeToString()
        val answer = try {
            JSONObject(text)
        } catch (error: JSONException) {
            throw IOException(error)
        }
        val code = answer.optInt("error_code")
        if (code != 0) throw ToolProblem("Die Steckdose meldet den Fehler $code.")
        return answer
    }

    private fun connect(): KlapSession {
        val mine = ByteArray(16).also(SecureRandom()::nextBytes)
        val answer = post("handshake1", mine)
        if (answer.size != 48) throw IOException("no KLAP")
        val theirs = answer.copyOf(16)
        val proof = answer.copyOfRange(16, 48)
        account = accounts.find { MessageDigest.isEqual(sha256(mine, theirs, it), proof) } ?: throw WrongAccount()
        post("handshake2", sha256(theirs, mine, account))
        return KlapSession(mine, theirs, account)
    }

    private fun post(path: String, body: ByteArray): ByteArray = Socket().use { socket ->
        socket.connect(InetSocketAddress(host, port), 2_000)
        socket.soTimeout = 3_000
        val head = buildString {
            append("POST /app/$path HTTP/1.1\r\nHost: $host\r\nContent-Type: application/octet-stream\r\n")
            cookie?.let { append("Cookie: $it\r\n") }
            append("Content-Length: ${body.size}\r\n\r\n")
        }
        socket.getOutputStream().run {
            write(head.encodeToByteArray() + body)
            flush()
        }
        val input = BufferedInputStream(socket.getInputStream())
        val status = input.line().split(' ').getOrNull(1)
        var size = 0
        while (true) {
            val line = input.line().ifEmpty { break }
            val value = line.substringAfter(':').trim()
            when (line.substringBefore(':').lowercase()) {
                "content-length" -> size = value.toIntOrNull() ?: throw IOException("bad length")
                "set-cookie" -> Regex("TP_SESSIONID=[^;\\s]+").find(value)?.let { cookie = it.value }
            }
        }
        if (status != "200") throw Refused(status)
        if (size !in 0..MAX_ANSWER) throw IOException("bad length")
        input.readNBytes(size).also { if (it.size != size) throw EOFException() }
    }

    private fun InputStream.line(): String {
        val line = StringBuilder()
        while (true) {
            when (val next = read()) {
                -1 -> throw EOFException()
                '\n'.code -> return line.toString().trimEnd('\r')
                else -> line.append(next.toChar())
            }
            if (line.length > MAX_ANSWER) throw IOException("line too long")
        }
    }

    companion object {
        private const val MAX_ANSWER = 65_536

        /** All that a plug needs to know an account. The app keeps this and not the password. */
        fun account(mail: String, password: String): ByteArray = sha256(sha1(mail), sha1(password))

        private fun sha1(text: String) = MessageDigest.getInstance("SHA-1").digest(text.encodeToByteArray())
    }
}

/** Encryption after the handshake. Each request has the next number, which is part of the IV and the signature. */
internal class KlapSession(mine: ByteArray, theirs: ByteArray, account: ByteArray) {
    private val secret = mine + theirs + account
    private val key = SecretKeySpec(sha256("lsk".encodeToByteArray(), secret).copyOf(16), "AES")
    private val start = sha256("iv".encodeToByteArray(), secret)
    private val signer = sha256("ldk".encodeToByteArray(), secret).copyOf(28)

    var sequence = ByteBuffer.wrap(start, 28, 4).getInt()
        private set

    fun seal(text: ByteArray): ByteArray {
        sequence++
        val sealed = cipher(Cipher.ENCRYPT_MODE).doFinal(text)
        return sha256(signer, number(), sealed) + sealed
    }

    /** Opens the answer to the last request. */
    fun open(answer: ByteArray): ByteArray {
        if (answer.size < 48 || answer.size % 16 != 0) throw IOException("no KLAP")
        val sealed = answer.copyOfRange(32, answer.size)
        if (!MessageDigest.isEqual(answer.copyOf(32), sha256(signer, number(), sealed))) throw IOException("bad signature")
        return cipher(Cipher.DECRYPT_MODE).doFinal(sealed)
    }

    private fun cipher(mode: Int) = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
        init(mode, key, IvParameterSpec(start.copyOf(12) + number()))
    }

    private fun number() = ByteBuffer.allocate(4).putInt(sequence).array()
}

internal fun sha256(vararg parts: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").run {
        parts.forEach(::update)
        digest()
    }

/** A plug that answered the search. [protocol] is KLAP, AES (old firmware) or TPAP (new firmware, closed for other apps). */
class FoundPlug(val id: String, val address: String, val protocol: String)

/** Asks all devices in the same network and collects answers for [millis]. */
internal fun searchPlugs(millis: Int = 1_500, port: Int = 20_002, targets: List<InetAddress> = broadcasts()): List<FoundPlug> {
    val found = linkedMapOf<String, FoundPlug>()
    DatagramSocket().use { socket ->
        socket.broadcast = true
        val query = plugQuery()
        val end = System.nanoTime() + millis * 1_000_000L
        // Wi-Fi can lose a broadcast, so the app sends it twice.
        for (part in 1 downTo 0) {
            for (target in targets) {
                try {
                    socket.send(DatagramPacket(query, query.size, target, port))
                } catch (_: IOException) {
                    // Not every network has a way to this address.
                }
            }
            while (true) {
                val left = (end - System.nanoTime()) / 1_000_000 - part * millis / 2
                if (left <= 0) break
                socket.soTimeout = left.toInt()
                val packet = DatagramPacket(ByteArray(4_096), 4_096)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    break
                }
                plugFrom(packet)?.let { found[it.id] = it }
            }
        }
    }
    return found.values.toList()
}

private fun plugFrom(packet: DatagramPacket): FoundPlug? = runCatching {
    val result = JSONObject(String(packet.data, 16, packet.length - 16)).getJSONObject("result")
    if (result.getString("device_type") !in setOf("SMART.TAPOPLUG", "SMART.KASAPLUG")) return null
    val scheme = result.getJSONObject("mgt_encrypt_schm")
    val address = "${packet.address.hostAddress}:${scheme.optInt("http_port", 80)}"
    FoundPlug(result.getString("device_id"), address, scheme.optString("encrypt_type"))
}.getOrNull()

/** Search packet: a header with a checksum, then a public key that the answer of some devices needs. */
internal fun plugQuery(): ByteArray {
    val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2_048) }.generateKeyPair().public.encoded
    val pem = "-----BEGIN PUBLIC KEY-----\n${Base64.getMimeEncoder(64, byteArrayOf(10)).encodeToString(key)}\n-----END PUBLIC KEY-----\n"
    // Android writes "/" as "\/". The plug may not know that.
    val body = JSONObject().put("params", JSONObject().put("rsa_key", pem)).toString().replace("\\/", "/").encodeToByteArray()
    val query = ByteBuffer.allocate(16 + body.size)
        .put(2).put(0).putShort(1).putShort(body.size.toShort()).put(17).put(0)
        .putInt(SecureRandom().nextInt()).putInt(0x5A6B7C8D).put(body).array()
    val sum = CRC32().apply { update(query) }.value.toInt()
    ByteBuffer.wrap(query).putInt(12, sum)
    return query
}

private fun broadcasts(): List<InetAddress> =
    NetworkInterface.getNetworkInterfaces().asSequence().filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
        .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }.toList()
        .plus(InetAddress.getByName("255.255.255.255")).distinct()
