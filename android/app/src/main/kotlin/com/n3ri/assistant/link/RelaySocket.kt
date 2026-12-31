package com.n3ri.assistant.link

import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/** One connection from the phone to the relay. It gives each request to [handle] and sends the answer back. */
class RelaySocket(
    base: String,
    secret: String,
    private val workers: ExecutorService,
    private val handle: (Request) -> Reply,
    private val onOpen: () -> Unit,
    /** Called once, with the reason, when the connection ends. */
    private val onEnd: (String) -> Unit,
) : WebSocketListener() {
    private var ended = false
    private val socket = http.newWebSocket(
        okhttp3.Request.Builder().url("$base/phone").header("Authorization", "Bearer $secret").build(),
        this,
    )

    fun close() {
        if (!socket.close(1000, null)) socket.cancel()
    }

    override fun onOpen(webSocket: WebSocket, response: Response) = onOpen()

    override fun onMessage(webSocket: WebSocket, text: String) {
        workers.execute {
            val data = JSONObject(text)
            val headers = data.getJSONObject("headers")
            val reply = try {
                handle(
                    Request(
                        data.getString("method"), data.getString("path"), data.getString("query"),
                        headers.keys().asSequence().associateWith(headers::getString), data.getString("body"),
                    ),
                )
            } catch (_: Throwable) {
                // The reason can contain content of the request, so it does not leave the phone.
                Reply(500)
            }
            webSocket.send(
                JSONObject()
                    .put("id", data.getString("id"))
                    .put("status", reply.status)
                    .put("headers", JSONObject(reply.headers))
                    .put("body", reply.body)
                    .toString(),
            )
        }
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(1000, null)
        end(if (reason == "replaced") "Eine andere Verbindung hat übernommen" else "Die Vermittlung hat getrennt")
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = end("Getrennt")

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = end(
        when {
            response?.code == 403 -> "Die Vermittlung lehnt dieses Handy ab"
            response != null -> "Unter dieser Adresse läuft keine Vermittlung (HTTP ${response.code})"
            else -> "Keine Verbindung zur Vermittlung"
        },
    )

    @Synchronized
    private fun end(reason: String) {
        if (ended) return
        ended = true
        onEnd(reason)
    }

    private companion object {
        val http: OkHttpClient by lazy {
            OkHttpClient.Builder().pingInterval(30, TimeUnit.SECONDS).connectTimeout(10, TimeUnit.SECONDS).build()
        }
    }
}
