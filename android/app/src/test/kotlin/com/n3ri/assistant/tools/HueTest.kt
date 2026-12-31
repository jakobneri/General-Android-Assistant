package com.n3ri.assistant.tools

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val HOME = """[
 {"type":"room","id":"r1","metadata":{"name":"Schlafzimmer"},"services":[{"rid":"g1","rtype":"grouped_light"}]},
 {"type":"zone","id":"z1","metadata":{"name":"Schreibtisch"},"services":[{"rid":"g2","rtype":"grouped_light"}]},
 {"type":"bridge_home","id":"b","services":[{"rid":"g0","rtype":"grouped_light"}]},
 {"type":"grouped_light","id":"g1","on":{"on":true}},{"type":"grouped_light","id":"g2","on":{"on":false}},
 {"type":"light","id":"l1","metadata":{"name":"Decke"},"on":{"on":true},"dimming":{"brightness":40.3}},
 {"type":"light","id":"l2","metadata":{"name":"Steckdose"},"on":{"on":false}},
 {"type":"scene","id":"s1","metadata":{"name":"Lesen"},"group":{"rid":"r1","rtype":"room"}},
 {"type":"behavior_instance","id":"a1","enabled":true,"metadata":{"name":"Aufwachen"}}]"""

class HueTest {
    private val seen = mutableListOf<String>()
    private var pressed = false
    private var error = false

    /** A bridge with its own certificate, made by the keytool of the JDK. */
    private val server = HttpsServer.create(InetSocketAddress("localhost", 0), 0).apply {
        val file = Files.createTempDirectory("hue").resolve("bridge.p12").toFile()
        val tool = System.getProperty("java.home").orEmpty() + "/bin/keytool"
        val made = ProcessBuilder(
            tool, "-genkeypair", "-keyalg", "EC", "-alias", "b", "-dname", "CN=001788fffe000000", "-storetype", "PKCS12",
            "-keystore", file.path, "-storepass", "secret",
        ).start()
        check(made.waitFor() == 0)
        val keys = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, "secret".toCharArray()) } }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, "secret".toCharArray()) }
        httpsConfigurator = HttpsConfigurator(SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) })
        createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            seen += "${exchange.requestMethod} ${exchange.requestURI} ${exchange.requestHeaders["hue-application-key"]?.first()} $body"
            val answer = when {
                exchange.requestURI.path == "/api" && pressed -> """[{"success":{"username":"key1","clientkey":"x"}}]"""
                exchange.requestURI.path == "/api" -> """[{"error":{"type":101,"description":"link button not pressed"}}]"""
                error -> """{"errors":[{"description":"device unreachable"}],"data":[]}"""
                exchange.requestMethod == "GET" -> """{"errors":[],"data":$HOME}"""
                else -> """{"errors":[],"data":[{"rid":"x"}]}"""
            }.toByteArray()
            exchange.sendResponseHeaders(200, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        start()
    }
    private val address = "localhost:${server.address.port}"

    @After
    fun stop() = server.stop(0)

    @Test
    fun `the pairing needs the button and keeps the certificate`() {
        val bridge = HueBridge(address)
        assertNull(bridge.pair())
        pressed = true
        assertEquals("key1", bridge.pair())
        assertEquals("Decke", HueBridge(address, "key1", bridge.fingerprint).read().lamps.first().name)
        assertTrue(seen.last().startsWith("GET /clip/v2/resource key1"))
        assertThrows(IOException::class.java) { HueBridge(address, "key1", "other").read() }
    }

    @Test
    fun `an error of the bridge becomes the reason`() {
        error = true
        val problem = assertThrows(ToolProblem::class.java) { HueBridge(address, "k").put("light", "l1", JSONObject()) }
        assertTrue(problem.message!!.contains("device unreachable"))
    }

    @Test
    fun `names find rooms, lamps and all lamps`() {
        val home = HueHome(JSONArray(HOME))
        assertEquals("g1", lightTarget(home, "schlafzimmer").third)
        assertEquals("l1", lightTarget(home, "Decke").third)
        assertEquals("g0", lightTarget(home, "alle").third)
        assertThrows(ToolProblem::class.java) { lightTarget(home, "Küche") }
        assertEquals("Schlafzimmer", home.scenes.single().room)
        assertEquals(
            """
            Räume: Schlafzimmer (an), Schreibtisch (aus)
            Lampen: Decke (an, 40 %), Steckdose (aus)
            Szenen: Schlafzimmer: Lesen
            Automatisierungen: Aufwachen (an)
            """.trimIndent(),
            home.describe(),
        )
    }

    @Test
    fun `brightness and color switch the light on`() {
        val change = lightChange(JSONObject("""{"brightness":40,"color":"#0000ff"}"""))
        assertTrue(change.getJSONObject("on").getBoolean("on"))
        assertEquals(40.0, change.getJSONObject("dimming").getDouble("brightness"), 0.0)
        val xy = change.getJSONObject("color").getJSONObject("xy")
        assertEquals(0.15, xy.getDouble("x"), 0.001)
        assertEquals(0.06, xy.getDouble("y"), 0.001)
        assertEquals("""{"on":{"on":false}}""", lightChange(JSONObject("""{"on":false,"brightness":40}""")).toString())
        assertThrows(ToolProblem::class.java) { lightChange(JSONObject()) }
        assertThrows(ToolProblem::class.java) { xyOf("blau") }
    }
}
