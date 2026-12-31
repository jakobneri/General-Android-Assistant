package com.n3ri.assistant.link

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val ROOT = "/p/0123"
private const val BASE = "https://relay.example$ROOT"
private const val REDIRECT = "https://claude.ai/api/mcp/auth_callback"
private const val VERIFIER = "verifier"

class PhoneServerTest {
    private var time = 1_000_000L
    private val asked = mutableListOf<SignIn>()
    private val store = object : GrantStore {
        // Through text, so that the stored form is part of the test.
        private var text = "[]"
        override var grants: List<Grant>
            get() = Grant.list(text)
            set(value) { text = Grant.text(value) }
    }
    private var isOpen = true
    private val access = Access("key", store, { time }, { isOpen }) { asked += it }
    private val tools = object : ToolBox {
        override fun list() = JSONArray().put(JSONObject().put("name", "flashlight_set"))
        override fun call(client: Grant, name: String, arguments: JSONObject) =
            Answer("${client.name} $name ${arguments.opt("on")}", failed = name == "bad")
    }
    private val server = PhoneServer(BASE, "1", access, tools)

    private fun get(path: String, query: String = "", cookie: String? = null) =
        server.handle(Request("GET", path, query, if (cookie == null) emptyMap() else mapOf("cookie" to cookie)))
    private fun post(path: String, body: String, headers: Map<String, String> = emptyMap()) =
        server.handle(Request("POST", ROOT + path, headers = headers, body = body))
    private fun form(vararg values: Pair<String, String>) = withQuery("", *values).drop(1)
    private fun rpc(token: String, method: String, params: JSONObject = JSONObject()) = post(
        "/mcp",
        JSONObject().put("jsonrpc", "2.0").put("id", 7).put("method", method).put("params", params).toString(),
        mapOf("authorization" to "Bearer $token"),
    )

    private fun register(redirect: String = REDIRECT, name: String = "Claude"): String {
        val reply = post("/register", JSONObject().put("client_name", name).put("redirect_uris", JSONArray(listOf(redirect))).toString())
        assertEquals(201, reply.status)
        return JSONObject(reply.body).getString("client_id")
    }

    private fun authorize(client: String, vararg changes: Pair<String, String>): Reply {
        val values = mapOf(
            "response_type" to "code", "client_id" to client, "redirect_uri" to REDIRECT, "state" to "s 1",
            "code_challenge" to Secrets.hash(VERIFIER), "code_challenge_method" to "S256", "resource" to "$BASE/mcp",
        ) + changes
        return get("$ROOT/authorize", form(*values.toList().toTypedArray()))
    }

    private fun cookie(reply: Reply) = reply.headers.getValue("set-cookie").substringBefore(";")

    private fun waitFor(reply: Reply, cookie: String? = cookie(reply)): Reply {
        assertEquals(302, reply.status)
        val (path, query) = reply.headers.getValue("location").removePrefix("https://relay.example").split("?")
        return get(path, query, cookie)
    }

    private fun back(reply: Reply) = formOf(reply.headers.getValue("location").substringAfter("?"))

    private fun code(client: String): String {
        val started = authorize(client)
        access.decide(asked.last().id, true)
        return back(waitFor(started)).getValue("code")
    }

    private fun exchange(client: String, code: String, verifier: String = VERIFIER) = post(
        "/token",
        form("grant_type" to "authorization_code", "client_id" to client, "code" to code, "redirect_uri" to REDIRECT, "code_verifier" to verifier),
    )

    private fun refresh(client: String, token: String) =
        post("/token", form("grant_type" to "refresh_token", "client_id" to client, "refresh_token" to token))

    private fun signIn(client: String = register()): JSONObject {
        val reply = exchange(client, code(client))
        assertEquals(200, reply.status)
        return JSONObject(reply.body)
    }

    @Test
    fun `a client finds the sign-in`() {
        val refused = post("/mcp", "{}")
        assertEquals(401, refused.status)
        val metadata = refused.headers.getValue("www-authenticate").substringAfter("resource_metadata=\"").dropLast(1)
        val resource = JSONObject(get(metadata.removePrefix("https://relay.example")).body)
        assertEquals("$BASE/mcp", resource.getString("resource"))
        assertEquals(BASE, resource.getJSONArray("authorization_servers").getString(0))
        val server = JSONObject(get("/.well-known/oauth-authorization-server$ROOT").body)
        assertEquals(BASE, server.getString("issuer"))
        assertEquals("$BASE/token", server.getString("token_endpoint"))
    }

    @Test
    fun `an approved client lists and calls tools`() {
        val token = signIn().getString("access_token")
        val start = JSONObject(rpc(token, "initialize", JSONObject().put("protocolVersion", "2025-06-18")).body)
        assertEquals(7, start.getInt("id"))
        assertEquals("2025-06-18", start.getJSONObject("result").getString("protocolVersion"))
        val list = JSONObject(rpc(token, "tools/list").body).getJSONObject("result").getJSONArray("tools")
        assertEquals("flashlight_set", list.getJSONObject(0).getString("name"))
        val params = JSONObject().put("name", "flashlight_set").put("arguments", JSONObject().put("on", true))
        val result = JSONObject(rpc(token, "tools/call", params).body).getJSONObject("result")
        assertEquals("Claude flashlight_set true", result.getJSONArray("content").getJSONObject(0).getString("text"))
        assertFalse(result.getBoolean("isError"))
        assertEquals(-32601, JSONObject(rpc(token, "other").body).getJSONObject("error").getInt("code"))
        val note = post("/mcp", """{"jsonrpc":"2.0","method":"notifications/initialized"}""", mapOf("authorization" to "Bearer $token"))
        assertEquals(202, note.status)
    }

