package com.example.mykku.common.time

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
@DisplayName("도메인 시계 - 기본은 시스템 시계이고, withClock은 블록 동안만 바꾼 뒤 예외가 나도 되돌린다")
class DomainClockTest {

    @Test
    @DisplayName("기본 도메인 시계는 JVM 기본 시간대의 시스템 시계다")
    fun `기본은 시스템 시계`() {
        val before = LocalDateTime.now()

        val now = DomainClock.now()

        assertThat(now).isBetween(before, LocalDateTime.now())
    }

    @Test
    @DisplayName("withClock 블록 안에서는 준 시계를 쓰고, 블록이 끝나면 시스템 시계로 돌아온다")
    fun `withClock은 블록 동안만 바꾼다`() {
        val inside = DomainClock.withClock(FIXED) { DomainClock.now() }

        assertThat(inside).isEqualTo(FIXED_AT)
        assertThat(Duration.between(DomainClock.now(), LocalDateTime.now()).abs()).isLessThan(Duration.ofSeconds(5))
    }

    @Test
    @DisplayName("블록에서 예외가 나도 원래 시계로 되돌린다")
    fun `예외가 나도 되돌린다`() {
        assertThatThrownBy { DomainClock.withClock(FIXED) { error("실패") } }
            .isInstanceOf(IllegalStateException::class.java)

        assertThat(DomainClock.now()).isNotEqualTo(FIXED_AT)
    }

    @Test
    @DisplayName("다른 스레드의 withClock은 앞 구간이 끝날 때까지 기다려, 끝난 뒤 시스템 시계로 돌아온다")
    fun `겹치는 withClock은 차례로 돈다`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val other = Clock.fixed(FIXED.instant().plusSeconds(60), ZoneId.systemDefault())
        val first = thread { DomainClock.withClock(FIXED) { entered.countDown(); release.await() } }
        entered.await()
        val seen = AtomicReference<LocalDateTime>()
        val second = thread { DomainClock.withClock(other) { seen.set(DomainClock.now()) } }

        awaitBlocked(second)
        assertThat(seen.get()).isNull()
        assertThat(DomainClock.now()).isEqualTo(FIXED_AT)
        release.countDown()
        first.join()
        second.join()

        assertThat(seen.get()).isEqualTo(FIXED_AT.plusSeconds(60))
        assertThat(DomainClock.now()).isNotIn(FIXED_AT, FIXED_AT.plusSeconds(60))
    }

    private fun awaitBlocked(target: Thread) {
        val deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos()
        while (target.state != Thread.State.BLOCKED && System.nanoTime() < deadline) Thread.onSpinWait()
        assertThat(target.state).isEqualTo(Thread.State.BLOCKED)
    }

    companion object {
        private val FIXED_AT: LocalDateTime = LocalDateTime.of(2020, 1, 1, 0, 0)
        private val FIXED: Clock =
            Clock.fixed(FIXED_AT.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
    }
}
