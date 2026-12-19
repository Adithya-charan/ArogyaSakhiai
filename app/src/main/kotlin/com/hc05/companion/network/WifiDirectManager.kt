package com.hc05.companion.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The states shown in the Offline Healthcare Network screen. Mapped 1:1 to localized labels. */
enum class NetState { UNSUPPORTED, IDLE, SEARCHING, DEVICE_FOUND, AWAITING_APPROVAL, CONNECTING, CONNECTED, AUTHENTICATED, TRANSFERRING, VERIFYING, RECEIVED, FAILED, DISCONNECTED }

data class Peer(val name: String, val address: String, val statusCode: Int)

/** Thin wrapper over the native WifiP2pManager lifecycle: init -> discoverPeers -> requestPeers -> connect -> requestConnectionInfo. */
class WifiDirectManager(private val context: Context) {
    private val pm = context.packageManager
    val supported: Boolean = pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
    private val manager: WifiP2pManager? = if (supported) context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager else null
    private var channel: WifiP2pManager.Channel? = null
    private var registered = false

    val state = MutableStateFlow(if (supported && manager != null) NetState.IDLE else NetState.UNSUPPORTED)
    val peers = MutableStateFlow<List<Peer>>(emptyList())
    val groupInfo = MutableStateFlow<WifiP2pInfo?>(null)
    val lastError = MutableStateFlow<String?>(null)
    val stateFlow: StateFlow<NetState> get() = state
    var discoveryStartedAt = 0L; private set
    var firstPeerAfterMs: Long? = null; private set
    var connectStartedAt = 0L; private set
    var connectedAfterMs: Long? = null; private set

    fun missingPermissions(): List<String> {
        val need = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.NEARBY_WIFI_DEVICES) else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        return need.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
    }

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(c: Context, i: Intent) {
            val m = manager ?: return; val ch = channel ?: return
            when (i.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION ->
                    if (i.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1) != WifiP2pManager.WIFI_P2P_STATE_ENABLED) { lastError.value = "Wi-Fi is off. Turn Wi-Fi on."; state.value = NetState.FAILED }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> if (missingPermissions().isEmpty()) m.requestPeers(ch) { list ->
                    peers.value = list.deviceList.map { Peer(it.deviceName.orEmpty(), it.deviceAddress, it.status) }
                    if (peers.value.isNotEmpty() && state.value == NetState.SEARCHING) { firstPeerAfterMs = System.currentTimeMillis() - discoveryStartedAt; state.value = NetState.DEVICE_FOUND }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> m.requestConnectionInfo(ch) { info ->
                    if (info.groupFormed) {
                        groupInfo.value = info
                        if (connectStartedAt > 0 && connectedAfterMs == null) connectedAfterMs = System.currentTimeMillis() - connectStartedAt
                        state.value = NetState.CONNECTED
                    } else { groupInfo.value = null; if (state.value == NetState.CONNECTED || state.value == NetState.AUTHENTICATED) state.value = NetState.DISCONNECTED }
                }
            }
        }
    }

    fun start() {
        val m = manager ?: return
        if (channel == null) channel = m.initialize(context, context.mainLooper, null)
        if (!registered) {
            val f = IntentFilter().apply {
                addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION); addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            }
            ContextCompat.registerReceiver(context, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED); registered = true
        }
    }

    @SuppressLint("MissingPermission")
    fun discover() {
        val m = manager ?: return; val ch = channel ?: return
        if (missingPermissions().isNotEmpty()) { lastError.value = "Permission needed"; state.value = NetState.FAILED; return }
        discoveryStartedAt = System.currentTimeMillis(); firstPeerAfterMs = null; state.value = NetState.SEARCHING
        m.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {}
            override fun onFailure(reason: Int) { lastError.value = reasonText(reason); state.value = NetState.FAILED }
        })
    }

    /** Never assume the peer runs this app: the identity handshake in [SocketTransport] decides that. */
    @SuppressLint("MissingPermission")
    fun connect(address: String, receiverPreferred: Boolean = false) {
        val m = manager ?: return; val ch = channel ?: return
        if (missingPermissions().isNotEmpty()) { lastError.value = "Permission needed"; state.value = NetState.FAILED; return }
        connectStartedAt = System.currentTimeMillis(); connectedAfterMs = null
        state.value = NetState.AWAITING_APPROVAL
        // the receiver asks to be group owner (it listens); the sender prefers to be the client
        m.connect(ch, WifiP2pConfig().apply { deviceAddress = address; groupOwnerIntent = if (receiverPreferred) 15 else 0 }, object : WifiP2pManager.ActionListener {
            override fun onSuccess() { state.value = NetState.CONNECTING }
            override fun onFailure(reason: Int) { lastError.value = reasonText(reason); state.value = NetState.FAILED }
        })
    }

    fun disconnect() { val m = manager ?: return; val ch = channel ?: return
        m.removeGroup(ch, object : WifiP2pManager.ActionListener { override fun onSuccess() { state.value = NetState.DISCONNECTED }; override fun onFailure(reason: Int) { lastError.value = reasonText(reason) } }) }

    /** Capability summary for the diagnostic card and the test record. */
    fun capabilities(): String = "manufacturer=${Build.MANUFACTURER} model=${Build.MODEL} android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT} wifiDirect=$supported"

    fun stop() { if (registered) { runCatching { context.unregisterReceiver(receiver) }; registered = false }; runCatching { manager?.stopPeerDiscovery(channel ?: return, null) } }

    private fun reasonText(r: Int) = when (r) {
        WifiP2pManager.P2P_UNSUPPORTED -> "This phone does not support Wi-Fi Direct."
        WifiP2pManager.BUSY -> "Wi-Fi Direct is busy. Try again."
        else -> "Wi-Fi Direct error ($r). Try again."
    }
}
