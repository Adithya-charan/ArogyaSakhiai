package com.hc05.companion.core.p2p

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

data class DiagResult(val ok: Boolean, val detail: String, val millis: Long)

/**
 * Raw TCP connectivity proof, usable BEFORE pairing. It carries only the fixed harmless CONNECTION_TEST message,
 * rejects anything else, and answers with the same message id. It transfers no patient data and grants no trust.
 */
object DiagnosticChannel {
    const val PORT = 8989
    private const val TIMEOUT = 10_000

    /** Group owner side: wait for one test message and acknowledge it. */
    fun serveOnce(port: Int = PORT, waitMs: Int = 60_000): DiagResult {
        val t0 = System.nanoTime()
        return try {
            ServerSocket(port).use { srv -> srv.soTimeout = waitMs; srv.accept().use { s -> s.soTimeout = TIMEOUT
                val msg = DataInputStream(s.getInputStream()).let { i -> val n = i.readInt(); if (n !in 1..300) return DiagResult(false, "refused: bad length", 0); String(ByteArray(n).also { i.readFully(it) }, Charsets.UTF_8) }
                if (!ConnectionTest.isValid(msg)) return DiagResult(false, "refused: not a CONNECTION_TEST message", 0)
                val reply = "{\"type\":\"CONNECTION_TEST_ACK\",\"message_id\":\"${ConnectionTest.messageId(msg)}\"}".toByteArray()
                DataOutputStream(s.getOutputStream()).run { writeInt(reply.size); write(reply); flush() }
                DiagResult(true, "received ${ConnectionTest.messageId(msg)} from ${s.inetAddress.hostAddress}", (System.nanoTime() - t0) / 1_000_000) } }
        } catch (e: Exception) { DiagResult(false, "${e.javaClass.simpleName}: ${e.message}", (System.nanoTime() - t0) / 1_000_000) }
    }

    /** Client side: send the test message to the group owner and time the round trip. */
    fun send(owner: InetAddress, port: Int = PORT, message: String = ConnectionTest.JSON): DiagResult {
        val t0 = System.nanoTime()
        return try {
            Socket().use { s -> s.connect(InetSocketAddress(owner, port), TIMEOUT); s.soTimeout = TIMEOUT
                val b = message.toByteArray(); DataOutputStream(s.getOutputStream()).run { writeInt(b.size); write(b); flush() }
                val i = DataInputStream(s.getInputStream()); val n = i.readInt(); if (n !in 1..300) return DiagResult(false, "bad reply length", 0)
                val reply = String(ByteArray(n).also { i.readFully(it) })
                val ok = reply.contains("CONNECTION_TEST_ACK") && ConnectionTest.messageId(reply) == ConnectionTest.messageId(message)
                DiagResult(ok, if (ok) "acknowledged by ${owner.hostAddress}" else "unexpected reply", (System.nanoTime() - t0) / 1_000_000) }
        } catch (e: Exception) { DiagResult(false, "${e.javaClass.simpleName}: ${e.message}", (System.nanoTime() - t0) / 1_000_000) }
    }
}
