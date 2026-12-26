package com.example.mykku.feed.application.usecase

import com.example.mykku.comment.application.dto.CommentAuthorResult
import com.example.mykku.comment.application.dto.CommentResult
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.feed.application.dto.UpdateFeedCommentCommand
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("피드 댓글 수정 응답 시각 출처 단위 테스트")
class UpdateFeedCommentTimeSourceTest {

    @Mock
    private lateinit var feedCommentRepository: FeedCommentRepository

    @Mock
    private lateinit var feedCommentResultReader: FeedCommentResultReader

    @Mock
    private lateinit var feedVisibilityGuard: FeedVisibilityGuard

    @InjectMocks
    private lateinit var useCase: UpdateFeedCommentUseCaseImpl

    @Test
    @DisplayName(
        "현재 동작: 응답은 update가 돌려준 값(감사 시각)이 아니라 도메인 수정 사본(updatedAt = now())으로 만든다"
    )
    fun `execute - readOne에는 save 결과가 아닌 도메인 수정 사본을 넘긴다`() {
        whenever(feedCommentRepository.findByIdOrThrow(FeedCommentId.of(COMMENT_ID)))
            .thenReturn(comment(STORED_UPDATED_AT))
        whenever(feedCommentRepository.update(any()))
            .thenReturn(comment(AUDITED_UPDATED_AT))
        whenever(feedCommentResultReader.readOne(any(), eq(MEMBER_PK), eq(ViewerScope.GENERAL))).thenReturn(RESULT)

        val before = LocalDateTime.now()
        val result = useCase.execute(UpdateFeedCommentCommand(commentId = COMMENT_ID, content = "수정"), member())
        val after = LocalDateTime.now()

        val captor = argumentCaptor<FeedComment>()
        verify(feedCommentResultReader).readOne(captor.capture(), eq(MEMBER_PK), eq(ViewerScope.GENERAL))
        val read = captor.firstValue
        assertThat(read.content).isEqualTo("수정")
        assertThat(read.createdAt).isEqualTo(STORED_CREATED_AT)
        assertThat(read.updatedAt).isNotEqualTo(AUDITED_UPDATED_AT).isBetween(before, after)
        assertThat(result).isSameAs(RESULT)
    }

    private fun comment(updatedAt: LocalDateTime): FeedComment = FeedComment.reconstitute(
        id = COMMENT_ID, content = "기존", likeCount = 0, feedId = FEED_ID, parentCommentId = null,
        memberPk = MEMBER_PK, createdAt = STORED_CREATED_AT, updatedAt = updatedAt
    )

    private fun member(): Member = Member.reconstitute(
        id = MEMBER_PK, memberId = "tester", nickname = "테스터", roleId = null, profileImage = "",
        provider = SocialProvider.GOOGLE, socialId = "social-1", email = "tester@test.com", password = null,
        emailVerified = true, createdAt = STORED_CREATED_AT
    )

    private companion object {
        const val COMMENT_ID = 5L
        const val FEED_ID = 2L
        const val MEMBER_PK = 1L
        val STORED_CREATED_AT: LocalDateTime = LocalDateTime.of(2001, 2, 1, 10, 0)
        val STORED_UPDATED_AT: LocalDateTime = LocalDateTime.of(2001, 3, 1, 11, 0)
        val AUDITED_UPDATED_AT: LocalDateTime = LocalDateTime.of(2099, 1, 1, 0, 0)
        val RESULT = CommentResult(
            id = COMMENT_ID, content = "수정", author = CommentAuthorResult("tester", "테스터", "", null),
            likeCount = 0, isLiked = false, replies = emptyList(), replyCount = 0,
            createdAt = STORED_CREATED_AT, updatedAt = STORED_CREATED_AT
        )
    }
}
