package com.hc05.companion

import android.os.Bundle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.core.database.HcDatabase
import com.hc05.companion.core.p2p.*
import com.hc05.companion.network.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.net.SocketTimeoutException

/**
 * Phone half of a check over a real network: this phone is the ASHA and listens, a computer on the same Wi-Fi is the ANM.
 * Skipped in a normal run. tools/lan_peer_check.sh starts both halves. Uses an in-memory database and its own key.
 */
@RunWith(AndroidJUnit4::class)
class LanPeerServerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ctx = instrumentation.targetContext
    private fun say(line: String) = instrumentation.sendStatus(0, Bundle().apply { putString("stream", "LAN $line\n") })

    @Test fun referralRepliesDropsAndRefusalsOverWifi() {
        val args = InstrumentationRegistry.getArguments()
        val peerHex = args.getString("peerPub")
        assumeTrue("run through tools/lan_peer_check.sh", peerHex != null)
        val port = args.getString("port")?.toInt() ?: 8991
        val peerKey = peerHex!!.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        val vault = KeystoreVault("hc_lan_peer_check")
        val me = IdentityStore(vault, MemoryBlobStore()).create("D-PHONE1", "ASHA-LAN", Role.ASHA)
        val db = Room.inMemoryDatabaseBuilder(ctx, HcDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.networkDao(); val store = RoomQueueStore(dao); val trust = RoomTrustStore(dao)
        val queue = TransferQueue(store, maxAttempts = 5, baseBackoffMs = 1)
        val repo = ReferralRepository(db, me, queue, trust)
        trust.save(TrustedDevice("D-PC0001", "ANM-LAN", Role.ANM, peerKey, true))
        val ready = File(ctx.filesDir, "lan_peer.txt")
        try {
            ServerSocket(port).use { server ->
                server.soTimeout = 240_000
                fun sync() = server.accept().use { s ->
                    SocketTransport.syncServe(s, me, trust, store, queue, { System.currentTimeMillis() }, { "ACK-" + System.nanoTime() }, {}, { e, p -> repo.persistIncoming(e, p) })
                }
                fun status(id: String): String { repo.refresh(); return dao.referral(id)!!.status }
                fun refused(what: String) {
                    val outcome = runCatching { sync() }
                    assertTrue("$what was not refused: $outcome", outcome.isFailure && outcome.exceptionOrNull() !is SocketTimeoutException)
                    say("$what was refused at the handshake (${outcome.exceptionOrNull()?.javaClass?.simpleName})")
                }

                val first = repo.create("SYN-LAN1", "synthetic urgent referral", "ESC-6.4", true, trust.find("D-PC0001")!!)
                ready.writeText(Crypto.hex(me.publicBytes))
                say("listening on port $port")

                sync(); assertEquals("DELIVERED", status(first)); say("1 encrypted referral delivered and confirmed")
                sync(); assertEquals("ACKNOWLEDGED", status(first)); say("2 the ANM's 'seen' reply arrived")
                sync(); assertEquals("ACKNOWLEDGED", status(first))
                assertEquals(1, dao.recentAudit(100).count { it.action == "REFERRAL_ACKNOWLEDGED_REPLY" }); say("3 the same reply sent twice was saved once")
                sync(); assertEquals("REVIEWED", status(first)); say("4 the ANM's 'reviewed' reply arrived")

                val second = repo.create("SYN-LAN2", "synthetic routine referral", null, false, trust.find("D-PC0001")!!)
                assertTrue("a dropped connection must fail the sync", runCatching { sync() }.isFailure)
                assertEquals("PENDING", dao.message("MSG-$second")!!.status)
                assertNotEquals("DELIVERED", status(second)); say("5 connection dropped before the confirmation: the referral is still waiting here")
                sync(); assertEquals("DELIVERED", status(second)); say("6 reconnected: the waiting referral was delivered")

                refused("7 an unknown device")
                trust.revoke("D-PC0001")
                refused("8 a revoked device")
            }
        } finally {
            ready.delete(); db.close(); vault.deleteKey()
        }
    }
}
