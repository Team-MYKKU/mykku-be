package com.example.mykku.notice.domain

import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("Notice 도메인 엔티티 테스트")
class NoticeTest {

    @Test
    @DisplayName("비공개(DRAFT)로 만들면 게시 시각이 없고, 입력한 제목·본문·고정 여부와 새 글 id 0을 갖는다")
    fun `비공개로 작성`() {
        val notice = Notice.create("점검 안내", "본문\n둘째 줄", isPinned = true, status = NoticeStatus.DRAFT, now = NOW)

        assertThat(notice.id.value).isZero()
        assertThat(notice.status).isEqualTo(NoticeStatus.DRAFT)
        assertThat(notice.publishedAt).isNull()
        assertThat(notice.title).isEqualTo("점검 안내")
        assertThat(notice.content).isEqualTo("본문\n둘째 줄")
        assertThat(notice.isPinned).isTrue()
    }

    @Test
    @DisplayName("게시(PUBLISHED)로 만들면 게시 시각은 넘긴 지금 시각 그대로다")
    fun `게시로 작성`() {
        val notice = Notice.create("업데이트 안내", "본문", isPinned = false, status = NoticeStatus.PUBLISHED, now = NOW)

        assertThat(notice.status).isEqualTo(NoticeStatus.PUBLISHED)
        assertThat(notice.publishedAt).isEqualTo(NOW)
        assertThat(notice.isPinned).isFalse()
    }

    @Test
    @DisplayName("제목은 100자, 본문은 10,000자가 상한이고, 상태는 DRAFT·PUBLISHED 순서의 두 값이다")
    fun `상한과 상태 값`() {
        assertThat(Notice.TITLE_MAX_LENGTH).isEqualTo(100)
        assertThat(Notice.CONTENT_MAX_LENGTH).isEqualTo(10_000)
        assertThat(NoticeStatus.entries).containsExactly(NoticeStatus.DRAFT, NoticeStatus.PUBLISHED)
    }

    private companion object {
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 13, 10, 0, 0, 123_456_000)
    }
}
