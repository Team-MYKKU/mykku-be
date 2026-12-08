package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.config.AdminLoginLanes
import com.example.mykku.admin.config.AdminLoginThrottle
import com.example.mykku.admin.config.AdminSecurityProperties
import com.example.mykku.auth.support.MutableClock
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.contract.header.HeaderSummary
import com.example.mykku.util.LogCapture
import com.example.mykku.util.UnavailableRedis
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.awaitility.Awaitility.await
import org.redisson.api.RedissonClient
import org.redisson.client.codec.StringCodec
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@DisplayName("어드민 로그인 지연 - 실패가 쌓인 IP만 간격을 두고 비교하고 응답 바이트는 그대로다 (SEC-08)")
class AdminLoginThrottleControllerTest : BaseControllerTest() {

    @Value("\${admin.token}")
    private lateinit var adminToken: String

    @Autowired
    private lateinit var properties: AdminSecurityProperties

    @Autowired
    private lateinit var throttle: AdminLoginThrottle

    @Autowired
    private lateinit var limitRedisClient: LimitRedisClient

    @Autowired
    private lateinit var redissonClient: RedissonClient

    private val clock = MutableClock(Instant.parse("2026-12-08T00:00:00Z"))
    private val waits = CopyOnWriteArrayList<Duration>()
    private lateinit var originalLanes: Any
    private lateinit var originalSleeper: (Duration) -> Unit

    @BeforeEach
    fun enableThrottle() {
        deleteFailureKeys()
        originalLanes = ReflectionTestUtils.getField(throttle, LANES_FIELD)!!
        originalSleeper = throttle.sleeper
        ReflectionTestUtils.setField(throttle, LANES_FIELD, AdminLoginLanes(clock))
        throttle.sleeper = { waits.add(it); clock.advance(it) }
        properties.loginThrottle.enabled = true
    }

    @AfterEach
    fun restoreThrottle() {
        properties.loginThrottle.enabled = false
        throttle.sleeper = originalSleeper
        ReflectionTestUtils.setField(throttle, LANES_FIELD, originalLanes)
        deleteFailureKeys()
    }

    @Test
    fun `꺼져 있으면 실패가 쌓여도 지연·기록 없이 지금처럼 바로 비교한다`() {
        properties.loginThrottle.enabled = false
        repeat(LIMIT + 3) { assertFailure(login(WRONG)) }

        assertSuccess(login(adminToken))
        assertThat(waits).isEmpty()
        assertThat(failures(IP)).isNull()
    }

    @Test
    fun `한도 전 실패는 지연 없이 지금과 같은 실패 302이고 IP별로 센다`() {
        repeat(LIMIT - 1) { assertFailure(login(WRONG)) }

        assertSuccess(login(adminToken))
        assertThat(waits).isEmpty()
        assertThat(failures(IP)).`as`("성공하면 실패 기록을 지운다").isNull()
    }

    @Test
    fun `한도를 넘은 IP는 간격을 두고 비교하고 맞는 토큰은 늦게라도 성공 302와 새 세션이다`() {
        repeat(LIMIT) { assertFailure(login(WRONG)) }

        assertFailure(login(WRONG))
        assertSuccess(login(adminToken))

        assertThat(waits).containsExactly(INTERVAL)
        assertThat(failures(IP)).isNull()
    }

    @Test
    fun `한도를 넘은 IP의 틀린 토큰은 늦게 같은 실패 302이고 실패 수가 늘어난다`() {
        repeat(LIMIT) { assertFailure(login(WRONG)) }

        repeat(2) { assertFailure(login(WRONG)) }

        assertThat(waits).containsExactly(INTERVAL)
        assertThat(failures(IP)).isEqualTo("${LIMIT + 2}")
    }

    @Test
    fun `IP별 대기 상한이 차 있으면 맞는 토큰도 비교하지 않고 지금의 실패 302이며 세션을 만들지 않는다`() {
        repeat(LIMIT) { assertFailure(login(WRONG)) }
        val lanes = ReflectionTestUtils.getField(throttle, LANES_FIELD) as AdminLoginLanes
        repeat(properties.loginThrottle.maxWaitingPerIp) { lanes.reserve(IP, properties.loginThrottle) }

        val warnings = LogCapture(AdminLoginThrottle::class.java).use { capture ->
            assertFailure(login(adminToken))
            capture.messages(Level.WARN)
        }

        assertThat(waits).isEmpty()
        assertThat(warnings).singleElement().asString().contains("대기 상한", "ip=$IP").doesNotContain(adminToken)
    }

    @Test
    fun `실패가 쌓인 IP가 있어도 실패 기록이 없는 다른 IP는 지연 없이 성공한다`() {
        repeat(LIMIT + 1) { assertFailure(login(WRONG)) }

        assertSuccess(login(adminToken, OTHER_IP))

        assertThat(waits).isEmpty()
    }

