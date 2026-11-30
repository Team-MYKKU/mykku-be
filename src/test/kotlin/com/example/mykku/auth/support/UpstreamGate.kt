package com.example.mykku.auth.support

import org.springframework.test.web.client.ResponseCreator
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class UpstreamGate {

    private val arrived = CountDownLatch(1)
    private val released = CountDownLatch(1)

    fun hold(response: ResponseCreator): ResponseCreator = ResponseCreator { request ->
        arrived.countDown()
        released.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        response.createResponse(request)
    }

    fun awaitArrival() {
        check(arrived.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "제공자 요청이 ${TIMEOUT_SECONDS}초 안에 오지 않았습니다" }
    }

    fun release() {
        released.countDown()
    }

    private companion object {
        const val TIMEOUT_SECONDS = 20L
    }
}
