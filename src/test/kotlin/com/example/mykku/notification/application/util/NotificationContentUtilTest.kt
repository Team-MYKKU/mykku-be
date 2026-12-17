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

    @Test
    @DisplayName("알림 내용 - 자르는 자리가 이모지 같은 서로게이트 쌍 가운데면 한 글자 덜 잘라 짝 없는 서로게이트를 남기지 않는다 (명세 D12)")
    fun `buildContent - 자르는 자리가 서로게이트 쌍 가운데면 그 쌍을 통째로 빼고 말줄임표를 붙인다`() {
        val kept = "가".repeat(AVAILABLE - 1)
        val userContent = kept + EMOJI + "나".repeat(10)

        val content = NotificationContentUtil.buildContent(TEMPLATE, userContent, NICKNAME)

        assertThat(content).isEqualTo(PREFIX + kept + ELLIPSIS)
        assertThat(content.length).isLessThanOrEqualTo(MAX_LENGTH)
        assertThat(unpairedSurrogateIndexes(content)).isEmpty()
    }

    @Test
    @DisplayName("알림 내용 - 이모지가 자르는 자리 앞에서 끝나면 이모지를 그대로 두고 500자로 자른다")
    fun `buildContent - 서로게이트 쌍이 자르는 자리 안쪽에서 끝나면 그대로 둔다`() {
        val kept = "가".repeat(AVAILABLE - 2) + EMOJI
        val userContent = kept + "나".repeat(10)

        val content = NotificationContentUtil.buildContent(TEMPLATE, userContent, NICKNAME)

        assertThat(content).isEqualTo(PREFIX + kept + ELLIPSIS)
        assertThat(content).hasSize(MAX_LENGTH)
        assertThat(unpairedSurrogateIndexes(content)).isEmpty()
    }

    @Test
    @DisplayName("닉네임 - 줄바꿈·탭·CR·수직 탭·폼 피드는 한 칸 공백으로 바꾸고 일반 공백과 글자는 그대로 둔다")
    fun `singleLineNickname - 제어 공백만 한 칸 공백으로 바꾼다`() {
        assertThat(NotificationContentUtil.singleLineNickname("가\t나\n다\r라\u000B마\u000C바 사")).isEqualTo("가 나 다 라 마 바 사")
        assertThat(NotificationContentUtil.singleLineNickname("덕후 123")).isEqualTo("덕후 123")
    }

    @Test
    @DisplayName("닉네임 - CR+LF처럼 이어진 제어 공백은 공백 한 칸으로 합친다")
    fun `singleLineNickname - 이어진 제어 공백은 한 칸으로 합친다`() {
        assertThat(NotificationContentUtil.singleLineNickname("가\r\n나\t\t다")).isEqualTo("가 나 다")
    }

    private fun unpairedSurrogateIndexes(text: String): List<Int> = text.indices.filter { index ->
        val char = text[index]
        val next = text.getOrNull(index + 1)
        val previous = text.getOrNull(index - 1)
        val pairedHigh = Character.isHighSurrogate(char) && next != null && Character.isLowSurrogate(next)
        val pairedLow = Character.isLowSurrogate(char) && previous != null && Character.isHighSurrogate(previous)
        Character.isSurrogate(char) && !pairedHigh && !pairedLow
    }

    companion object {
        private const val MAX_LENGTH = 500
        private const val ELLIPSIS = "..."
        private const val NICKNAME = "덕후"
        private const val TEMPLATE = "%s님이 회원님의 피드에 댓글을 남겼습니다: "
        private const val PREFIX = "덕후님이 회원님의 피드에 댓글을 남겼습니다: "
        private const val EMOJI = "\uD83D\uDE00"
        private val AVAILABLE = MAX_LENGTH - PREFIX.length - ELLIPSIS.length
    }
}
