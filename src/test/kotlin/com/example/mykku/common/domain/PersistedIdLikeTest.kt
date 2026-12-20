package com.example.mykku.common.domain

import com.example.mykku.like.domain.entity.LikeBoardEntity
import com.example.mykku.like.domain.entity.LikeDailyMessageCommentEntity
import com.example.mykku.like.domain.entity.LikeFeedCommentEntity
import com.example.mykku.like.domain.entity.LikeFeedEntity
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("좋아요 영속 id 접근자 단위 테스트")
class PersistedIdLikeTest {

    @Test
    @DisplayName("저장 전(create) 피드·피드 댓글·게시판·데일리 메시지 댓글 좋아요의 requireId()는 IllegalStateException을 던진다")
    fun `requireId - 저장 전 좋아요는 IllegalStateException`() {
        listOf(
            { LikeFeedEntity.create(memberPk = 1L, feedId = 2L).requireId() },
            { LikeFeedCommentEntity.create(memberPk = 1L, feedCommentId = 2L).requireId() },
            { LikeBoardEntity.create(memberPk = 1L, boardId = 2L).requireId() },
            { LikeDailyMessageCommentEntity.create(memberPk = 1L, dailyMessageCommentId = 2L).requireId() }
        ).forEach { read ->
            assertThatThrownBy { read() }.isExactlyInstanceOf(IllegalStateException::class.java)
        }
    }
}
