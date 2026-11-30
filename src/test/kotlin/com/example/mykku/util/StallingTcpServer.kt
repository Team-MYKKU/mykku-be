package com.example.mykku.util

import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets.US_ASCII
import java.util.concurrent.CopyOnWriteArrayList

class StallingTcpServer(private val responseHead: String = "") : AutoCloseable {

    private val serverSocket = ServerSocket(0, BACKLOG, LocalHttpServer.LOOPBACK)
    private val accepted = CopyOnWriteArrayList<Socket>()
    private val acceptor = Thread(::acceptUntilClosed, "stalling-tcp-server").apply {
        isDaemon = true
        start()
    }

    val port: Int
        get() = serverSocket.localPort

    val acceptedConnections: Int
        get() = accepted.size

    private fun acceptUntilClosed() {
        while (!serverSocket.isClosed) {
            runCatching { stall(serverSocket.accept()) }
        }
    }

    private fun stall(socket: Socket) {
        accepted.add(socket)
        if (responseHead.isEmpty()) return
        skipRequestHead(socket)
        socket.getOutputStream().apply { write(responseHead.toByteArray(US_ASCII)) }.flush()
    }

    private fun skipRequestHead(socket: Socket) {
        val input = socket.getInputStream()
        var matched = 0
        while (matched < HEAD_END.size) {
            val next = input.read()
            if (next < 0) return
            matched = if (next.toByte() == HEAD_END[matched]) matched + 1 else if (next == CR) 1 else 0
        }
    }

    override fun close() {
        serverSocket.close()
        accepted.forEach { runCatching { it.close() } }
        acceptor.join(JOIN_MILLIS)
    }

    private companion object {
        const val BACKLOG = 50
        const val JOIN_MILLIS = 1_000L
        const val CR = '\r'.code
        val HEAD_END = "\r\n\r\n".toByteArray(US_ASCII)
    }
}
