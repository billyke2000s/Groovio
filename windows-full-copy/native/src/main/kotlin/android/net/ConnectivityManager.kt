package android.net

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class Network internal constructor()
class NetworkCapabilities internal constructor(private val internet: Boolean, private val unrestricted: Boolean) {
    fun hasCapability(capability: Int) = when(capability) {
        NET_CAPABILITY_INTERNET -> internet
        NET_CAPABILITY_NOT_METERED -> unrestricted
        else -> false
    }
    fun hasTransport(transport: Int) = transport == TRANSPORT_ETHERNET && unrestricted
    companion object {
        const val NET_CAPABILITY_INTERNET = 12
        const val NET_CAPABILITY_NOT_METERED = 11
        const val TRANSPORT_WIFI = 1
        const val TRANSPORT_ETHERNET = 3
        const val TRANSPORT_VPN = 4
    }
}

/** Connects the original Connectivity observer to Windows' real internet connection profile. */
class ConnectivityManager internal constructor(
    private val probe: () -> Pair<Boolean,Boolean> = ::windowsProfile,
    autoPoll: Boolean = true,
) : AutoCloseable {
    private val network = Network()
    @Volatile private var snapshot = false to false
    private val callbacks = CopyOnWriteArrayList<NetworkCallback>()
    private val executor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "groovio-network-profile").apply { isDaemon = true }
    }
    init { if (autoPoll) executor.scheduleWithFixedDelay({ runCatching { poll() } },0,20,TimeUnit.SECONDS) }
    val activeNetwork: Network? get() = network.takeIf { snapshot.first }
    fun getNetworkCapabilities(candidate: Network): NetworkCapabilities? =
        if (candidate === network && snapshot.first) NetworkCapabilities(true,snapshot.second) else null
    fun registerDefaultNetworkCallback(callback: NetworkCallback) {
        callbacks.add(callback)
        getNetworkCapabilities(network)?.let { callback.onAvailable(network); callback.onCapabilitiesChanged(network,it) }
    }
    @Synchronized internal fun poll() {
        val old = snapshot
        val next = probe()
        snapshot = next
        if (old == next) return
        callbacks.forEach { cb ->
            if (next.first) {
                if (!old.first) cb.onAvailable(network)
                cb.onCapabilitiesChanged(network,NetworkCapabilities(true,next.second))
            } else if (old.first) cb.onLost(network)
        }
    }
    override fun close() { executor.shutdownNow(); callbacks.clear() }
    open class NetworkCallback {
        open fun onAvailable(network: Network) {}
        open fun onCapabilitiesChanged(network: Network,caps: NetworkCapabilities) {}
        open fun onLost(network: Network) {}
    }
}

private fun windowsProfile(): Pair<Boolean,Boolean> = runCatching {
    if (!System.getProperty("os.name").startsWith("Windows",true)) return false to false
    val script = "[void][Windows.Networking.Connectivity.NetworkInformation,Windows.Networking.Connectivity,ContentType=WindowsRuntime]; " +
        "\$p=[Windows.Networking.Connectivity.NetworkInformation]::GetInternetConnectionProfile(); " +
        "if(\$p -and \$p.GetNetworkConnectivityLevel() -eq 'InternetAccess') { if(\$p.GetConnectionCost().NetworkCostType -eq 'Unrestricted') { 'online-unmetered' } else { 'online-metered' } }"
    val process=ProcessBuilder("powershell.exe","-NoLogo","-NoProfile","-NonInteractive","-Command",script).redirectErrorStream(true).start()
    if (!process.waitFor(5,TimeUnit.SECONDS)) { process.destroyForcibly(); return false to false }
    if (process.exitValue()!=0) return false to false
    when(process.inputStream.bufferedReader().use { it.readText().trim() }) {
        "online-unmetered" -> true to true
        "online-metered" -> true to false
        else -> false to false
    }
}.getOrDefault(false to false)
