package com.example.mykku.admin.config

import com.example.mykku.auth.support.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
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
    fun `시간이 지나면 밀린 차례가 풀려 다시 바로 받는다`() {
        lanes.release(lanes.reserve(IP, settings)!!)
        lanes.release(lanes.reserve(IP, settings)!!)

        clock.advance(Duration.ofSeconds(20))

        assertThat(lanes.reserve(IP, settings)?.wait).isEqualTo(Duration.ZERO)
    }

    @Test
    fun `기본 설정의 최대 대기는 IP별 상한 곱하기 간격이고 nginx 60초보다 짧다`() {
        val worst = settings.interval.multipliedBy(settings.maxWaitingPerIp.toLong() - 1)

        assertThat(worst).isLessThan(AdminLoginLanes.MAX_WAIT)
        assertThat(AdminLoginLanes.MAX_WAIT).isLessThan(Duration.ofSeconds(60))
        assertThat(settings.maxWaitingTotal).isLessThanOrEqualTo(10)
    }

    private companion object {
        const val IP = "203.0.113.7"
        const val OTHER_IP = "203.0.113.8"
    }
}
