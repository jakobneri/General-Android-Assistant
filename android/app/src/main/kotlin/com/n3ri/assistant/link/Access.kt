package com.n3ri.assistant.link

import java.net.URI
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** An AI client that the owner approved. Only hashes of its tokens are stored. */
data class Grant(
    val id: String,
    val name: String,
    val host: String,
    val client: String,
    val since: Long,
    val access: String = "",
    val accessUntil: Long = 0,
    val oldAccess: String = "",
    val oldAccessUntil: Long = 0,
    val refresh: String = "",
    val refreshUntil: Long = 0,
    val oldRefresh: String = "",
    val oldRefreshUntil: Long = 0,
) {
    fun toJson() = JSONObject()
        .put("id", id).put("name", name).put("host", host).put("client", client).put("since", since)
        .put("access", access).put("accessUntil", accessUntil)
        .put("oldAccess", oldAccess).put("oldAccessUntil", oldAccessUntil)
        .put("refresh", refresh).put("refreshUntil", refreshUntil)
        .put("oldRefresh", oldRefresh).put("oldRefreshUntil", oldRefreshUntil)

    companion object {
        fun from(data: JSONObject) = Grant(
            data.getString("id"), data.getString("name"), data.getString("host"), data.getString("client"),
            data.getLong("since"),
            data.getString("access"), data.getLong("accessUntil"),
            data.getString("oldAccess"), data.getLong("oldAccessUntil"),
            data.getString("refresh"), data.getLong("refreshUntil"),
            data.getString("oldRefresh"), data.getLong("oldRefreshUntil"),
        )

        fun list(text: String): List<Grant> = JSONArray(text).let { all -> List(all.length()) { from(all.getJSONObject(it)) } }

        fun text(grants: List<Grant>) = JSONArray(grants.map { it.toJson() }).toString()
    }
}

interface GrantStore {
    var grants: List<Grant>
}

/** An open sign-in. The page of the AI client and the phone show the same [code]. */
class SignIn(
    val id: String,
    val name: String,
    val host: String,
    val code: String,
    val until: Long,
    internal val client: String,
    internal val redirect: String,
    internal val state: String?,
    internal val challenge: String,
    /** Hash of the cookie that ties the sign-in to the browser that started it. */
    internal val browser: String,
) {
    internal var allowed: Boolean? = null
    internal var secretHash: String? = null
    internal var secretUntil = 0L
}

/**
 * OAuth 2.1 server for AI clients: registration, PKCE and rotating tokens.
 * Nobody gets a token without a yes on the phone.
 */
