package com.example.mykku.admin.dto.feed

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("PageWindow")
class PageWindowTest {

    @Test
    @DisplayName("현재 페이지 앞뒤 5쪽을 보여 주고 처음과 끝을 넘지 않는다")
    fun `범위 안 페이지`() {
        assertThat(PageWindow.around(0, 30)).isEqualTo(PageWindow(0, 5))
        assertThat(PageWindow.around(10, 30)).isEqualTo(PageWindow(5, 15))
        assertThat(PageWindow.around(29, 30)).isEqualTo(PageWindow(24, 29))
        assertThat(PageWindow.around(1, 2)).isEqualTo(PageWindow(0, 1))
    }

    @Test
    @DisplayName("마지막 페이지를 넘은 요청은 마지막 페이지 둘레를 보여 줘서 시작이 끝보다 커지지 않는다")
    fun `범위 밖 페이지`() {
        assertThat(PageWindow.around(10, 2)).isEqualTo(PageWindow(0, 1))
        assertThat(PageWindow.around(100_000_000, 30)).isEqualTo(PageWindow(24, 29))
        assertThat(PageWindow.around(Int.MAX_VALUE, 2)).isEqualTo(PageWindow(0, 1))
    }

    @Test
    @DisplayName("페이지가 아주 많아도 덧셈이 넘치지 않는다")
    fun `정수 넘침 없음`() {
        assertThat(PageWindow.around(Int.MAX_VALUE - 1, Int.MAX_VALUE))
            .isEqualTo(PageWindow(Int.MAX_VALUE - 6, Int.MAX_VALUE - 1))
    }

    @Test
    @DisplayName("글이 없어 페이지가 0쪽이어도 0쪽 하나로 둔다")
    fun `빈 목록`() {
        assertThat(PageWindow.around(0, 0)).isEqualTo(PageWindow(0, 0))
        assertThat(PageWindow.around(3, 0)).isEqualTo(PageWindow(0, 0))
    }
}
