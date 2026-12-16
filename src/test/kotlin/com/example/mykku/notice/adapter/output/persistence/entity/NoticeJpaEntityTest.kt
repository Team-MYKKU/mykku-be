package com.example.mykku.notice.adapter.output.persistence.entity

import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.util.NoticeSeedTime.SEED_TIME
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("NoticeJpaEntity 단위 테스트")
class NoticeJpaEntityTest {

    @Test
    @DisplayName("저장하지 않아 id가 없는 엔티티의 toDomain()은 IllegalStateException이다(NullPointerException 아님, 응답은 같은 500 C402)")
    fun `id 없는 엔티티의 toDomain`() {
        val entity = NoticeJpaEntity(
            title = "제목", content = "본문", status = NoticeStatus.DRAFT, isPinned = false, publishedAt = null,
            createdAt = SEED_TIME, updatedAt = SEED_TIME
        )

        assertThatThrownBy { entity.toDomain() }.isExactlyInstanceOf(IllegalStateException::class.java)
    }
}
