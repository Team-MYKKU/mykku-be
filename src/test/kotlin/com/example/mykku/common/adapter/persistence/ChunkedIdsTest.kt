package com.example.mykku.common.adapter.persistence

import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.StaleObjectStateException
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.orm.ObjectOptimisticLockingFailureException

@DisplayName("ChunkedIds - 미리 읽은 id를 1000개씩 나눠 읽고 지우며, 지운 행이 읽은 수보다 적으면 낙관적 잠금 실패로 알린다 (P39-② MAINT-43·BUG-49)")
class ChunkedIdsTest {

    @Test
    @DisplayName("목록이 비면 읽기·삭제 쿼리를 한 번도 실행하지 않는다")
    fun `빈 목록은 실행하지 않는다`() {
        val calls = mutableListOf<List<Long>>()

        ChunkedIds.select(emptyList()) { calls += it; emptyList<Long>() }
        ChunkedIds.deleteExactly(FeedTagJpaEntity::class.java, emptyList()) { calls += it; it.size }

        assertThat(calls).isEmpty()
    }

    @Test
    @DisplayName("1000개를 넘으면 처음 나온 순서를 지키고 중복을 뺀 뒤 1000개씩 나눠 실행하고 결과를 이어 붙인다")
    fun `1000개씩 나눈다`() {
        val chunks = mutableListOf<List<Long>>()

        val selected = ChunkedIds.select((1L..2_001L).toList() + 1L) { chunks += it; it.map { id -> id * 10 } }

        assertThat(chunks.map { it.size }).containsExactly(1_000, 1_000, 1)
        assertThat(chunks.flatten()).isEqualTo((1L..2_001L).toList())
        assertThat(selected).isEqualTo((1L..2_001L).map { it * 10 })
    }

    @Test
    @DisplayName("청크마다 지운 행 수가 그 청크의 id 수와 같으면 모든 청크를 지우고 예외가 없다")
    fun `읽은 만큼 지우면 끝까지 지운다`() {
        val deleted = mutableListOf<List<Long>>()

        ChunkedIds.deleteExactly(FeedTagJpaEntity::class.java, (1L..1_500L).toList()) { deleted += it; it.size }

        assertThat(deleted.map { it.size }).containsExactly(1_000, 500)
    }

    @Test
    @DisplayName(
        "한 청크라도 지운 행이 그 청크 id 수보다 적으면 엔티티·청크 id와 StaleObjectStateException 원인을 담은 " +
            "ObjectOptimisticLockingFailureException을 던지고 남은 청크는 지우지 않는다"
    )
    fun `덜 지우면 낙관적 잠금 실패`() {
        val executed = mutableListOf<Int>()

        val failure = assertThrows<ObjectOptimisticLockingFailureException> {
            ChunkedIds.deleteExactly(FeedTagJpaEntity::class.java, (1L..1_500L).toList()) { chunk ->
                executed += chunk.size
                chunk.size - 1
            }
        }

        assertThat(executed).containsExactly(1_000)
        assertThat(failure.persistentClass).isEqualTo(FeedTagJpaEntity::class.java)
        assertThat(failure.identifier).isEqualTo((1L..1_000L).toList())
        assertThat(failure.cause).isInstanceOf(StaleObjectStateException::class.java)
        assertThat(failure.message).isEqualTo(failure.cause?.message)
    }
}