    @Test
    fun `nobody gets a code before the owner decides`() {
        val started = authorize(register(name = "<b>Claude"))
        val page = waitFor(started)
        assertEquals(200, page.status)
        assertTrue(page.body.contains("<h1>${asked.single().code}</h1>"))
        assertFalse(page.body.contains("<b>"))
        access.decide(asked.single().id, false)
        assertEquals(mapOf("error" to "access_denied", "state" to "s 1"), back(waitFor(started)))
        assertTrue(store.grants.isEmpty())
    }

    @Test
    fun `only the browser that started a sign-in completes it`() {
        val started = authorize(register())
        assertTrue(started.headers.getValue("set-cookie").endsWith("; Path=$ROOT; Max-Age=300; Secure; HttpOnly; SameSite=Lax"))
        val other = cookie(authorize(register()))
        access.decide(asked.first().id, true)
        for (wrong in listOf(null, other, cookie(started) + "x", cookie(started).substringBefore("=") + "=")) {
            val reply = waitFor(started, wrong)
            assertEquals(403, reply.status)
            assertFalse(reply.body.contains(asked.first().code))
        }
        assertTrue("code" in back(waitFor(started, "$other; ${cookie(started)}")))
    }

    @Test
    fun `a sign-in starts only while the owner allows it`() {
        val client = register()
        isOpen = false
        assertEquals(403, authorize(client).status)
        assertTrue(asked.isEmpty())
        val before = signInWhileOpen(client)
        assertEquals(200, rpc(before.getString("access_token"), "ping").status)
        assertEquals(200, refresh(client, before.getString("refresh_token")).status)
    }

    private fun signInWhileOpen(client: String): JSONObject {
        isOpen = true
        return signIn(client).also { isOpen = false }
    }

    @Test
    fun `the name of a client cannot change how the question reads`() {
        authorize(register(name = "Claude\n\n\u202Eevil\u200B " + "x".repeat(100)))
        assertTrue(asked.single().name.startsWith("Claude evil x"))
        assertEquals(40, asked.single().name.length)
    }

    @Test
    fun `a sign-in ends after five minutes`() {
        val started = authorize(register())
        time += Access.SIGN_IN_MS + 1
        access.decide(asked.single().id, true)
        assertEquals(410, waitFor(started).status)
    }

    @Test
    fun `a code works once and only with the verifier`() {
        val client = register()
        val first = code(client)
        assertEquals(400, exchange(client, first, "wrong").status)
        assertEquals(400, exchange(client, first).status)
        val second = code(client)
        assertEquals(200, exchange(client, second).status)
        assertEquals(400, exchange(client, second).status)
    }

    @Test
    fun `a removed approval ends the access`() {
        val client = register()
        val tokens = signIn(client)
        access.remove(store.grants.single().id)
        assertEquals(401, rpc(tokens.getString("access_token"), "ping").status)
        assertEquals("invalid_grant", JSONObject(refresh(client, tokens.getString("refresh_token")).body).getString("error"))
    }

    @Test
    fun `tokens end and a refresh gives new ones`() {
        val client = register()
        val first = signIn(client)
        time += 61 * 60_000
        assertEquals(401, rpc(first.getString("access_token"), "ping").status)
        val next = JSONObject(refresh(client, first.getString("refresh_token")).body)
        assertEquals(200, rpc(next.getString("access_token"), "ping").status)
        assertNotEquals(first.getString("refresh_token"), next.getString("refresh_token"))
        time += 61_000
        assertEquals(400, refresh(client, first.getString("refresh_token")).status)
        assertEquals(400, refresh("other", next.getString("refresh_token")).status)
        assertEquals(1, store.grants.size)
        assertFalse(Grant.text(store.grants).contains(next.getString("refresh_token").substringAfter(".")))
    }

    @Test
    fun `a foreign address or a forged client fails`() {
        val client = register()
        assertEquals(400, authorize(client, "redirect_uri" to "https://evil.example/").status)
        assertEquals(400, authorize(client.substringBefore(".") + ".x").status)
        assertEquals(400, authorize(client, "resource" to "https://other.example/mcp").status)
        assertEquals(400, authorize(client, "code_challenge_method" to "plain").status)
        assertEquals(400, post("/register", """{"redirect_uris":["http://evil.example/"]}""").status)
        assertTrue(asked.isEmpty())
        val local = register("http://localhost/callback")
        assertEquals(302, authorize(local, "redirect_uri" to "http://localhost:3118/callback").status)
    }

    @Test
    fun `only three sign-ins are open at the same time`() {
        val client = register()
        repeat(3) { assertEquals(302, authorize(client).status) }
        assertEquals(429, authorize(client).status)
        time += Access.SIGN_IN_MS + 1
        assertEquals(302, authorize(client).status)
    }
}
