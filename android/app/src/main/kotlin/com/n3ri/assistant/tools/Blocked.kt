package com.n3ri.assistant.tools

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.net.toUri

/** Apps whose screen an AI client can neither read nor use. The list of the owner adds to the fixed rules. */
@SuppressLint("StaticFieldLeak") // application context
class Blocked private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("blocked", Context.MODE_PRIVATE)
    private var added by mutableStateOf(prefs.getStringSet("apps", null)?.toSet().orEmpty())
    private var freed by mutableStateOf(prefs.getStringSet("freed", null)?.toSet().orEmpty())

    /** What the owner can release. The app for SMS is part of it from the start, because of the codes for sign-ins. */
    val apps: Set<String> get() = added + (setOfNotNull(Telephony.Sms.getDefaultSmsPackage(context)) - freed)

    fun add(app: String) = store(added + app, freed - app)

    fun release(app: String) = store(added - app, freed + app)

    private fun store(added: Set<String>, freed: Set<String>) {
        prefs.edit { putStringSet("apps", added).putStringSet("freed", freed) }
        this.added = added
        this.freed = freed
    }

    /** Apps for calls and messages. Each tap can send something there, for example a suggested answer or a sticker. */
    fun isTalk(packageName: String): Boolean {
        val packages = context.packageManager
        val category = runCatching { packages.getApplicationInfo(packageName, 0).category }.getOrNull()
        return packageName in TALK || category == ApplicationInfo.CATEGORY_SOCIAL ||
            packageName == Telephony.Sms.getDefaultSmsPackage(context) ||
            packageName == context.getSystemService(TelecomManager::class.java).defaultDialerPackage ||
            listOf("mailto:", "smsto:", "tel:").any { link ->
                handles(Intent(if (link == "tel:") Intent.ACTION_DIAL else Intent.ACTION_SENDTO, link.toUri()), packageName)
            }
    }

    fun isBrowser(packageName: String) =
        handles(Intent(Intent.ACTION_VIEW, "https://example.org".toUri()).addCategory(Intent.CATEGORY_BROWSABLE), packageName)

    private fun handles(intent: Intent, packageName: String) =
        context.packageManager.queryIntentActivities(intent.setPackage(packageName), 0).isNotEmpty()

    /** Ends the tool if [packageName] is off limits. */
    fun check(packageName: String) {
        val name = context.appName(packageName)
        when {
            packageName == context.packageName || packageName.startsWith("com.n3ri.assistant") ->
                throw ToolProblem("Die App „Assistant“ bedient nur der Nutzer selbst.")
            handles(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), packageName) ->
                throw ToolProblem("Offen ist der Startbildschirm. Eine App startet app_start.")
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
        private val TALK = setOf(
            WHATSAPP, "com.whatsapp.w4b", "com.discord", "org.telegram.messenger", "org.thunderdog.challegram", "org.thoughtcrime.securesms",
            "com.facebook.orca", "com.facebook.katana", "com.instagram.android", "com.snapchat.android", "com.microsoft.teams", "com.Slack",
            "ch.threema.app", "com.skype.raider", "com.viber.voip", "com.google.android.apps.tachyon", "com.google.android.apps.dynamite",
            "com.google.android.gm", "com.microsoft.office.outlook", "com.twitter.android", "com.linkedin.android", "com.reddit.frontpage",
            "com.google.android.apps.googlevoice", "us.zoom.videomeetings", "com.zhiliaoapp.musically", "im.vector.app", "com.google.android.contacts",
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
