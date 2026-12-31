package com.n3ri.assistant.link

/** Pages of the sign-in in the browser. They reload by themselves and need no script. */
object Pages {
    fun waiting(signIn: SignIn) = page(
        """
        <h1>${signIn.code}</h1>
        <p>Dein Handy zeigt dieselbe Zahl. Tippe dort auf „Erlauben“.</p>
        <p>${escape(signIn.name)} möchte dein Handy steuern. Danach geht es zurück zu ${escape(signIn.host)}.</p>
        """.trimIndent(),
        200,
        "refresh" to "2",
    )

    fun message(text: String, status: Int) = page("<p>${escape(text)}</p>", status)

    fun redirect(url: String, vararg headers: Pair<String, String>) =
        Reply(302, headers = mapOf("location" to url, "cache-control" to "no-store", "referrer-policy" to "no-referrer") + headers)

    private fun escape(text: String) = text.replace(Regex("[&<>\"']")) { "&#${it.value[0].code};" }

    private fun page(content: String, status: Int, vararg headers: Pair<String, String>) = Reply(
        status,
        """
        <!doctype html>
        <html lang="de">
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width">
        <title>Assistant</title>
        <style>
        body { margin: 0; min-height: 100vh; box-sizing: border-box; padding: 18px; background: #f7bccb; color: #000; font: 500 17px/1.5 "Atkinson Hyperlegible Next", system-ui, sans-serif; }
        h1 { margin: 0; font: 700 min(38vw, 220px)/1 "TeX Gyre Heros", Helvetica, Arial, sans-serif; letter-spacing: -.036em; }
        p { max-width: 34em; }
        </style>
        """.trimIndent() + "\n$content\n</html>",
        mapOf(
            "content-type" to "text/html; charset=utf-8",
            "cache-control" to "no-store",
            "content-security-policy" to "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'",
            "referrer-policy" to "no-referrer",
        ) + headers,
    )
}
