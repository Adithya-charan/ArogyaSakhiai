package com.hc05.companion.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Local-network discovery with Android NSD (mDNS/DNS-SD). Works on any normal Wi-Fi or phone hotspot that lets multicast through;
 * some routers/hotspots isolate clients, so the screen also offers the manual address fallback. The service name carries only the
 * random device id, never a worker or patient name.
 */
class LanDiscovery(private val context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var reg: NsdManager.RegistrationListener? = null
    private var disc: NsdManager.DiscoveryListener? = null
    private var lock: WifiManager.MulticastLock? = null
    @Volatile private var resolving = false

    private fun lock() { if (lock == null) lock = wifi.createMulticastLock("hc-mdns").apply { setReferenceCounted(false); acquire() } }
    private fun unlock() { runCatching { lock?.release() }; lock = null }

    fun register(serviceName: String, port: Int, status: (String) -> Unit) {
        lock()
        val info = NsdServiceInfo().apply { this.serviceName = serviceName; serviceType = TYPE; setPort(port) }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) = status("announced as ${i.serviceName}")
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) = status("announce failed (code $code); use the address shown")
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }
        reg = l; runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { status("announce failed: ${it.message}") }
    }

    fun discover(onFound: (name: String, host: String, port: Int) -> Unit, status: (String) -> Unit) {
        lock()
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) = status("searching the local network")
            override fun onServiceFound(i: NsdServiceInfo) { if (i.serviceType.startsWith("_hcmitra._tcp")) resolve(i, onFound, status) }
            override fun onServiceLost(i: NsdServiceInfo) = status("${i.serviceName} left the network")
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, code: Int) = status("search failed (code $code); enter the address manually")
            override fun onStopDiscoveryFailed(t: String, code: Int) {}
        }
        disc = l; runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { status("search failed: ${it.message}") }
    }

    @Suppress("DEPRECATION")
    private fun resolve(i: NsdServiceInfo, onFound: (String, String, Int) -> Unit, status: (String) -> Unit, attempt: Int = 0) {
        if (resolving && attempt < 5) { Thread { Thread.sleep(400); resolve(i, onFound, status, attempt + 1) }.start(); return }
        resolving = true
        runCatching { nsd.resolveService(i, object : NsdManager.ResolveListener {
            override fun onResolveFailed(s: NsdServiceInfo, code: Int) { resolving = false; status("could not resolve ${s.serviceName} (code $code)") }
            override fun onServiceResolved(s: NsdServiceInfo) { resolving = false; s.host?.hostAddress?.let { onFound(s.serviceName, it, s.port) } }
        }) }.onFailure { resolving = false; status("resolve failed: ${it.message}") }
    }

    fun stop() {
        reg?.let { r -> runCatching { nsd.unregisterService(r) } }; reg = null
        disc?.let { d -> runCatching { nsd.stopServiceDiscovery(d) } }; disc = null
        unlock()
    }

    companion object {
        const val TYPE = "_hcmitra._tcp."
        /** This phone's private IPv4 addresses (hotspot host: usually 192.168.x.1 / 10.x on the hotspot interface). Never uses the internet. */
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .flatMap { n -> n.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { "${it.hostAddress} (${n.name})" } }
        }.getOrDefault(emptyList())
    }
}
