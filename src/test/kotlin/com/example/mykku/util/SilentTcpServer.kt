package com.example.mykku.util

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

class SilentTcpServer : AutoCloseable {

    private val server = ServerSocket(0, BACKLOG, InetAddress.getByName(LOOPBACK))

    private val accepted = CopyOnWriteArrayList<Socket>()

    private val acceptor = Thread { acceptUntilClosed() }.apply {
        isDaemon = true
        start()
    }

    val redisAddress: String
        get() = "redis://$LOOPBACK:${server.localPort}"

    val acceptedConnections: Int
        get() = accepted.size

    override fun close() {
        server.close()
        accepted.forEach { runCatching { it.close() } }
        acceptor.join(JOIN_MILLIS)
    }

    private fun acceptUntilClosed() {
        while (!server.isClosed) {
            runCatching { accepted.add(server.accept()) }
        }
    }

    private companion object {
        const val LOOPBACK = "127.0.0.1"
        const val BACKLOG = 50
        const val JOIN_MILLIS = 2_000L
    }
}
