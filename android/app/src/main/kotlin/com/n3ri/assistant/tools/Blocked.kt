package com.n3ri.assistant.tools

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** Apps whose screen an AI client can neither read nor use. The list of the owner adds to the fixed rules. */
@SuppressLint("StaticFieldLeak") // application context
class Blocked private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("blocked", Context.MODE_PRIVATE)
    private var state by mutableStateOf(prefs.getStringSet("apps", null)?.toSet().orEmpty())

    var apps: Set<String>
        get() = state
        set(value) {
            prefs.edit { putStringSet("apps", value) }
            state = value
        }

    /** Ends the tool if [packageName] is off limits. */
    fun check(packageName: String) {
        val name = context.appName(packageName)
        when {
            packageName == context.packageName || packageName.startsWith("com.n3ri.assistant") ->
                throw ToolProblem("Die App „Assistant“ bedient nur der Nutzer selbst.")
            packageName in SYSTEM -> throw ToolProblem("Einstellungen und Freigaben von Android bedient nur der Nutzer selbst.")
            packageName in apps || isSensitive(packageName, name) ->
                throw ToolProblem("„$name“ ist gesperrt. Banking- und Passwort-Apps und selbst gesperrte Apps liest und bedient Claude nicht.")
        }
    }

    companion object {
        private val SYSTEM = setOf(
            "android", "com.android.systemui", "com.android.settings", "com.google.android.permissioncontroller", "com.android.permissioncontroller",
            "com.google.android.packageinstaller", "com.android.packageinstaller", "com.google.android.gms", "com.android.credentialmanager",
        )
        @Volatile private var instance: Blocked? = null

        fun of(context: Context): Blocked = instance ?: synchronized(this) {
            instance ?: Blocked(context.applicationContext).also { instance = it }
        }
    }
}

private val SENSITIVE_PART = listOf(
    "bank", "sparkasse", "paypal", "wallet", "authenticator", "password", "passwort", "keepass", "bitwarden", "lastpass", "dashlane",
    "onepassword", "1password", "protonpass", "nordpass", "enpass", "securego", "pushtan", "phototan", "klarna", "revolut", "traderepublic",
    "trade republic", "scalable", "coinbase", "binance", "bitpanda", "comdirect", "consorsbank", "kreditkarte", "creditcard", "ausweis", "elster",
)
private val SENSITIVE_WORD = setOf("n26", "ing", "dkb", "tan", "vr", "bunq", "wise", "c24", "tresor", "vault", "finanzen", "finance", "depot", "2fa", "otp", "aegis", "passkey")

/** Better one app too many: the owner can still use it by hand. */
internal fun isSensitive(packageName: String, name: String): Boolean {
    val texts = listOf(packageName.lowercase(), name.lowercase())
    return texts.any { text -> SENSITIVE_PART.any { it in text } || text.split(Regex("[^\\p{L}0-9]+")).any { it in SENSITIVE_WORD } }
}
