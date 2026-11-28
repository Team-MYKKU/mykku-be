package com.example.mykku.feed.domain.vo

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("BoardFeedFilter")
class BoardFeedFilterTest {

    @Test
    @DisplayName("제목 검색어는 앞뒤 공백을 빼고 소문자로 맞춘다")
    fun `keyword 정규화`() {
        val filter = BoardFeedFilter.of(null, "  Hello World ")

        assertThat(filter.titleKeyword).isEqualTo("hello world")
        assertThat(filter.isEmpty).isFalse()
    }

    @Test
    @DisplayName("공백뿐인 검색어는 조건이 아니다")
    fun `공백 keyword는 조건 없음`() {
        val filter = BoardFeedFilter.of(null, "   ")

        assertThat(filter.titleKeyword).isNull()
        assertThat(filter.isEmpty).isTrue()
        assertThat(filter).isEqualTo(BoardFeedFilter.of(null, null))
    }

    @Test
    @DisplayName("작성 시각 상한만 있어도 조건이다")
    fun `createdBefore만 있는 조건`() {
        val createdBefore = LocalDateTime.of(2026, 12, 1, 0, 0)

        val filter = BoardFeedFilter.of(createdBefore, null)

        assertThat(filter.createdBefore).isEqualTo(createdBefore)
        assertThat(filter.titleKeyword).isNull()
        assertThat(filter.isEmpty).isFalse()
    }

    @Test
    @DisplayName("정규화한 값이 같으면 같은 조건이다")
    fun `같은 조건 판정`() {
        val createdBefore = LocalDateTime.of(2026, 12, 1, 0, 0)

        assertThat(BoardFeedFilter.of(createdBefore, " Hello ")).isEqualTo(BoardFeedFilter.of(createdBefore, "hello"))
        assertThat(BoardFeedFilter.of(createdBefore, " Hello ").hashCode())
            .isEqualTo(BoardFeedFilter.of(createdBefore, "hello").hashCode())
        assertThat(BoardFeedFilter.of(createdBefore, "hello")).isNotEqualTo(BoardFeedFilter.of(null, "hello"))
    }
}
