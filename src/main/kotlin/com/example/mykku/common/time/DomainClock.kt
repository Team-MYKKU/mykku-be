package com.example.mykku.common.time

import java.time.Clock
import java.time.LocalDateTime

/**
 * 도메인 엔티티와 JPA 엔티티 초기값이 읽는 시계. 빈을 주입받을 수 없는 자리에서 LocalDateTime.now() 대신 쓴다.
 *
 * 운영 값은 Clock 빈(ClockConfig)과 같은 Clock.systemDefaultZone()이다. 일부러 Clock 빈에 묶지 않는다.
 * 테스트 컨텍스트 캐시 때문에 @TestBean으로 바꾼 시계가 다른 테스트 클래스에 남을 수 있어서다.
 * 테스트는 withClock으로만 바꾸고, 블록이 끝나면 원래 시계로 되돌린다.
 * 바꾸는 구간끼리는 한 번에 하나만 돌게 잠근다. 겹치면 되돌리는 순서가 꼬여 고정 시계가 남기 때문이다.
 * now()는 잠그지 않는다(요청을 처리하는 서버 스레드도 블록 안에서 읽는다).
 */
object DomainClock {

    @Volatile
    private var clock: Clock = Clock.systemDefaultZone()

    fun now(): LocalDateTime = LocalDateTime.now(clock)

    private val overrideLock = Any()

    internal fun <T> withClock(clock: Clock, block: () -> T): T = synchronized(overrideLock) {
        val previous = this.clock
        this.clock = clock
        try {
            block()
        } finally {
            this.clock = previous
        }
    }
}
