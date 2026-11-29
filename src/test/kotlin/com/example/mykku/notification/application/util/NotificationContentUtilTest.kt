package com.example.mykku.notification.application.util

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("알림 내용 조립 유틸 단위 테스트")
class NotificationContentUtilTest {

    @Test
    @DisplayName("알림 내용 - 문구와 내용을 합쳐 정확히 500자면 자르지 않고 그대로 붙인다")
    fun `buildContent - 합계가 500자면 문구 뒤에 내용을 그대로 붙이고 말줄임표를 붙이지 않는다`() {
        val userContent = "가".repeat(MAX_LENGTH - PREFIX.length)

        val content = NotificationContentUtil.buildContent(TEMPLATE, userContent, NICKNAME)

        assertThat(content).isEqualTo(PREFIX + userContent)
        assertThat(content).hasSize(MAX_LENGTH)
    }

    @Test
    @DisplayName("알림 내용 - 문구와 내용을 합쳐 501자면 내용 앞부분만 남기고 '...'를 붙여 500자로 만든다")
    fun `buildContent - 합계가 501자면 내용을 남은 자리에서 3자를 뺀 길이만큼 앞에서 자르고 말줄임표를 붙인다`() {
        val userContent = "가".repeat(MAX_LENGTH - PREFIX.length) + "나"

        val content = NotificationContentUtil.buildContent(TEMPLATE, userContent, NICKNAME)

        assertThat(content).isEqualTo(PREFIX + "가".repeat(MAX_LENGTH - PREFIX.length - ELLIPSIS.length) + ELLIPSIS)
        assertThat(content).hasSize(MAX_LENGTH)
    }

    @Test
    @DisplayName("알림 내용 - 문구의 %s 자리마다 인자를 차례로 넣고 짧은 내용은 그대로 붙인다")
    fun `buildContent - 템플릿의 자리 표시자를 인자 순서대로 채우고 내용을 뒤에 붙인다`() {
        val content = NotificationContentUtil.buildContent("%s님이 %s에 남김: ", "짧은 댓글", "덕후", "피드")

        assertThat(content).isEqualTo("덕후님이 피드에 남김: 짧은 댓글")
    }

    companion object {
        private const val MAX_LENGTH = 500
        private const val ELLIPSIS = "..."
        private const val NICKNAME = "덕후"
        private const val TEMPLATE = "%s님이 회원님의 피드에 댓글을 남겼습니다: "
        private const val PREFIX = "덕후님이 회원님의 피드에 댓글을 남겼습니다: "
    }
}
