package com.groovio.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One process-wide observer; no activity references.
 *
 * State comes from the capabilities Android hands to the default-network callback, not
 * from re-querying `activeNetwork` inside the callback. That query can briefly return
 * null or stale capabilities while the phone switches between Wi-Fi, mobile data or a
 * VPN, and the old code then stayed "offline" until the next network change.
 * [recheck] (called when Groovio comes to the foreground) is a second safety net.
 */
class Connectivity(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    private val mutable = MutableStateFlow(false)
    private val wifiMutable = MutableStateFlow(false)
    val online = mutable.asStateFlow()
    /** Unmetered Wi-Fi/Ethernet (or a VPN over one), for HD artwork and video. */
    val wifiConnected = wifiMutable.asStateFlow()

    @Volatile private var defaultNetwork: Network? = null

    private fun apply(caps: NetworkCapabilities?) {
        val state = ConnectivityState.from(caps?.let(ConnectivityState.Caps::of))
        mutable.value = state.online
        wifiMutable.value = state.unmetered
    }

    /** Re-reads the current default network; safe to call from any thread. */
    fun recheck() {
        val network = manager.activeNetwork
        defaultNetwork = network
        apply(network?.let { manager.getNetworkCapabilities(it) })
    }

    init {
        recheck()
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            // On API 26+ onAvailable is always followed by onCapabilitiesChanged with real caps.
            override fun onAvailable(network: Network) { defaultNetwork = network }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                defaultNetwork = network
                apply(caps)
            }
            override fun onLost(network: Network) {
                // Only the current default network going away means offline.
                if (defaultNetwork == null || defaultNetwork == network) {
                    defaultNetwork = null
                    apply(null)
                }
            }
        })
    }
}

/** Pure decision, unit-tested without Android. */
data class ConnectivityState(val online: Boolean, val unmetered: Boolean) {
    data class Caps(val internet: Boolean, val notMetered: Boolean, val wifiOrEthernet: Boolean, val vpn: Boolean) {
        companion object {
            fun of(c: NetworkCapabilities) = Caps(
                internet = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                notMetered = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                wifiOrEthernet = c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
                vpn = c.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
            )
        }
    }

    companion object {
        fun from(caps: Caps?): ConnectivityState {
            if (caps == null || !caps.internet) return ConnectivityState(online = false, unmetered = false)
            // Mobile data and VPNs over mobile data are metered, so they don't count as Wi-Fi.
            return ConnectivityState(online = true, unmetered = caps.notMetered && (caps.wifiOrEthernet || caps.vpn))
        }
    }
}