class Access(
    private val key: String,
    private val store: GrantStore,
    private val now: () -> Long = System::currentTimeMillis,
    /** True for a short time after the owner allowed a new sign-in in the app. */
    private val isOpen: () -> Boolean,
    private val ask: (SignIn) -> Unit,
) {
    private val open = mutableMapOf<String, SignIn>()

    fun protectedResource(base: String) = json(
        JSONObject()
            .put("resource", "$base/mcp")
            .put("authorization_servers", JSONArray(listOf(base)))
            .put("bearer_methods_supported", JSONArray(listOf("header")))
            .put("resource_name", "Assistant"),
    )

    fun authorizationServer(base: String) = json(
        JSONObject()
            .put("issuer", base)
            .put("authorization_endpoint", "$base/authorize")
            .put("token_endpoint", "$base/token")
            .put("registration_endpoint", "$base/register")
            .put("response_types_supported", JSONArray(listOf("code")))
            .put("grant_types_supported", JSONArray(listOf("authorization_code", "refresh_token")))
            .put("code_challenge_methods_supported", JSONArray(listOf("S256")))
            .put("token_endpoint_auth_methods_supported", JSONArray(listOf("none"))),
    )

    /** Clients are not stored: the ID carries the client and a signature. */
    fun register(body: String): Reply {
        val data = runCatching { JSONObject(body) }.getOrNull()
        val redirects = data?.optJSONArray("redirect_uris")?.let { all -> List(all.length()) { all.optString(it) } }.orEmpty()
        if (redirects.isEmpty() || redirects.size > 5 || !redirects.all(::isRedirect)) return refuse("invalid_redirect_uri")
        val name = data!!.optString("client_name").replace(NOT_IN_NAMES, " ").trim().take(40).ifBlank { "Unbekannt" }
        val client = Secrets.base64(JSONObject().put("name", name).put("redirects", JSONArray(redirects)).toString().toByteArray())
        return json(
            JSONObject()
                .put("client_id", "$client.${Secrets.sign(key, client)}")
                .put("client_name", name)
                .put("redirect_uris", JSONArray(redirects))
                .put("grant_types", JSONArray(listOf("authorization_code", "refresh_token")))
                .put("response_types", JSONArray(listOf("code")))
                .put("token_endpoint_auth_method", "none"),
            201,
        )
    }

    fun authorize(base: String, query: String): Reply {
        if (!isOpen()) {
            return Pages.message("Tippe zuerst auf deinem Handy in der App „Assistant“ unter „Claude“ auf „Anmeldung zulassen“. Lade danach diese Seite neu.", 403)
        }
        val values = formOf(query)
        val redirect = values["redirect_uri"].orEmpty()
        val client = client(values["client_id"].orEmpty())
        if (client == null || client.second.none { sameRedirect(it, redirect) }) {
            return Pages.message("Diese Anmeldung ist ungültig. Starte sie in deinem KI-Programm neu.", 400)
        }
        val challenge = values["code_challenge"].orEmpty()
        if (values["response_type"] != "code" || values["code_challenge_method"] != "S256" || challenge.isEmpty()) {
            return Pages.message("Das KI-Programm nutzt ein Anmeldeverfahren, das hier nicht geht.", 400)
        }
        if ((values["resource"] ?: "$base/mcp") != "$base/mcp") {
            return Pages.message("Die Adresse passt nicht zu diesem Handy.", 400)
        }
        val browser = Secrets.random(32)
        val signIn = SignIn(
            id = Secrets.random(16),
            name = client.first,
            host = URI(redirect).host,
            code = Secrets.code(),
            until = now() + SIGN_IN_MS,
            client = values.getValue("client_id"),
            redirect = redirect,
            state = values["state"],
            challenge = challenge,
            browser = Secrets.hash(browser),
        )
        synchronized(this) {
            open.values.removeAll { it.until < now() }
            if (open.size >= MAX_OPEN) {
                return Pages.message("Es sind schon mehrere Anmeldungen offen. Versuch es in fünf Minuten noch einmal.", 429)
            }
            open[signIn.id] = signIn
        }
        ask(signIn)
        val cookie = "${cookieOf(signIn)}=$browser; Path=${URI(base).path}; Max-Age=${SIGN_IN_MS / 1000}; Secure; HttpOnly; SameSite=Lax"
        return Pages.redirect("$base/wait?request=${signIn.id}", "set-cookie" to cookie)
    }

    /** The page that waits for the owner loads this again and again. Only the browser that started the sign-in sees it. */
    @Synchronized
    fun wait(query: String, cookies: String?): Reply {
        val signIn = open[formOf(query)["request"]]
        if (signIn == null || signIn.until < now() || signIn.secretHash != null) {
            return Pages.message("Diese Anmeldung ist abgelaufen. Starte sie in deinem KI-Programm neu.", 410)
        }
        val browser = cookies.orEmpty().split(";").map(String::trim)
            .firstNotNullOfOrNull { it.substringAfter("${cookieOf(signIn)}=", "").ifEmpty { null } }
        if (browser == null || !Secrets.same(signIn.browser, Secrets.hash(browser))) {
            return Pages.message("Diese Anmeldung hat in einem anderen Browser begonnen. Starte sie in deinem KI-Programm neu.", 403)
        }
        return when (signIn.allowed) {
            null -> Pages.waiting(signIn)
            false -> {
                open.remove(signIn.id)
                Pages.redirect(withQuery(signIn.redirect, "error" to "access_denied", "state" to signIn.state))
            }
            true -> {
                val secret = Secrets.random(32)
                signIn.secretHash = Secrets.hash(secret)
                signIn.secretUntil = now() + CODE_MS
                Pages.redirect(withQuery(signIn.redirect, "code" to "${signIn.id}.$secret", "state" to signIn.state))
            }
        }
    }

    @Synchronized
    fun decide(id: String, allow: Boolean) {
        open[id]?.takeIf { it.allowed == null && it.until >= now() }?.allowed = allow
    }

    @Synchronized
    fun token(body: String): Reply {
        val form = formOf(body)
        val (id, secret) = split(form["code"] ?: form["refresh_token"]) ?: return refuse("invalid_request")
        val hash = Secrets.hash(secret)
        val client = form["client_id"].orEmpty()
        return when (form["grant_type"]) {
            "authorization_code" -> {
                val signIn = open[id]
                val expected = signIn?.secretHash
                if (signIn == null || expected == null || !Secrets.same(expected, hash)) return refuse("invalid_grant")
                open.remove(id)
                val valid = signIn.secretUntil >= now() && signIn.client == client &&
                    signIn.redirect == form["redirect_uri"] &&
                    Secrets.same(signIn.challenge, Secrets.hash(form["code_verifier"].orEmpty()))
                if (valid) issue(Grant(id, signIn.name, signIn.host, client, now())) else refuse("invalid_grant")
            }
            "refresh_token" -> {
                val grant = store.grants.find { it.id == id && it.client == client } ?: return refuse("invalid_grant")
                val valid = matches(grant.refresh, grant.refreshUntil, hash) || matches(grant.oldRefresh, grant.oldRefreshUntil, hash)
                if (valid) issue(grant) else refuse("invalid_grant")
            }
            else -> refuse("unsupported_grant_type")
        }
    }

    private fun issue(grant: Grant): Reply {
        val access = Secrets.random(32)
        val refresh = Secrets.random(32)
        val next = grant.copy(
            access = Secrets.hash(access),
            accessUntil = now() + ACCESS_MS,
            oldAccess = grant.access,
            oldAccessUntil = grant.accessUntil,
            refresh = Secrets.hash(refresh),
            refreshUntil = now() + REFRESH_MS,
            oldRefresh = grant.refresh,
            oldRefreshUntil = now() + OLD_REFRESH_MS,
        )
        store.grants = store.grants.filter { it.id != grant.id } + next
        return json(
            JSONObject()
                .put("access_token", "${grant.id}.$access")
                .put("token_type", "Bearer")
                .put("expires_in", ACCESS_MS / 1000)
                .put("refresh_token", "${grant.id}.$refresh"),
        )
    }

    @Synchronized
    fun grantOf(authorization: String?): Grant? {
        val (id, secret) = split(authorization?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.drop(7)) ?: return null
        val grant = store.grants.find { it.id == id } ?: return null
        val hash = Secrets.hash(secret)
        return grant.takeIf {
            matches(it.access, it.accessUntil, hash) || matches(it.oldAccess, it.oldAccessUntil, hash)
        }
    }

    @Synchronized
    fun remove(id: String) {
        store.grants = store.grants.filter { it.id != id }
    }

    private fun matches(stored: String, until: Long, hash: String) =
        stored.isNotEmpty() && until > now() && Secrets.same(stored, hash)

    private fun split(token: String?): Pair<String, String>? =
        token?.split(".")?.takeIf { it.size == 2 && it.none(String::isEmpty) }?.let { it[0] to it[1] }

    private fun client(id: String): Pair<String, List<String>>? {
        val (data, signature) = split(id) ?: return null
        if (!Secrets.same(signature, Secrets.sign(key, data))) return null
        val client = JSONObject(String(Base64.getUrlDecoder().decode(data)))
        val redirects = client.getJSONArray("redirects")
        return client.getString("name") to List(redirects.length()) { redirects.getString(it) }
    }

    private fun cookieOf(signIn: SignIn) = "signin-${signIn.id}"

    private fun refuse(error: String) = json(JSONObject().put("error", error), 400)

    companion object {
        const val SIGN_IN_MS = 5 * 60_000L
        private const val CODE_MS = 60_000L
        private const val ACCESS_MS = 60 * 60_000L
        private const val REFRESH_MS = 90 * 24 * 60 * 60_000L
        /** Two refreshes at the same time must both succeed. */
        private const val OLD_REFRESH_MS = 60_000L
        private const val MAX_OPEN = 3

        /** Line breaks and invisible or direction signs could change how a question reads. */
        private val NOT_IN_NAMES = Regex("[\\p{C}\\p{Z}]+")

        private fun uri(text: String) = text.takeIf { it.length <= 300 }?.let { runCatching { URI(it) }.getOrNull() }?.takeIf { it.host != null }

        private fun isLoopback(uri: URI) = uri.scheme == "http" && uri.host in setOf("localhost", "127.0.0.1", "[::1]")

        private fun isRedirect(text: String) = uri(text)?.let { it.scheme == "https" || isLoopback(it) } == true

        /** RFC 8252: the port of a loopback address can change. */
        private fun sameRedirect(known: String, wanted: String): Boolean {
            if (known == wanted) return true
            val a = uri(known) ?: return false
            val b = uri(wanted) ?: return false
            return isLoopback(a) && isLoopback(b) && a.host == b.host && a.path == b.path && a.query == b.query
        }
    }
}
