package com.example.mykku.common.domain

import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.entity.FeedImage
import com.example.mykku.feed.domain.entity.FeedTag
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.domain.vo.FeedImageId
import com.example.mykku.feed.domain.vo.FeedTagId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("영속 id 접근자 단위 테스트")
class PersistedIdTest {

    @Test
    @DisplayName("requirePersistedId는 id가 있으면 그 값을 돌려주고, 없으면 IllegalStateException을 던진다")
    fun `requirePersistedId - 있으면 값, 없으면 IllegalStateException`() {
        assertThat(requirePersistedId(3L, "X")).isEqualTo(3L)
        assertThatThrownBy { requirePersistedId<Long>(null, "XJpaEntity") }
            .isExactlyInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("XJpaEntity")
    }

    @Test
    @DisplayName("저장 전(create) 피드·댓글·이미지·태그의 requireId()는 IllegalStateException을 던진다")
    fun `requireId - 저장 전 객체는 IllegalStateException`() {
        val feedId = FeedId.of(FEED_ID)
        listOf(
            { Feed.create(title = "제목", content = "내용", boardId = 1L, memberId = 1L).requireId() },
            { FeedComment.create(content = "댓글", feedId = feedId, memberId = 1L).requireId() },
            {
                FeedImage.create(url = "https://example.com/a.png", width = 10, height = 10, feedId = feedId)
                    .requireId()
            },
            { FeedTag.create(title = "태그", feedId = feedId).requireId() }
        ).forEach { read ->
            assertThatThrownBy { read() }.isExactlyInstanceOf(IllegalStateException::class.java)
        }
    }

    @Test
    @DisplayName("조회(reconstitute)한 피드·댓글·이미지·태그의 requireId()는 그 id를 돌려준다")
    fun `requireId - 조회한 객체는 id`() {
        assertThat(
            Feed.reconstitute(
                id = FEED_ID, title = "제목", content = "내용", likeCount = 0, commentCount = 0,
                boardId = 1L, memberId = 1L, createdAt = NOW, updatedAt = NOW
            ).requireId()
        ).isEqualTo(FeedId.of(FEED_ID))
        assertThat(
            FeedComment.reconstitute(
                id = 5L, content = "댓글", likeCount = 0, feedId = FEED_ID, parentCommentId = null,
                memberId = 1L, createdAt = NOW, updatedAt = NOW
            ).requireId()
        ).isEqualTo(FeedCommentId.of(5L))
        assertThat(
            FeedImage.reconstitute(
                id = 6L, url = "https://example.com/a.png", width = 10, height = 10, feedId = FEED_ID,
                createdAt = NOW, updatedAt = NOW
            ).requireId()
        ).isEqualTo(FeedImageId.of(6L))
        assertThat(
            FeedTag.reconstitute(id = 7L, title = "태그", feedId = FEED_ID, createdAt = NOW, updatedAt = NOW).requireId()
        ).isEqualTo(FeedTagId.of(7L))
    }

    private companion object {
        const val FEED_ID = 2L
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
    }
}
