package com.example.mykku.util

import org.redisson.Redisson
import org.redisson.api.RedissonClient
import org.redisson.config.Config
import java.net.InetAddress
import java.net.ServerSocket
import java.time.Duration
import java.util.concurrent.TimeUnit

object UnavailableRedis {

    private const val LOOPBACK = "127.0.0.1"
    private const val CONNECT_TIMEOUT_MILLIS = 300
    private const val SHUTDOWN_TIMEOUT_MILLIS = 1_000L

    fun closedPortAddress(): String =
        ServerSocket(0, 1, InetAddress.getByName(LOOPBACK)).use { "redis://$LOOPBACK:${it.localPort}" }

    fun client(address: String, commandTimeout: Duration): RedissonClient = Redisson.create(
        Config().apply {
            useSingleServer()
                .setAddress(address)
                .setTimeout(commandTimeout.toMillis().toInt())
                .setConnectTimeout(CONNECT_TIMEOUT_MILLIS)
                .setRetryAttempts(0)
                .setConnectionMinimumIdleSize(0)
                .setSubscriptionConnectionMinimumIdleSize(0)
        }
    )

    fun shutdown(redisson: RedissonClient) {
        redisson.shutdown(0, SHUTDOWN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
    }
}
