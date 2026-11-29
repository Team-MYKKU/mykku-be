package com.example.mykku.util

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

class FullBacklogListener : AutoCloseable {

    private val serverSocket = ServerSocket(0, BACKLOG, LocalHttpServer.LOOPBACK)
    private val fillers = mutableListOf<Socket>()

    val port: Int
        get() = serverSocket.localPort

    init {
        fillAcceptQueue()
    }

    private fun fillAcceptQueue() {
        repeat(MAX_FILLERS) {
            if (!connectFiller()) return
        }
        close()
        throw IllegalStateException("accept 큐가 차지 않아 연결 타임아웃을 만들 수 없습니다")
    }

    private fun connectFiller(): Boolean {
        val socket = Socket()
        return try {
            socket.connect(InetSocketAddress(LocalHttpServer.LOOPBACK, port), PROBE_TIMEOUT_MILLIS)
            fillers.add(socket)
            true
        } catch (exception: SocketTimeoutException) {
            socket.close()
            false
        }
    }

    override fun close() {
        fillers.forEach { runCatching { it.close() } }
        serverSocket.close()
    }

    private companion object {
        const val BACKLOG = 1
        const val MAX_FILLERS = 16
        const val PROBE_TIMEOUT_MILLIS = 200
    }
}
