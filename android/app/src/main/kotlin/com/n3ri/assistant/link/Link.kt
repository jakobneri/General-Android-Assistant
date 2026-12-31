package com.n3ri.assistant.link

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.n3ri.assistant.BuildConfig
import com.n3ri.assistant.R
import com.n3ri.assistant.tools.PhoneTools
import java.io.File
import java.util.concurrent.Executors

enum class LinkState { OFF, CONNECTING, CONNECTED, SLEEPING, FAILED }

/**
 * Keeps the phone reachable while its screen is on or while it charges. With a dark screen the connection
 * ends after a short time, so that it costs no battery. Main thread only, except where noted.
 */
@SuppressLint("StaticFieldLeak") // application context
class Link private constructor(private val context: Context) {
    val settings = LinkSettings.of(context)
    val log = CallLog(File(context.filesDir, "calls.jsonl"))
    var state by mutableStateOf(LinkState.OFF)
        private set
    var problem by mutableStateOf("")
        private set

    /** Before this time an AI client can start a sign-in, 0 if it cannot. */
    var signInUntil by mutableLongStateOf(0L)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val workers = Executors.newCachedThreadPool()
    private val access: Access = Access(settings.key, settings, isOpen = { System.currentTimeMillis() < signInUntil }) { signIn ->
        val question = Question(
            signIn.id,
            context.getString(R.string.sign_in_title, signIn.name, signIn.code),
            context.getString(R.string.sign_in_text, signIn.host),
        ) { yes -> decide(signIn.id, yes) }
        Questions.ask(context, question, Access.SIGN_IN_MS)
    }
    val tools = PhoneTools(context, settings, log)
    private var socket: RelaySocket? = null
    private var tries = 0
    private val connectAgain = Runnable { follow() }
    private val endSignIn = Runnable { signInUntil = 0 }
    private val sleep = Runnable { disconnect(LinkState.SLEEPING) }

    init {
        val changes = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                tries = 0
                follow()
            }
        }
        context.registerReceiver(
            changes,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            },
        )
        followNetwork()
    }

    /** A connection does not survive the change between Wi-Fi and mobile data. */
    private fun followNetwork() {
        var last: Network? = null
        context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (last != null && last != network) restart()
                    last = network
                }
            },
            main,
        )
    }

    /** Compares the wanted state with the connection. Safe to call at any time. */
    fun follow() {
        main.removeCallbacks(connectAgain)
        main.removeCallbacks(sleep)
        when {
            !settings.on || settings.host.isEmpty() -> disconnect(LinkState.OFF)
            isAwake() -> connect()
            socket != null -> main.postDelayed(sleep, SLEEP_MS)
            else -> state = LinkState.SLEEPING
        }
    }

    /** For a new address or a new network. */
    fun restart() {
        disconnect(LinkState.OFF)
        tries = 0
        follow()
    }

    fun remove(grant: Grant) = access.remove(grant.id)

    fun allowSignIn() {
        signInUntil = System.currentTimeMillis() + Access.SIGN_IN_MS
        main.removeCallbacks(endSignIn)
        main.postDelayed(endSignIn, Access.SIGN_IN_MS)
    }

    private fun decide(id: String, yes: Boolean) {
        access.decide(id, yes)
        if (yes) signInUntil = 0
    }

    private fun connect() {
        if (socket != null) return
        state = LinkState.CONNECTING
        val base = settings.base
        val server = PhoneServer(base, BuildConfig.VERSION_NAME, access, tools)
        var mine: RelaySocket? = null
        mine = RelaySocket(
            base, settings.secret, workers, server::handle,
            onOpen = { main.post { if (socket === mine) connected() } },
            onEnd = { reason -> main.post { if (socket === mine) ended(reason) } },
        )
        socket = mine
    }

    private fun connected() {
        tries = 0
        state = LinkState.CONNECTED
    }

    private fun ended(reason: String) {
        socket = null
        problem = reason
        state = LinkState.FAILED
        val wait = (1_000L shl tries.coerceAtMost(6)).coerceAtMost(MAX_WAIT_MS)
        tries++
        main.postDelayed(connectAgain, wait)
    }

    private fun disconnect(next: LinkState) {
        val old = socket
        socket = null
        old?.close()
        state = next
    }

    private fun isAwake() = context.getSystemService(PowerManager::class.java).isInteractive ||
        context.getSystemService(BatteryManager::class.java).isCharging

    companion object {
        private const val SLEEP_MS = 2 * 60_000L
        private const val MAX_WAIT_MS = 60_000L
        private var instance: Link? = null

        fun of(context: Context): Link = instance ?: Link(context.applicationContext).also { instance = it }
    }
}
