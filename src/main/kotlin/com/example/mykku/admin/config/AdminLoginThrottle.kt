package com.example.mykku.admin.config

import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.common.redis.RedisCallBudget
import jakarta.servlet.http.HttpServletRequest
import org.redisson.api.RScript
import org.redisson.api.RedissonClient
import org.redisson.client.codec.StringCodec
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration

@Component
class AdminLoginThrottle(
    private val limitRedisClient: LimitRedisClient,
    private val properties: AdminSecurityProperties,
    clock: Clock
) {

    private val log = LoggerFactory.getLogger(AdminLoginThrottle::class.java)
    private val lanes = AdminLoginLanes(clock)

    internal var sleeper: (Duration) -> Unit = { Thread.sleep(it.toMillis()) }

    init {
        val settings = properties.loginThrottle
        log.info(
            SETTINGS_LOG, settings.enabled, settings.failureLimit, settings.failureWindow, settings.interval,
            settings.maxWaitingPerIp, settings.maxWaitingTotal, properties.crossOriginGuard.enabled,
            properties.allowedOrigin.isNotBlank()
        )
    }

    fun attempt(request: HttpServletRequest, compare: () -> Boolean): Boolean {
        val settings = properties.loginThrottle
        val ip = ClientIpKey.of(request.remoteAddr)
        if (!settings.enabled || ip == null) {
            return compare()
        }
        val budget = RedisCallBudget.of(settings.redisBudget)
        val failures = failuresOf(ip, budget) ?: return compare()
        if (failures < settings.failureLimit) {
            return record(ip, compare(), budget, Duration.ZERO)
        }
        return throttled(ip, settings, compare, budget)
    }

    private fun throttled(
        ip: String,
        settings: AdminSecurityProperties.LoginThrottle,
        compare: () -> Boolean,
        budget: RedisCallBudget
    ): Boolean {
        val ticket = lanes.reserve(ip, settings)
        if (ticket == null) {
            log.warn(OVER_CAPACITY_LOG, ip, lanes.waitingTotal())
            return false
        }
        try {
            if (!waitFor(ticket.wait)) return false
            return record(ip, compare(), budget, ticket.wait)
        } finally {
            lanes.release(ticket)
        }
    }

    private fun waitFor(wait: Duration): Boolean {
        if (wait.isZero) return true
        return try {
            sleeper(wait)
            true
        } catch (exception: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    private fun record(ip: String, succeeded: Boolean, budget: RedisCallBudget, waited: Duration): Boolean {
        if (succeeded) {
            log.info(SUCCESS_LOG, ip, waited.toMillis())
            limitRedisClient.await(budget, "admin-login-reset", ip) { it.keys.deleteAsync(keyOf(ip)) }
            return true
        }
        val failures = limitRedisClient.await(budget, "admin-login-failure", ip) { incrementFailures(it, ip) }
        log.warn(FAILURE_LOG, ip, failures, waited.toMillis())
        return false
    }

    private fun failuresOf(ip: String, budget: RedisCallBudget): Long? =
        limitRedisClient.await(budget, "admin-login-read", ip) { redisson ->
            redisson.getBucket<String>(keyOf(ip), StringCodec.INSTANCE).getAsync().thenApply { it?.toLong() ?: 0L }
        }

    private fun incrementFailures(redisson: RedissonClient, ip: String) =
        redisson.getScript(StringCodec.INSTANCE).evalAsync<Long>(
            RScript.Mode.READ_WRITE,
            RECORD_FAILURE,
            RScript.ReturnType.INTEGER,
            listOf<Any>(keyOf(ip)),
            properties.loginThrottle.failureWindow.toMillis().toString()
        )

    companion object {
        const val KEY_PREFIX = "admin:login-failure:"
        const val SETTINGS_LOG = "어드민 보호 설정: loginThrottle.enabled={}, failureLimit={}, failureWindow={}, " +
            "interval={}, maxWaitingPerIp={}, maxWaitingTotal={}, crossOriginGuard.enabled={}, allowedOriginSet={}"
        const val SUCCESS_LOG = "어드민 로그인 성공: ip={}, waitedMillis={}"
        const val FAILURE_LOG = "어드민 로그인 실패 기록: ip={}, failures={}, waitedMillis={}"
        const val OVER_CAPACITY_LOG =
            "어드민 로그인 대기 상한을 넘어 토큰을 비교하지 않고 실패로 응답합니다: ip={}, waitingTotal={}"
        private val RECORD_FAILURE = """
            local failures = redis.call('incr', KEYS[1])
            if redis.call('pttl', KEYS[1]) < 0 then redis.call('pexpire', KEYS[1], ARGV[1]) end
            return failures
        """.trimIndent()

        fun keyOf(ip: String): String = KEY_PREFIX + ip
    }
}