    @Test
    fun `한도를 넘은 IP라도 token이 없으면 컨트롤러 앞에서 지금처럼 400 C105이고 기다리지 않는다`() {
        repeat(LIMIT + 1) { assertFailure(login(WRONG)) }

        val response = RestAssured.given().header(FORWARDED_FOR, IP).redirects().follow(false).post(LOGIN)

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.path<String>("code")).isEqualTo(CommonErrorCode.MISSING_REQUEST_PARAMETER.code)
        assertThat(waits).isEmpty()
    }

    @Test
    fun `Redis가 응답하지 않으면 지연 없이 지금처럼 비교하고 500이 아니다`() {
        val replacement = UnavailableRedis.client(UnavailableRedis.closedPortAddress(), Duration.ofMillis(200))
        val original = ReflectionTestUtils.getField(limitRedisClient, REDISSON_FIELD)
        ReflectionTestUtils.setField(limitRedisClient, REDISSON_FIELD, replacement)
        try {
            repeat(LIMIT + 1) { assertFailure(login(WRONG)) }
            assertSuccess(login(adminToken))
        } finally {
            ReflectionTestUtils.setField(limitRedisClient, REDISSON_FIELD, original)
            UnavailableRedis.shutdown(replacement)
        }
        assertThat(waits).isEmpty()
    }

    @Test
    fun `감사 로그는 성공·실패를 IP와 실패 수로만 남기고 토큰 값을 남기지 않는다`() {
        val logs = LogCapture(AdminLoginThrottle::class.java).use { capture ->
            assertFailure(login(WRONG))
            assertSuccess(login(adminToken))
            capture.messages(Level.WARN) + capture.messages(Level.INFO)
        }

        assertThat(logs).hasSize(2).noneMatch { it.contains(WRONG) || it.contains(adminToken) }
        assertThat(logs).anyMatch { it.contains("실패 기록: ip=$IP, failures=1") }
        assertThat(logs).anyMatch { it.contains("성공: ip=$IP") }
    }

    @Test
    fun `0 이하로 잘못 넣은 간격·한도는 요청 처리에서도 기본값으로 쓴다`() {
        val original = properties.loginThrottle.interval to properties.loginThrottle.failureLimit
        properties.loginThrottle.interval = Duration.ZERO
        properties.loginThrottle.failureLimit = 0
        try {
            repeat(LIMIT) { assertFailure(login(WRONG)) }
            assertThat(waits).`as`("한도 0이 아니라 기본 5회까지는 지연이 없다").isEmpty()

            repeat(2) { assertFailure(login(WRONG)) }
        } finally {
            properties.loginThrottle.interval = original.first
            properties.loginThrottle.failureLimit = original.second
        }
        assertThat(waits).`as`("간격 0이 아니라 기본 10초를 기다린다").containsExactly(INTERVAL)
    }

    @Test
    fun `같은 IP의 동시 시도도 한도 안의 것만 바로 비교하고 나머지는 차례를 기다리거나 비교 없이 실패한다`() {
        val release = CountDownLatch(1)
        val compared = AtomicInteger()
        val sleeping = AtomicInteger()
        throttle.sleeper = { sleeping.incrementAndGet(); release.await() }
        val request = MockHttpServletRequest().apply { remoteAddr = IP }
        val pool = Executors.newFixedThreadPool(BURST)
        try {
            val results = List(BURST) {
                pool.submit<Boolean> {
                    throttle.attempt(request) { compared.incrementAndGet(); release.await(); false }
                }
            }
            await().atMost(Duration.ofSeconds(10))
                .until { compared.get() + sleeping.get() + results.count { it.isDone } == BURST }

            assertThat(compared.get()).`as`("한도 5회 + 지연 첫 차례 1회만 바로 비교").isEqualTo(LIMIT + 1)
            assertThat(sleeping.get()).isEqualTo(properties.loginThrottle.maxWaitingPerIp - 1)
            release.countDown()
            assertThat(results.map { it.get(10, TimeUnit.SECONDS) }).containsOnly(false)
        } finally {
            release.countDown()
            pool.shutdown()
            pool.awaitTermination(10, TimeUnit.SECONDS)
        }
        assertThat(failures(IP)).isEqualTo("$BURST")
    }

    private fun login(token: String, ip: String = IP): Response = RestAssured.given()
        .header(FORWARDED_FOR, ip).formParam("token", token).redirects().follow(false).post(LOGIN)

    private fun assertFailure(response: Response) {
        assertThat(response.header("Location")).isEqualTo("http://localhost:$port/admin/login?error")
        assertThat(HeaderSummary.of(response, null)).isEqualTo(FAILURE_REDIRECT)
    }

    private fun assertSuccess(response: Response) {
        assertThat(response.header("Location")).isEqualTo("http://localhost:$port/admin")
        assertThat(HeaderSummary.of(response, null)).isEqualTo(SUCCESS_REDIRECT)
    }

    private fun failures(ip: String): String? =
        redissonClient.getBucket<String>(AdminLoginThrottle.keyOf(ip), StringCodec.INSTANCE).get()

    private fun deleteFailureKeys() {
        redissonClient.keys.deleteByPattern(AdminLoginThrottle.KEY_PREFIX + "*")
    }

    private companion object {
        const val LOGIN = "/admin/api/login"
        const val WRONG = "wrong-admin-token-value"
        const val IP = "203.0.113.7"
        const val OTHER_IP = "203.0.113.8"
        const val FORWARDED_FOR = "X-Forwarded-For"
        const val LANES_FIELD = "lanes"
        const val REDISSON_FIELD = "redisson"
        const val LIMIT = 5
        const val BURST = 10
        val INTERVAL: Duration = Duration.ofSeconds(10)
        const val GENERATED_REQUEST_ID = "X-Request-ID 생성값(^[0-9a-f]{8}$)"
        const val FAILURE_REDIRECT =
            "HTTP 302 | 헤더 [Content-Language, Location, X-Request-ID] | Content-Type 없음 | $GENERATED_REQUEST_ID"
        const val SUCCESS_REDIRECT =
            "HTTP 302 | 헤더 [Content-Language, Location, Set-Cookie, X-Request-ID] | Content-Type 없음 | " +
                "$GENERATED_REQUEST_ID | Set-Cookie JSESSIONID=<SESSION:32HEX>; Path=/; HttpOnly"
    }
}
