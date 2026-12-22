package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.support.ConcurrentCall
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@Timeout(value = 30, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@DisplayName("SingleFlight - 진행 중인 조회 하나를 함께 쓰고, 끝난 조회에는 다시 합류하지 않으며, 새 조회는 허용 조건이 참일 때만 시작한다 (SEC-17)")
class SingleFlightTest {

    private val flights = SingleFlight()
    private val fetches = AtomicInteger()

    @Test
    fun `진행 중인 조회가 없으면 부른 스레드가 직접 조회하고 앞장선 요청이다`() {
        val flight = flights.join { fetches.incrementAndGet() }

        assertThat(flight.leader).isTrue()
        assertThat(flight.failure()).isNull()
        assertThat(fetches.get()).isEqualTo(1)
    }

    @Test
    fun `조회가 진행 중일 때 온 요청은 그 조회 하나를 함께 기다리고 따로 조회하지 않는다`() {
        val release = CountDownLatch(1)
        val leader = ConcurrentCall("flight-leader") { flights.join { fetchAndWait(release) } }
        awaitFetchStarted()
        val followers = List(2) { ConcurrentCall("flight-follower-$it") { joinAndWait() } }
        followers.forEach { it.awaitWaitingForSharedFetch() }

        release.countDown()

        assertThat(followers.map { it.outcome().getOrThrow().leader }).containsOnly(false)
        assertThat(leader.outcome().getOrThrow().leader).isTrue()
        assertThat(fetches.get()).isEqualTo(1)
    }

    @Test
    fun `앞장선 조회의 실패는 기다리던 요청에도 같은 예외로 보인다`() {
        val release = CountDownLatch(1)
        val failure = IllegalStateException("jwks down")
        val leader = ConcurrentCall("flight-leader") { flights.join { fetchAndWait(release); throw failure } }
        awaitFetchStarted()
        val follower = ConcurrentCall("flight-follower") { joinAndWait() }
        follower.awaitWaitingForSharedFetch()

        release.countDown()

        assertThat(leader.outcome().getOrThrow().failure()).isSameAs(failure)
        assertThat(follower.outcome().getOrThrow().failure()).isSameAs(failure)
        assertThat(fetches.get()).isEqualTo(1)
    }

    @Test
    fun `끝난 조회에는 합류하지 않고 다음 요청은 새 조회를 시작한다`() {
        flights.join { fetches.incrementAndGet() }
        flights.join { throw IllegalStateException("second fails") }
        val third = flights.join { fetches.incrementAndGet() }

        assertThat(third.leader).isTrue()
        assertThat(third.failure()).isNull()
        assertThat(fetches.get()).isEqualTo(2)
    }

    @Test
    fun `조회가 끝나는 순간 다시 합류하는 요청은 끝난 조회를 재사용하지 않고 새 조회를 시작한다`() {
        val release = CountDownLatch(1)
        val rejoined = AtomicReference<SingleFlight.Flight>()
        val leader = ConcurrentCall("flight-leader") { flights.join { fetchAndWait(release) } }
        awaitFetchStarted()
        val follower = flights.join { fetches.incrementAndGet() }
        futureOf(follower).thenRun { rejoined.set(flights.join { fetches.incrementAndGet() }) }

        release.countDown()

        assertThat(leader.outcome().getOrThrow().leader).isTrue()
        assertThat(rejoined.get().leader).isTrue()
        assertThat(fetches.get()).isEqualTo(2)
    }

    @Test
    fun `시작 허용 조건이 거짓이고 진행 중인 조회가 없으면 조회하지 않고 null이다`() {
        val flight = flights.joinIfAllowed({ false }) { fetches.incrementAndGet() }

        assertThat(flight).isNull()
        assertThat(fetches.get()).isZero()
    }

    @Test
    fun `시작 허용 조건이 참이고 진행 중인 조회가 없으면 부른 스레드가 직접 조회한다`() {
        val flight = flights.joinIfAllowed({ true }) { fetches.incrementAndGet() }

        assertThat(flight?.leader).isTrue()
        assertThat(fetches.get()).isEqualTo(1)
    }

    @Test
    fun `진행 중인 조회가 있으면 시작 허용 조건을 묻지 않고 그 조회 하나를 함께 기다린다`() {
        val release = CountDownLatch(1)
        val asked = AtomicInteger()
        val leader = ConcurrentCall("flight-leader") { flights.join { fetchAndWait(release) } }
        awaitFetchStarted()
        val follower = ConcurrentCall("flight-follower") {
            flights.joinIfAllowed({ asked.incrementAndGet() > 0 }) { fetches.incrementAndGet() }?.also { it.failure() }
        }
        follower.awaitWaitingForSharedFetch()

        release.countDown()

        assertThat(follower.outcome().getOrThrow()?.leader).isFalse()
        assertThat(leader.outcome().getOrThrow().leader).isTrue()
        assertThat(asked.get()).isZero()
        assertThat(fetches.get()).isEqualTo(1)
    }

    @Test
    fun `Exception이 아닌 오류도 조회 결과로 전달해 부른 쪽이 다시 던질 수 있다`() {
        val error = AssertionError("fatal")

        val flight = flights.join { throw error }

        assertThat(flight.failure()).isSameAs(error)
    }

    private fun fetchAndWait(release: CountDownLatch) {
        fetches.incrementAndGet()
        release.await()
    }

    private fun joinAndWait(): SingleFlight.Flight = flights.join { fetches.incrementAndGet() }.also { it.failure() }

    @Suppress("UNCHECKED_CAST")
    private fun futureOf(flight: SingleFlight.Flight): CompletableFuture<Unit> =
        ReflectionTestUtils.getField(flight, "future") as CompletableFuture<Unit>

    private fun awaitFetchStarted() {
        await().atMost(Duration.ofSeconds(10)).until { fetches.get() == 1 }
    }
}
