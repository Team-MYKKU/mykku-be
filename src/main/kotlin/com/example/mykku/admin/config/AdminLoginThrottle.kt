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
        val settings = properties.loginThrottle.effective()
        properties.loginThrottle.outOfRangeKeys().forEach { log.warn(OUT_OF_RANGE_LOG, it) }
        log.info(
            SETTINGS_LOG, settings.enabled, settings.failureLimit, settings.failureWindow, settings.interval,
            settings.maxWaitingPerIp, settings.maxWaitingTotal, properties.crossOriginGuard.enabled,
            properties.allowedOrigin.isNotBlank()
        )
    }

    fun attempt(request: HttpServletRequest, compare: () -> Boolean): Boolean {
        val settings = properties.loginThrottle.effective()
        if (!settings.enabled) {
            return compare()
        }
        val ip = ClientIpKey.of(request.remoteAddr) ?: return compare()
        val budget = RedisCallBudget.of(settings.redisBudget)
        val attempts = reserveAttempt(ip, settings, budget) ?: return compare()
        if (attempts <= settings.failureLimit) {
            return record(ip, compare(), attempts, budget, Duration.ZERO)
        }
        return throttled(ip, settings, attempts, compare, budget)
    }

    private fun throttled(
        ip: String,
        settings: AdminSecurityProperties.LoginThrottle,
        attempts: Long,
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
            return record(ip, compare(), attempts, budget, ticket.wait)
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

    /** 비교 전에 시도를 실패로 먼저 세어 둔다. 동시에 들어온 시도도 한도 안의 것만 바로 비교한다. 성공하면 기록을 지운다. */
    private fun record(
        ip: String,
        succeeded: Boolean,
        attempts: Long,
        budget: RedisCallBudget,
        waited: Duration
    ): Boolean {
        if (succeeded) {
            log.info(SUCCESS_LOG, ip, waited.toMillis())
            limitRedisClient.await(budget, "admin-login-reset", ip) { it.keys.deleteAsync(keyOf(ip)) }
            return true
        }
        log.warn(FAILURE_LOG, ip, attempts, waited.toMillis())
        return false
    }

    private fun reserveAttempt(ip: String, settings: AdminSecurityProperties.LoginThrottle, budget: RedisCallBudget) =
        limitRedisClient.await(budget, "admin-login-attempt", ip) { incrementAttempts(it, ip, settings) }

    private fun incrementAttempts(
        redisson: RedissonClient,
        ip: String,
        settings: AdminSecurityProperties.LoginThrottle
    ) =
        redisson.getScript(StringCodec.INSTANCE).evalAsync<Long>(
            RScript.Mode.READ_WRITE,
            RECORD_ATTEMPT,
            RScript.ReturnType.INTEGER,
            listOf<Any>(keyOf(ip)),
            settings.failureWindow.toMillis().toString()
        )

    companion object {
        const val KEY_PREFIX = "admin:login-failure:"
        const val SETTINGS_LOG = "어드민 보호 설정: loginThrottle.enabled={}, failureLimit={}, failureWindow={}, " +
            "interval={}, maxWaitingPerIp={}, maxWaitingTotal={}, crossOriginGuard.enabled={}, allowedOriginSet={}"
        const val SUCCESS_LOG = "어드민 로그인 성공: ip={}, waitedMillis={}"
        const val FAILURE_LOG = "어드민 로그인 실패 기록: ip={}, failures={}, waitedMillis={}"
        const val OVER_CAPACITY_LOG =
            "어드민 로그인 대기 상한을 넘어 토큰을 비교하지 않고 실패로 응답합니다: ip={}, waitingTotal={}"
        const val OUT_OF_RANGE_LOG = "어드민 로그인 지연 설정 값이 범위 밖이라 기본값을 씁니다: key=admin.login-throttle.{}"
        private val RECORD_ATTEMPT = """
            local attempts = redis.call('incr', KEYS[1])
            if redis.call('pttl', KEYS[1]) < 0 then redis.call('pexpire', KEYS[1], ARGV[1]) end
            return attempts
        """.trimIndent()

        fun keyOf(ip: String): String = KEY_PREFIX + ip
    }
}
