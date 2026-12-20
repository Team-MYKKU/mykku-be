package com.example.mykku.admin.config

import com.example.mykku.auth.support.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration
import java.time.Instant

@DisplayName("어드민 로그인 대기열 - IP마다 간격을 두고 차례를 주며 IP별·전체 대기 수와 최대 대기를 넘으면 차례를 주지 않는다 (SEC-08)")
class AdminLoginLanesTest {

    private val clock = MutableClock(Instant.parse("2026-12-08T00:00:00Z"))
    private val lanes = AdminLoginLanes(clock)
    private val settings = AdminSecurityProperties.LoginThrottle()

    @Test
    fun `같은 IP는 간격만큼 차례가 밀리고 다른 IP는 기다리지 않는다`() {
        val waits = List(3) { lanes.reserve(IP, settings)?.wait }

        assertThat(waits).containsExactly(Duration.ZERO, Duration.ofSeconds(10), Duration.ofSeconds(20))
        assertThat(lanes.reserve(OTHER_IP, settings)?.wait).isEqualTo(Duration.ZERO)
    }

    @Test
    fun `IP별 대기 수 상한을 넘으면 차례가 없고 하나를 돌려주면 다시 받는다`() {
        val tickets = List(settings.maxWaitingPerIp) { lanes.reserve(IP, settings) }

        assertThat(lanes.reserve(IP, settings)).isNull()
        lanes.release(tickets.first()!!)
        assertThat(lanes.reserve(IP, settings)).isNotNull()
    }

    @Test
    fun `전체 대기 수 상한을 넘으면 실패 기록이 없는 다른 IP도 차례가 없다`() {
        repeat(settings.maxWaitingTotal) { lanes.reserve("198.51.100.$it", settings) }

        assertThat(lanes.waitingTotal()).isEqualTo(settings.maxWaitingTotal)
        assertThat(lanes.reserve(OTHER_IP, settings)).isNull()
    }

    @Test
    fun `차례가 최대 대기 45초보다 멀면 차례를 주지 않는다`() {
        settings.maxWaitingPerIp = 10
        val waits = List(6) { lanes.reserve(IP, settings)?.wait }

        assertThat(waits.take(5)).allSatisfy { assertThat(it).isLessThanOrEqualTo(AdminLoginLanes.MAX_WAIT) }
        assertThat(waits.last()).isNull()
    }

    @Test
    fun `최대 대기를 넘어 거절된 요청은 대기 수를 늘리지 않고 다음 차례도 밀지 않는다`() {
        settings.maxWaitingPerIp = 10
        repeat(5) { lanes.reserve(IP, settings) }

        assertThat(lanes.reserve(IP, settings)).isNull()
        assertThat(lanes.waitingTotal()).isEqualTo(5)

        clock.advance(settings.interval)
        assertThat(lanes.reserve(IP, settings)?.wait).isEqualTo(Duration.ofSeconds(40))
    }

    @Test
    fun `시간이 지나면 밀린 차례가 풀려 다시 바로 받는다`() {
        lanes.release(lanes.reserve(IP, settings)!!)
        lanes.release(lanes.reserve(IP, settings)!!)

        clock.advance(Duration.ofSeconds(20))

        assertThat(lanes.reserve(IP, settings)?.wait).isEqualTo(Duration.ZERO)
    }

    @Test
    fun `기본 설정은 앞 요청이 끝나자마자 들어와도 IP별 상한 곱하기 간격 안에 차례가 오고 nginx 60초보다 짧다`() {
        val held = List(settings.maxWaitingPerIp) { lanes.reserve(IP, settings)!! }
        lanes.release(held.first())

        val wait = lanes.reserve(IP, settings)?.wait

        assertThat(wait).isEqualTo(settings.interval.multipliedBy(settings.maxWaitingPerIp.toLong()))
        assertThat(wait).isLessThan(AdminLoginLanes.MAX_WAIT)
        assertThat(AdminLoginLanes.MAX_WAIT).isLessThan(Duration.ofSeconds(60))
        assertThat(settings.maxWaitingTotal).isLessThanOrEqualTo(10)
    }

    @Test
    fun `벽시계가 뒤로 가도 기다리는 요청이 없으면 다음 차례는 간격 하나 안이다`() {
        lanes.release(lanes.reserve(IP, settings)!!)

        clock.advance(Duration.ofHours(-1))

        assertThat(lanes.reserve(IP, settings)?.wait).isEqualTo(settings.interval)
    }

    @Test
    fun `상한에 막힌 요청은 대기열 항목을 만들지 않는다`() {
        val held = List(settings.maxWaitingTotal) { lanes.reserve("198.51.100.$it", settings)!! }

        repeat(3_000) { assertThat(lanes.reserve("2001:db8:$it:0:0:0:0:0/64", settings)).isNull() }

        assertThat(laneCount()).isEqualTo(settings.maxWaitingTotal)
        held.forEach { lanes.release(it) }
        assertThat(lanes.reserve(OTHER_IP, settings)?.wait).isEqualTo(Duration.ZERO)
    }

    @Test
    fun `항목이 많아도 정리는 1초에 한 번만 돌고 간격이 지난 항목을 지운다`() {
        settings.interval = Duration.ofMillis(100)
        repeat(1_200) { lanes.release(lanes.reserve("a-$it", settings)!!) }
        clock.advance(Duration.ofSeconds(1))

        lanes.release(lanes.reserve(IP, settings)!!)
        assertThat(laneCount()).`as`("1초가 지나 정리하면 간격이 지난 항목을 지운다").isEqualTo(1)

        repeat(1_200) { lanes.release(lanes.reserve("b-$it", settings)!!) }
        clock.advance(Duration.ofMillis(200))
        lanes.release(lanes.reserve(OTHER_IP, settings)!!)
        assertThat(laneCount()).`as`("직전 정리에서 1초 안에는 다시 훑지 않는다").isEqualTo(1 + 1_200 + 1)

        clock.advance(Duration.ofSeconds(1))
        lanes.release(lanes.reserve("c", settings)!!)
        assertThat(laneCount()).isEqualTo(1)
    }

    private fun laneCount(): Int = (ReflectionTestUtils.getField(lanes, "lanes") as Map<*, *>).size

    private companion object {
        const val IP = "203.0.113.7"
        const val OTHER_IP = "203.0.113.8"
    }
}
