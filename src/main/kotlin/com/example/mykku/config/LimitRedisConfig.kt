package com.example.mykku.config

import com.example.mykku.common.redis.LimitRedisClient
import org.redisson.Redisson
import org.redisson.config.Config
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class LimitRedisConfig(
    @Value("\${spring.data.redis.host}")
    private val host: String,

    @Value("\${spring.data.redis.port}")
    private val port: String,

    @Value("\${spring.data.redis.ssl.enabled}")
    private val ssl: Boolean,

    @Value("\${spring.data.redis.database:0}")
    private val database: Int
) {

    @Bean(destroyMethod = "shutdown")
    fun limitRedisClient(): LimitRedisClient = LimitRedisClient(Redisson.create(config()))

    private fun config(): Config = Config().apply {
        threads = THREADS
        nettyThreads = NETTY_THREADS
        useSingleServer()
            .setAddress("${if (ssl) "rediss" else "redis"}://$host:$port")
            .setDatabase(database)
            .setTimeout(COMMAND_TIMEOUT_MILLIS)
            .setConnectTimeout(CONNECT_TIMEOUT_MILLIS)
            .setRetryAttempts(0)
            .setConnectionMinimumIdleSize(MINIMUM_IDLE_CONNECTIONS)
            .setConnectionPoolSize(MAXIMUM_CONNECTIONS)
            .setSubscriptionConnectionMinimumIdleSize(0)
            .setSubscriptionConnectionPoolSize(1)
    }

    private companion object {
        const val COMMAND_TIMEOUT_MILLIS = 300
        const val CONNECT_TIMEOUT_MILLIS = 300
        const val MINIMUM_IDLE_CONNECTIONS = 1
        const val MAXIMUM_CONNECTIONS = 8
        const val THREADS = 2
        const val NETTY_THREADS = 4
    }
}
