package com.n3ri.assistant.tools

import com.sun.net.httpserver.HttpServer
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Base64
import java.util.zip.CRC32
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlugTest {
    private val account = TapoPlug.account("me@example.com", "Secret1")
    private var on = false
    private var code = 0
    private val theirs = ByteArray(16) { (it + 100).toByte() }
    private lateinit var mine: ByteArray
    private lateinit var session: KlapSession

    /** A plug that speaks KLAP. */
    private val server = HttpServer.create(InetSocketAddress("localhost", 0), 0).apply {
        createContext("/app/") { exchange ->
            val body = exchange.requestBody.readBytes()
            val known = exchange.requestHeaders["Cookie"]?.first() == "TP_SESSIONID=ABC"
            var status = 200
            val answer = when (exchange.requestURI.path.substringAfterLast('/')) {
                "handshake1" -> {
                    mine = body
                    exchange.responseHeaders.add("Set-Cookie", "TP_SESSIONID=ABC;TIMEOUT=86400")
                    theirs + sha256(mine, theirs, account)
                }
                "handshake2" -> {
                    if (!known || !body.contentEquals(sha256(theirs, mine, account))) status = 403
                    session = KlapSession(mine, theirs, account)
                    ByteArray(0)
                }
                else -> {
                    // The same number and key on both sides give the same bytes, so sealing an answer needs a second session.
                    session.seal(ByteArray(0))
                    assertEquals("seq=${session.sequence}", exchange.requestURI.query)
                    val request = JSONObject(session.open(body).decodeToString())
                    request.optJSONObject("params")?.let { on = it.getBoolean("device_on") }
                    val name = Base64.getEncoder().encodeToString("Schreibtisch".encodeToByteArray())
                    val text = """{"error_code":$code,"result":{"nickname":"$name","device_on":$on}}"""
                    val copy = KlapSession(mine, theirs, account)
                    var sealed: ByteArray
                    do sealed = copy.seal(text.encodeToByteArray()) while (copy.sequence != session.sequence)
                    if (known) sealed else ByteArray(0)
                }
            }
            exchange.sendResponseHeaders(status, if (answer.isEmpty()) -1 else answer.size.toLong())
            exchange.responseBody.use { if (answer.isNotEmpty()) it.write(answer) }
        }
        start()
    }
    private val address = "localhost:${server.address.port}"

    @After
    fun stop() = server.stop(0)

    @Test
    fun `switches and reads the plug`() {
        val plug = TapoPlug(address, listOf(TapoPlug.account("ME@example.com", "Secret1"), account))
        assertFalse(plug.read().on)
        plug.set(true)
        assertTrue(on)
        assertTrue(plug.read().on)
        assertEquals("Schreibtisch", plug.read().name)
        assertArrayEquals(account, plug.account)
    }

    @Test
    fun `a wrong password and an error of the plug have a reason`() {
        val found = FoundPlug("1", address, "KLAP")
        val wrong = assertThrows(ToolProblem::class.java) {
            talk(found) { TapoPlug(address, listOf(TapoPlug.account("me@example.com", "x"))).read() }
        }
        assertTrue(wrong.message!!.startsWith("E-Mail oder Passwort"))
        code = -1008
        val failed = assertThrows(ToolProblem::class.java) { TapoPlug(address, listOf(account)).set(true) }
        assertEquals("Die Steckdose meldet den Fehler -1008.", failed.message)
    }

    @Test
    fun `closed and old firmware have a reason`() {
        assertTrue(assertThrows(ToolProblem::class.java) { talk(FoundPlug("1", "", "TPAP")) {} }.message!!.contains("Drittanbieter"))
        assertTrue(assertThrows(ToolProblem::class.java) { talk(FoundPlug("1", "", "AES")) {} }.message!!.contains("Firmware"))
    }

    /** Values from the KLAP code of python-kasa. */
    @Test
    fun `the encryption matches the reference`() {
        assertEquals("a2c7f4a946c73fc72629968276593404d719d0d22b598f1c034dc1666d3747d0", account.hex())
        val klap = KlapSession(ByteArray(16) { it.toByte() }, theirs, account)
        val sealed = klap.seal("""{"method":"get_device_info"}""".encodeToByteArray())
        assertEquals(-2032607355, klap.sequence)
        assertEquals("d1df2f5aadf47559ab019c54bf8e0bc654675462b5d8a1294418885de1c1a8aa" +
            "dd58f2808b24da46a4554f7ab4050ff90b47c923c6fd383d2e2e3ae081193ff8", sealed.hex())
    }

    @Test
    fun `the search finds plugs only`() {
        val local = InetAddress.getLoopbackAddress()
        DatagramSocket(0, local).use { socket ->
            thread {
                val packet = DatagramPacket(ByteArray(4_096), 4_096)
                socket.receive(packet)
                for ((id, type) in listOf("a" to "SMART.TAPOPLUG", "b" to "SMART.TAPOBULB")) {
                    val text = """{"result":{"device_id":"$id","device_type":"$type","mgt_encrypt_schm":{"encrypt_type":"KLAP","http_port":80}}}"""
                    val bytes = ByteArray(16) + text.encodeToByteArray()
                    socket.send(DatagramPacket(bytes, bytes.size, packet.socketAddress))
                }
                socket.send(DatagramPacket(ByteArray(3), 3, packet.socketAddress))
            }
            val found = searchPlugs(millis = 600, port = socket.localPort, targets = listOf(local)).single()
            assertEquals(listOf("a", "127.0.0.1:80", "KLAP"), listOf(found.id, found.address, found.protocol))
        }
    }

    @Test
    fun `the search packet has a checksum`() {
        val query = plugQuery()
        val sum = query.copyOfRange(12, 16).hex()
        byteArrayOf(0x5A, 0x6B, 0x7C, 0x8D.toByte()).copyInto(query, 12)
        assertEquals(sum, "%08x".format(CRC32().apply { update(query) }.value))
        assertEquals("02000001", query.copyOf(4).hex())
        assertTrue(JSONObject(String(query, 16, query.size - 16)).getJSONObject("params").getString("rsa_key").startsWith("-----BEGIN PUBLIC KEY-----\n"))
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
