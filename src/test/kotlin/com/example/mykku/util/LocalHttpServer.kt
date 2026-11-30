package com.example.mykku.util

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class LocalHttpServer : AutoCloseable {

    data class Reply(val status: Int, val body: String = "", val headers: Map<String, String> = emptyMap())

    data class Received(val method: String, val path: String, val authorization: String?)

    private val server: HttpServer = HttpServer.create(InetSocketAddress(LOOPBACK, 0), 0)
    private val replies = ConcurrentHashMap<String, Reply>()
    private val receivedRequests = CopyOnWriteArrayList<Received>()

    val port: Int
        get() = server.address.port

    val received: List<Received>
        get() = receivedRequests.toList()

    init {
        server.createContext("/") { exchange -> exchange.use { respond(it) } }
        server.start()
    }

    fun reply(path: String, reply: Reply) {
        replies[path] = reply
    }

    fun url(path: String): String = "http://${LOOPBACK.hostAddress}:$port$path"

    private fun respond(exchange: HttpExchange) {
        val path = exchange.requestURI.rawPath
        receivedRequests.add(Received(exchange.requestMethod, path, exchange.requestHeaders.getFirst("Authorization")))
        val reply = replies[path] ?: Reply(NOT_FOUND)
        reply.headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
        val body = reply.body.toByteArray(UTF_8)
        exchange.sendResponseHeaders(reply.status, if (body.isEmpty()) NO_BODY else body.size.toLong())
        exchange.responseBody.write(body)
    }

    override fun close() {
        server.stop(0)
    }

    companion object {
        val LOOPBACK: InetAddress = InetAddress.getByName("127.0.0.1")
        private const val NOT_FOUND = 404
        private const val NO_BODY = -1L
    }
}
