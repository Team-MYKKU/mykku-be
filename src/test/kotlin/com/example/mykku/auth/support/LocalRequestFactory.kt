package com.example.mykku.auth.support

import com.example.mykku.util.LocalHttpServer
import org.springframework.http.HttpMethod
import org.springframework.http.client.ClientHttpRequest
import org.springframework.http.client.ClientHttpRequestFactory
import java.net.URI

class LocalRequestFactory(
    private val delegate: ClientHttpRequestFactory,
    private val port: Int
) : ClientHttpRequestFactory {

    override fun createRequest(uri: URI, httpMethod: HttpMethod): ClientHttpRequest =
        delegate.createRequest(local(uri), httpMethod)

    private fun local(uri: URI): URI {
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return URI.create("http://${LocalHttpServer.LOOPBACK.hostAddress}:$port${uri.rawPath}$query")
    }
}
