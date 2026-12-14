package com.example.mykku.common.time

import java.time.Clock
import java.time.LocalDateTime

/**
 * 도메인 엔티티와 JPA 엔티티 초기값이 읽는 시계. 빈을 주입받을 수 없는 자리에서 LocalDateTime.now() 대신 쓴다.
 *
 * 운영 값은 Clock 빈(ClockConfig)과 같은 Clock.systemDefaultZone()이다. 일부러 Clock 빈에 묶지 않는다.
 * 테스트 컨텍스트 캐시 때문에 @TestBean으로 바꾼 시계가 다른 테스트 클래스에 남을 수 있어서다.
 * 테스트는 withClock으로만 바꾸고, 블록이 끝나면 원래 시계로 되돌린다.
 */
object DomainClock {

    @Volatile
    private var clock: Clock = Clock.systemDefaultZone()

    fun now(): LocalDateTime = LocalDateTime.now(clock)

    internal fun <T> withClock(clock: Clock, block: () -> T): T {
        val previous = this.clock
        this.clock = clock
        try {
            return block()
        } finally {
            this.clock = previous
        }
    }
}
