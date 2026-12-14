package com.example.mykku.config

import com.example.mykku.common.redis.LimitRedisClient
import org.redisson.Redisson
import org.redisson.api.RedissonClient
import org.redisson.config.Config
import org.redisson.config.SingleServerConfig
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class LimitRedisConfig {

    @Bean(destroyMethod = "shutdown")
    fun limitRedisClient(redissonClient: RedissonClient): LimitRedisClient =
        LimitRedisClient(Redisson.create(config(redissonClient.config.useSingleServer())))

    internal fun config(shared: SingleServerConfig): Config = Config().apply {
        threads = THREADS
        nettyThreads = NETTY_THREADS
        isLazyInitialization = true
        useSingleServer()
            .setAddress(shared.address)
            .setDatabase(shared.database)
            .setUsername(shared.username)
            .setPassword(shared.password)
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
