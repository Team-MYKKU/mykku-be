package com.example.mykku.feed.domain.vo

import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.CommonException
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.policy.FeedLimits
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("FeedTagTitles 값 객체 테스트")
class FeedTagTitlesTest {

    @Test
    @DisplayName("앞뒤 공백을 지우고 빈 값을 빼고 중복은 처음 나온 순서로 하나만 남긴다")
    fun `정규화 - trim·빈 값 제외·중복 제거·입력 순서`() {
        val titles = FeedTagTitles.of(listOf(" b ", "a", "", "   ", "b", "a ", "c"))

        assertThat(titles.values).containsExactly("b", "a", "c")
    }

    @Test
    @DisplayName("정규화 뒤 7개는 통과하고 8개면 FD104다. 정규화 전 개수는 보지 않는다")
    fun `개수 검사 - 정규화 뒤 7개 경계`() {
        val seven = (1..FeedLimits.TAG_MAX_COUNT).map { "태그$it" }

        val passed = FeedTagTitles.of(seven + seven.map { " $it " } + "")
        val exception = assertThrows<FeedException> { FeedTagTitles.of(seven + "태그8") }

        assertThat(passed.values).isEqualTo(seven)
        assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_TAG_LIMIT_EXCEEDED)
    }

    @Test
    @DisplayName("태그 제목의 길이·형식은 검사하지 않는다(FD106·FD107은 FeedTag.create가 던진다)")
    fun `제목 길이·형식은 검사하지 않음`() {
        val titles = FeedTagTitles.of(listOf("a".repeat(21), "ㅋㅋ"))

        assertThat(titles.values).containsExactly("a".repeat(21), "ㅋㅋ")
    }

    @Test
    @DisplayName("역직렬화로 들어온 null 원소가 있으면 정규화와 개수 검사(FD104) 전에 400 C101이다 (BUG-19)")
    fun `null 원소는 개수 검사보다 먼저 C101`() {
        val eight = (1..FeedLimits.TAG_MAX_COUNT + 1).map { "태그$it" }

        listOf(listOf("a", null), listOf(null), eight + null).forEach { raw ->
            val exception = assertThrows<CommonException> { FeedTagTitles.of(asNonNullElements(raw)) }

            assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INVALID_INPUT)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun asNonNullElements(raw: List<String?>): List<String> = raw as List<String>
}
